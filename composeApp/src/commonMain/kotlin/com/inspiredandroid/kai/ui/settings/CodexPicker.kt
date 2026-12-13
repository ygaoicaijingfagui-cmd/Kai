package com.inspiredandroid.kai.ui.settings

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.inspiredandroid.kai.CodexChoice
import com.inspiredandroid.kai.SandboxController

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun CodexPicker(
    controller: SandboxController,
    color: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    start: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    if (start == null) {
        TextButton(onClick = { open = true }) { Text("Codex 模型管理") }
    } else {
        Text("Codex", color = color, modifier = Modifier.combinedClickable(
            enabled = enabled, onClick = start, onLongClickLabel = "切换模型", onLongClick = { open = true },
        ).padding(12.dp))
    }
    if (!open) return
    val sources = remember { controller.codexSources() }
    val saved = remember { controller.codexChoice() }
    var source by remember { mutableStateOf(sources.find { it.id == saved?.id } ?: sources.firstOrNull()) }
    val selected = source
    val previous = saved?.takeIf { it.id == selected?.id && it.fingerprint == selected?.fingerprint }
    var model by remember(selected) { mutableStateOf(previous?.model ?: selected?.models?.firstOrNull().orEmpty()) }
    var responses by remember(selected) { mutableStateOf(previous?.responses ?: selected?.responses ?: false) }
    var direct by remember(selected) { mutableStateOf(previous?.direct == true) }
    val choice = selected?.let { CodexChoice(it.id, model.trim(), responses, it.fingerprint, direct) }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { open = false }, title = { Text("Codex 模型") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                item { Text("在服务设置中添加 OpenAI 兼容 API。新会话会将提示和相关代码发给所选服务，不影响聊天或正在运行的任务。", style = MaterialTheme.typography.bodySmall) }
                items(sources) { entry ->
                    TextButton(onClick = { source = entry; expanded = false }) {
                        Text((if (entry == selected) "✓ " else "") + entry.label)
                    }
                }
                if (selected != null) {
                    item {
                        OutlinedTextField(model, { model = it }, singleLine = true, label = { Text("模型 ID（可手填）") },
                            isError = choice?.valid() != true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { responses = !responses; direct = false }) {
                            Text(if (responses) "协议：Responses ⇄" else "协议：Chat Completions ⇄")
                        }
                        TextButton(onClick = { direct = !direct; if (direct) responses = true }) {
                            Text(if (direct) "✓ Responses 直连" else "启用 Responses 直连")
                        }
                        if (direct) Text("直连会将所选服务的密钥交给沙盒内的 Codex 进程。仅用于可信环境。", style = MaterialTheme.typography.bodySmall)
                        if (selected.models.isNotEmpty()) TextButton(onClick = { expanded = !expanded }) {
                            Text(if (expanded) "收起模型列表" else "从已配置模型选择 ›")
                        }
                    }
                    if (expanded) items(selected.models) { id ->
                        TextButton(onClick = { model = id; expanded = false }) { Text(id) }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = choice?.valid() == true, onClick = {
            choice?.let { controller.saveCodexChoice(it) }; open = false
        }) { Text("保存") } },
        dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
    )
}
