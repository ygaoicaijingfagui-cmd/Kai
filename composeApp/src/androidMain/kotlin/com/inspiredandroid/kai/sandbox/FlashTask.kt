package com.inspiredandroid.kai.sandbox

import com.inspiredandroid.kai.data.DataRepository
import com.inspiredandroid.kai.data.Service
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.serialization.json.*
import com.inspiredandroid.kai.FlashTerminal
import com.inspiredandroid.kai.build.runtime.BuildProotExecutor
import com.inspiredandroid.kai.build.terminal.TerminalScreen
import java.io.File
import java.net.*
import java.util.UUID
import com.inspiredandroid.kai.CodexChoice
import com.inspiredandroid.kai.data.ReasoningRequestMode

internal suspend fun LinuxSandboxManager.runFlashTask(repo: DataRepository, pty: FlashTerminal): String = withContext(Dispatchers.IO) {
    if (state.value != SandboxState.Ready) return@withContext "请先启动 Linux 沙盒。"
    val choice = pty.choice?.takeIf { it.valid() } ?: return@withContext "请退出后长按 Codex 选择服务和模型。"
    val route = repo.codexRoutes().singleOrNull { it.id == choice.id && it.fingerprint == choice.fingerprint }
        ?: return@withContext "服务配置已变更，请退出后长按 Codex 重新选择。"
    val key = repo.getInstanceApiKey(choice.id).trim()
    if (choice.direct && !directBaseAllowed(route.base)) return@withContext "请检查直连服务的 HTTPS 基础地址。"
    if (key.isEmpty() && (choice.direct || route.service.requiresApiKey)) return@withContext "请先在凯伊服务设置中填写密钥。"
    coroutineScope {
        FlashRelay(key, tmpPath, choice, route).use { relay ->
            val id = UUID.randomUUID().toString()
            val sizeFile = File(tmpPath, "kai-size-$id")
            val pidFile = File(tmpPath, "kai-pid-$id")
            val (cols, rows) = pty.size.value
            val screen = TerminalScreen(cols, rows)
            val repaint = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            val executor = BuildProotExecutor(createLauncher(), tmpPath, cols, rows,
                "/tmp/${sizeFile.name}", pidFile.name, if (choice.direct) mapOf("KAI_DIRECT_API_KEY" to key) else mapOf("KAI_TASK" to relay.ticket))
            val replies = kotlinx.coroutines.channels.Channel<String>(64)
            var tail = ""
            val handle = executor.executeStreaming(relay.command(), "/root/kai-src") { bytes, n ->
                synchronized(screen) {
                    val data = tail + bytes.decodeToString(0, n)
                    // Crossterm probes the cursor before drawing the prompt.
                    val parts = data.split("\u001b[6n")
                    parts.forEachIndexed { i, text ->
                        if (i < parts.lastIndex) {
                            screen.writeText(text)
                            replies.trySend("\u001b[${screen.cursorRow + 1};${screen.cursorCol + 1}R")
                        } else {
                            val prefix = (3 downTo 1).firstOrNull { text.endsWith("\u001b[6n".take(it)) } ?: 0
                            tail = text.takeLast(prefix)
                            screen.writeText(text.dropLast(prefix))
                        }
                    }
                }
                repaint.trySend(Unit)
            }
            try {
                coroutineScope {
                    val jobs = listOf(
                        launch { if (!choice.direct) relay.serve() },
                        launch { for (text in replies) handle.writeText(text) },
                        launch { for (text in pty.input) handle.writeText(text) },
                        launch {
                            pty.size.collect { (w, h) ->
                                synchronized(screen) { screen.resize(w, h) }
                                sizeFile.writeText("$h $w\n")
                                repaint.trySend(Unit)
                            }
                        },
                        launch {
                            for (tick in repaint) {
                                pty.screen.value = pty.screen.value.copy(terminal = synchronized(screen) { screen.snapshot() }, busy = true)
                                delay(25)
                            }
                        },
                    )
                    try {
                        val waiter = java.util.concurrent.CompletableFuture.supplyAsync { handle.awaitExit() }
                        while (!waiter.isDone) delay(100)
                        val exit = waiter.get()
                        relay.failure ?: if (exit == 0) "" else "Codex 退出 ($exit)，请检查安装和模型配置。"
                    } finally {
                        jobs.forEach { it.cancel() }
                        relay.shutdown()
                    }
                }
            } finally {
                handle.cancel()
                sizeFile.delete()
                pidFile.delete()
                pty.screen.value = pty.screen.value.copy(terminal = synchronized(screen) { screen.snapshot() }, busy = false)
            }
        }
    }
}

internal fun directBaseAllowed(base: String): Boolean = runCatching {
    val uri = URI(base)
    uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null && uri.rawQuery == null &&
        uri.rawFragment == null && uri.port in -1..65535 && uri.port != 0 &&
        Regex("https://[a-zA-Z0-9.\\[\\]:-]+(?:/[a-zA-Z0-9._~%/-]*)?").matches(base)
}.getOrDefault(false)

internal class FlashRelay(private val key: String, private val tmp: String, private val choice: CodexChoice, route: CodexRoute) : java.io.Closeable {
    private val endpoint = route.base + if (choice.responses) "/responses" else "/chat/completions"
    private val bridge = if (choice.responses) null else ChatBridge(route.service.reasoningRequestMode == ReasoningRequestMode.REASONING_CONTENT)
    private val catalog = if (route.service == Service.DeepSeek && choice.model == "deepseek-flash" && choice.responses)
        "-c 'model_catalog_json=\"/root/.codex/flash-only.json\"'" else ""
    private val home = "kai-codex-${UUID.randomUUID()}"
    private val directBase = route.base
    private val listener = lazy { ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")) }
    private val server by listener
    val ticket = UUID.randomUUID().toString()
    @Volatile private var client: Socket? = null
    @Volatile private var upstream: HttpURLConnection? = null
    @Volatile var failure: String? = null

    fun command(): String {
        val provider = if (choice.direct) {
            require(choice.responses && directBaseAllowed(directBase))
            """-c 'model_providers.kaiflash={name="Kai Direct",base_url="$directBase",wire_api="responses",env_key="KAI_DIRECT_API_KEY",requires_openai_auth=false}' -c 'shell_environment_policy.exclude=["KAI_DIRECT_API_KEY"]'"""
        } else {
            """-c 'model_providers.kaiflash={name="Kai Codex",base_url="http://127.0.0.1:${server.localPort}",wire_api="responses",env_key="KAI_TASK",request_max_retries=0,stream_max_retries=0}'"""
        }
        return """
        set -e
        cd /root/kai-src
        export CODEX_HOME=/tmp/$home
        mkdir -m 700 "${'$'}CODEX_HOME"
        exec /usr/local/bin/codex -a never -s read-only -m '${choice.model}' \
          -c 'model_provider="kaiflash"' $catalog -c 'web_search="disabled"' \
          $provider
        """.trimIndent()
    }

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
        if (listener.isInitialized()) runCatching { server.close() }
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
        require(body["model"] == JsonPrimitive(choice.model) && body["stream"] == JsonPrimitive(true))
        require(body["background"] != JsonPrimitive(true))
        require(body["tools"]?.jsonArray.orEmpty().all { it.jsonObject["type"]?.jsonPrimitive?.content in setOf("function", "custom", "namespace", "tool_search", "local_shell") })
        // Never forward raw client headers, a caller-selected URL or ambiguous duplicate JSON keys.
        val request = bridge?.request(body) ?: JsonObject(body + ("store" to JsonPrimitive(false)))
        val bytes = request.toString().toByteArray()
        val conn = URL(endpoint).openConnection(Proxy.NO_PROXY) as HttpURLConnection
        upstream = conn
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 90000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(bytes.size)
            if (key.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "text/event-stream")
            conn.setRequestProperty("Accept-Encoding", "identity")
            currentCoroutineContext().ensureActive()
            check(!server.isClosed)
            conn.outputStream.use { it.write(bytes) }
            val status = conn.responseCode
            if (status != 200 || conn.contentType?.substringBefore(';') != "text/event-stream") {
                failure = "${choice.model} 返回 HTTP $status，请检查授权、余额和接口兼容性。"
                return socket.reject()
            }
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
            failure = null
            conn.inputStream.use { if (bridge == null) it.copyTo(out) else bridge.stream(it, out) }
        } finally {
            conn.disconnect()
            upstream = null
        }
    }
}
