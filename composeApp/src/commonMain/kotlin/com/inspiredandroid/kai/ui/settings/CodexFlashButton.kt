package com.inspiredandroid.kai.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.inspiredandroid.kai.FlashTerminal
import com.inspiredandroid.kai.SandboxController
import com.inspiredandroid.kai.build.terminal.TerminalKeyEncoder
import com.inspiredandroid.kai.ui.build.BuildTerminalContent
import kotlinx.coroutines.CancellationException

@Composable
internal fun FlashPane(controller: SandboxController, pty: FlashTerminal, modifier: Modifier, close: () -> Unit) {
    val session by pty.screen.collectAsState()
    var status by remember(pty) { mutableStateOf("DeepSeek Flash · 只读 · 按量计费") }
    LaunchedEffect(pty) {
        try {
            val result = controller.runCodexFlash(pty)
            if (result.isEmpty()) close() else status = result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "启动失败，请检查 Debian、Codex 和项目目录。"
        }
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            Text(status, Modifier.weight(1f), fontSize = 12.sp)
            TextButton(onClick = close) { Text("退出") }
        }
        BuildTerminalContent(
            session = session,
            preferLineInput = true,
            onSubmitLine = pty::send,
            onKey = { key, mods -> pty.send(TerminalKeyEncoder.encode(key, mods, session.terminal.applicationCursorKeys)) },
            onText = { text, mods -> pty.send(TerminalKeyEncoder.encodeText(text, mods)) },
            onMouse = pty::send,
            onResize = { cols, rows -> pty.size.value = cols.coerceIn(2, 400) to rows.coerceIn(2, 200) },
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
