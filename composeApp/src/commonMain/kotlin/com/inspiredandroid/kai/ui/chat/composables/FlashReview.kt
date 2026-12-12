package com.inspiredandroid.kai.ui.chat.composables

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inspiredandroid.kai.data.DataRepository
import com.inspiredandroid.kai.data.ServiceEntry
import com.inspiredandroid.kai.ui.rememberCopyToClipboard
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.*
import org.koin.compose.koinInject

@Composable
internal fun FlashReview(selected: ServiceEntry, images: List<PlatformFile>, insert: (String) -> Unit) {
    var mode by remember { mutableStateOf("") }
    Row(Modifier.padding(horizontal = 12.dp)) {
        TextButton(onClick = { mode = "识图" }) { Text("Flash 识图") }
        TextButton(onClick = { mode = "提取文字" }) { Text("提取文字") }
    }
    if (mode.isEmpty()) return
    val repo = koinInject<DataRepository>()
    val scope = rememberCoroutineScope()
    val copy = rememberCopyToClipboard()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { mode = "" },
        title = { Text("DeepSeek Flash · $mode") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    busy -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("正在识别 ${images.size} 张图片…")
                    }
                    result.isNotEmpty() -> {
                        Text("核对后可复制，或用文字替换附件。发送时 ${selected.modelId} 只收到识别文字和你的问题。", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(result, { result = it }, minLines = 3, maxLines = 9)
                        TextButton(onClick = { copy(result) }) { Text("复制文字") }
                    }
                    else -> {
                        Text("将 ${images.size} 张图片发送给当前账号的 deepseek-flash，不带聊天记录。单独计费，不自动发给主模型。")
                        if (failed) Text("未获取识别结果，图片和草稿已保留。请检查图片大小、网络和额度。", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (!busy && result.isEmpty()) TextButton(onClick = {
                busy = true
                failed = false
                scope.launch {
                    try {
                        result = withContext(Dispatchers.Default) { repo.flashRead(selected.instanceId, images, mode == "提取文字") }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                    finally { busy = false }
                }
            }) { Text(if (failed) "重试" else "开始识别") }
            else if (!busy) TextButton(enabled = result.isNotBlank(), onClick = {
                insert(result)
                mode = ""
            }) { Text("加入草稿") }
        },
        dismissButton = { TextButton(onClick = { mode = "" }) { Text(if (busy) "取消" else "关闭") } },
    )
}
