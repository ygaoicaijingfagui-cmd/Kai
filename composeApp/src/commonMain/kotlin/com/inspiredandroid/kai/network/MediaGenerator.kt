package com.inspiredandroid.kai.network

import com.inspiredandroid.kai.data.MediaServiceConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.util.decodeBase64Bytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** One produced file: bytes plus the base name the caller saves it under. */
data class MediaOutput(val baseName: String, val bytes: ByteArray) {
    fun extension(): String? {
        fun matches(offset: Int, vararg magic: Int) = bytes.size >= offset + magic.size &&
            magic.indices.all { (bytes[offset + it].toInt() and 255) == magic[it] }
        return when {
            matches(0, 137, 80, 78, 71, 13, 10, 26, 10) -> "png"
            matches(0, 255, 216, 255) -> "jpg"
            matches(0, 82, 73, 70, 70) && matches(8, 87, 69, 66, 80) -> "webp"
            matches(4, 102, 116, 121, 112) -> "mp4"
            else -> null
        }
    }
}

class MediaGenerationException(message: String) : Exception(message)

/**
 * Talks to OpenAI-compatible media endpoints.
 *
 * Images: `POST {base}/images/generations` returning `b64_json` or a temporary `url`.
 * Videos are asynchronous: submit to `POST {base}/videos/generations`, poll `GET {base}/videos/{id}`
 * until it reports success, then pull bytes from `GET {base}/videos/{id}/content`.
 */
class MediaGenerator(private val client: HttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun generateImages(
        config: MediaServiceConfig,
        prompt: String,
        count: Int,
    ): List<MediaOutput> {
        require(count in 1..8) { "图片张数应为 1 至 8" }
        val body = buildJsonObject {
            put("model", config.model)
            put("prompt", prompt)
            put("n", count)
            if (config.size.isNotBlank()) put("size", config.size.trim())
        }
        val response = client.post(endpoint(config, "/images/generations")) {
            bearerAuth(config.apiKey.trim())
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw MediaGenerationException(shortError(text, response.status.value))

        val root = parseOrThrow(text)
        val items = (root["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: throw MediaGenerationException("响应里没有 data 数组：${text.take(200)}")
        if (items.isEmpty()) throw MediaGenerationException("模型没有返回图片")

        val outputs = mutableListOf<MediaOutput>()
        items.forEachIndexed { index, item ->
            val base64 = item.string("b64_json")
            val url = item.string("url")
            val bytes = base64?.let { runCatching { it.decodeBase64Bytes() }.getOrNull() }
                ?: url?.let { fetchBytes(it) }
                ?: return@forEachIndexed
            val output = MediaOutput("${safe(config.model)}-${index + 1}", bytes)
            if (output.extension() in listOf("png", "jpg", "webp")) outputs += output
        }
        if (outputs.isEmpty()) throw MediaGenerationException("返回内容无法解析为图片")
        return outputs
    }

    suspend fun generateVideo(
        config: MediaServiceConfig,
        prompt: String,
        onStatus: (String) -> Unit = {},
    ): MediaOutput {
        val body = buildJsonObject {
            put("model", config.model)
            put("prompt", prompt)
            if (config.resolution.isNotBlank()) put("resolution", config.resolution.trim())
            if (config.duration > 0) put("duration", config.duration)
        }
        val submit = client.post(endpoint(config, "/videos/generations")) {
            bearerAuth(config.apiKey.trim())
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val submitText = submit.bodyAsText()
        if (!submit.status.isSuccess()) throw MediaGenerationException(shortError(submitText, submit.status.value))
        val submitRoot = parseOrThrow(submitText)
        val taskId = submitRoot.string("request_id") ?: submitRoot.string("id")
            ?: throw MediaGenerationException("提交成功但没有任务 ID：${submitText.take(200)}")

        onStatus("已提交任务 $taskId，等待生成…")
        var attempt = 0
        while (attempt < 150) {
            delay(if (attempt < 12) 5_000 else 10_000)
            attempt++
            val poll = client.get(endpoint(config, "/videos/$taskId")) { bearerAuth(config.apiKey.trim()) }
            val pollText = poll.bodyAsText()
            if (!poll.status.isSuccess()) {
                if (poll.status.value == 429 || poll.status.value >= 500) continue
                throw MediaGenerationException("任务 $taskId 查询失败 HTTP ${poll.status.value}，请查服务商记录")
            }
            val state = runCatching { parseOrThrow(pollText).string("status") }.getOrNull()?.lowercase()
            when (state) {
                "completed", "succeeded", "done", "success" -> {
                    onStatus("任务完成，下载视频…")
                    val content = client.get(endpoint(config, "/videos/$taskId/content")) {
                        bearerAuth(config.apiKey.trim())
                    }
                    if (!content.status.isSuccess()) {
                        throw MediaGenerationException("下载失败 HTTP ${content.status.value}")
                    }
                    val bytes = content.readRawBytes()
                    if (bytes.isEmpty()) throw MediaGenerationException("下载到的视频为空")
                    val output = MediaOutput(safe(config.model), bytes)
                    if (output.extension() != "mp4") throw MediaGenerationException("任务 $taskId 未下载到 MP4，请查服务商记录")
                    return output
                }

                "failed", "error", "cancelled", "canceled" ->
                    throw MediaGenerationException("任务失败：${pollText.take(300)}")

                else -> onStatus("生成中… 第 $attempt 次查询（${state ?: "未知状态"}）")
            }
        }
        throw MediaGenerationException("等待超时，任务 $taskId 可能仍在运行，可稍后到控制台查看")
    }

    private suspend fun fetchBytes(url: String): ByteArray? = try {
        val response = client.get(url)
        if (response.status.isSuccess()) response.readRawBytes() else null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun endpoint(config: MediaServiceConfig, path: String): String =
        config.baseUrl.trim().trimEnd('/') + path

    private fun parseOrThrow(text: String): JsonObject =
        runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw MediaGenerationException("响应不是 JSON：${text.take(200)}") }

    private fun shortError(text: String, code: Int): String {
        val message = runCatching {
            val obj = json.parseToJsonElement(text).jsonObject
            (obj["error"] as? JsonObject)?.string("message") ?: obj.string("message")
        }.getOrNull()
        return "HTTP $code ${message ?: text.take(200)}"
    }

    private fun safe(name: String): String =
        name.take(48).map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }.joinToString("")
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
