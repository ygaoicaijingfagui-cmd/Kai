package com.inspiredandroid.kai.sandbox

import com.inspiredandroid.kai.data.DataRepository
import com.inspiredandroid.kai.data.Service
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.InputStream
import java.net.*
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

private const val MODEL = "deepseek-flash"
private const val ENDPOINT = "https://api.deepseek.com/responses"

internal suspend fun LinuxSandboxManager.runFlashTask(repo: DataRepository, prompt: String): String = withContext(Dispatchers.IO) {
    if (state.value != SandboxState.Ready) return@withContext "请先启动 Linux 沙盒。"
    require(prompt.isNotBlank() && prompt.length <= 4000)
    val account = repo.getConfiguredServiceInstances().filter { it.serviceId == Service.DeepSeek.id }.singleOrNull()
        ?: return@withContext "需要唯一一个 DeepSeek 官方服务实例，未发送请求。"
    val url = repo.getInstanceBaseUrl(account.instanceId, Service.DeepSeek).trimEnd('/')
    if (url !in setOf("", "https://api.deepseek.com", "https://api.deepseek.com/v1")) return@withContext "不支持自定义服务地址。"
    val key = repo.getInstanceApiKey(account.instanceId).trim()
    if (key.isBlank()) return@withContext "请在凯伊服务设置中填写新的 DeepSeek 密钥。"
    withTimeoutOrNull(300_000L) {
        FlashRelay(key, tmpPath).use { relay ->
            val process = createLauncher().start(relay.command(), "/root/kai-src", mapOf("KAI_TASK" to relay.ticket))
            try {
                coroutineScope {
                    val proxy = launch { relay.serve() }
                    val output = async { process.inputStream.drainText() }
                    val errors = launch { process.errorStream.drainText() }
                    try {
                        process.outputStream.use { it.write(prompt.toByteArray()) }
                        val code = runInterruptible { process.waitFor() }
                        if (code == 0) output.await().replace(key, "[已隐藏]").ifBlank { "任务结束，无文本输出。" }
                        else relay.failure ?: "Codex 退出 ($code)，请检查 /root/kai-src、Codex 和 Flash 模型目录。"
                    } finally {
                        proxy.cancel()
                        relay.shutdown()
                        if (process.isAlive) process.destroyForcibly()
                        errors.cancel()
                        process.inputStream.close()
                        process.errorStream.close()
                    }
                }
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }
    } ?: "任务已超时，授权已结束。"
}

private fun InputStream.drainText(): String {
    val text = StringBuilder()
    val buffer = CharArray(4096)
    bufferedReader().use { reader ->
        while (true) {
            val n = reader.read(buffer)
            if (n < 0) break
            text.append(buffer, 0, n)
            if (text.length > 64000) text.delete(0, text.length - 64000)
        }
    }
    return text.toString()
}

internal class FlashRelay(private val key: String, private val tmp: String) : java.io.Closeable {
    private val home = "kai-codex-${UUID.randomUUID()}"
    private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    val ticket = UUID.randomUUID().toString()
    @Volatile private var client: Socket? = null
    @Volatile private var upstream: HttpsURLConnection? = null
    @Volatile var failure: String? = null
    private var remaining = 8

    fun command() = """
        set -e
        cd /root/kai-src
        export CODEX_HOME=/tmp/$home
        mkdir -m 700 "${'$'}CODEX_HOME"
        exec /usr/local/bin/codex exec --ephemeral --ignore-user-config --ignore-rules --skip-git-repo-check -s read-only -m $MODEL \
          -c 'model_provider="kaiflash"' -c 'model_catalog_json="/root/.codex/flash-only.json"' -c 'web_search="disabled"' \
          -c 'model_providers.kaiflash={name="Kai Flash",base_url="http://127.0.0.1:${server.localPort}",wire_api="responses",env_key="KAI_TASK",request_max_retries=0,stream_max_retries=0}' -
    """.trimIndent()

    override fun close() {
        shutdown()
        runCatching {
            val dir = java.io.File(tmp, home)
            if (dir.isDirectory) java.nio.file.Files.walk(dir.toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { java.nio.file.Files.deleteIfExists(it) }
            }
        }
    }

    fun shutdown() {
        runCatching { server.close() }
        runCatching { client?.close() }
        runCatching { upstream?.disconnect() }
    }

    suspend fun serve() {
        while (currentCoroutineContext().isActive && !server.isClosed) {
            val socket = try { server.accept() } catch (_: SocketException) { return }
            socket.use {
                client = it
                try {
                    it.soTimeout = 5000
                    handle(it)
                } catch (_: Exception) {
                    if (!server.isClosed) runCatching { it.reject() }
                } finally {
                    client = null
                }
            }
        }
    }

    private fun Socket.reject() = getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())

    private suspend fun handle(socket: Socket) {
        val input = socket.getInputStream().buffered()
        val header = StringBuilder()
        while (!header.endsWith("\r\n\r\n")) {
            val byte = input.read()
            require(byte >= 0 && header.length < 16384)
            header.append(byte.toChar())
        }
        val lines = header.toString().trimEnd().split("\r\n")
        require(lines.first() == "POST /responses HTTP/1.1")
        val fields = lines.drop(1).groupBy({ it.substringBefore(':').trim().lowercase() }, { it.substringAfter(':').trim() })
        require(fields["authorization"]?.singleOrNull() == "Bearer $ticket")
        require("transfer-encoding" !in fields && "content-encoding" !in fields)
        val size = fields.getValue("content-length").single().toInt()
        require(size in 1..4_194_304)
        val raw = ByteArray(size)
        java.io.DataInputStream(input).readFully(raw)
        val body = Json.parseToJsonElement(raw.decodeToString()).jsonObject
        require(body["model"] == JsonPrimitive(MODEL) && body["stream"] == JsonPrimitive(true))
        require(body["background"] != JsonPrimitive(true))
        require(body["tools"]?.jsonArray.orEmpty().all { it.jsonObject["type"]?.jsonPrimitive?.content in setOf("function", "custom", "namespace", "tool_search", "local_shell") })
        if (remaining <= 0) {
            failure = "本次授权请求数已用完。"
            return socket.reject()
        }
        // Never forward raw client headers, a caller-selected URL or ambiguous duplicate JSON keys.
        val bytes = JsonObject(body + ("store" to JsonPrimitive(false))).toString().toByteArray()
        val conn = URL(ENDPOINT).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        upstream = conn
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 90000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "text/event-stream")
            conn.setRequestProperty("Accept-Encoding", "identity")
            currentCoroutineContext().ensureActive()
            check(!server.isClosed)
            remaining--
            conn.outputStream.use { it.write(bytes) }
            val status = conn.responseCode
            if (status != 200 || conn.contentType?.substringBefore(';') != "text/event-stream") {
                failure = "DeepSeek 返回 HTTP $status，请检查授权、余额和接口兼容性。"
                return socket.reject()
            }
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
            conn.inputStream.use { it.copyTo(out) }
        } finally {
            conn.disconnect()
            upstream = null
        }
    }
}
