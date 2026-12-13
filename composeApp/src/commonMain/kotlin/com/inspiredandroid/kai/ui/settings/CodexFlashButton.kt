package com.inspiredandroid.kai.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.inspiredandroid.kai.SandboxController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun CodexFlashButton(controller: SandboxController, tint: Color) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Codex", color = tint) }
    if (!open) return
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var task by remember { mutableStateOf<Job?>(null) }
    val close = { task?.cancel(); open = false }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Codex · DeepSeek Flash") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("只读模式 · /root/kai-src\n本次授权使用凯伊的 DeepSeek 官方账户。任务和读取的代码可能发送至 DeepSeek，按量计费。最多 8 次请求、5 分钟。停止不能撤销已发出的请求。")
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { if (it.length <= 4000) prompt = it },
                    enabled = task == null,
                    label = { Text("任务（请勿输入密钥）") },
                    maxLines = 5,
                )
                if (task != null) Text("正在运行…")
                if (result.isNotEmpty()) SelectionContainer { Text(result) }
            }
        },
        confirmButton = {
            TextButton(enabled = prompt.isNotBlank() && task == null, onClick = {
                result = ""
                task = scope.launch {
                    try {
                        result = controller.runCodexFlash(prompt)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        result = "执行失败，请检查沙盒、Codex 安装和网络。"
                    } finally {
                        task = null
                    }
                }
            }) { Text("授权并运行一次") }
        },
        dismissButton = { TextButton(onClick = close) { Text(if (task == null) "关闭" else "停止") } },
    )
}
