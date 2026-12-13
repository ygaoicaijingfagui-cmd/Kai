@file:OptIn(ExperimentalMaterial3Api::class)

package com.inspiredandroid.kai.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.inspiredandroid.kai.canWriteMediaFolder
import com.inspiredandroid.kai.createSecureSettings
import com.inspiredandroid.kai.data.MediaKind
import com.inspiredandroid.kai.data.MediaServiceConfig
import com.inspiredandroid.kai.data.MediaStore
import com.inspiredandroid.kai.decodeToImageBitmap
import com.inspiredandroid.kai.getBackgroundDispatcher
import com.inspiredandroid.kai.httpClient
import com.inspiredandroid.kai.network.MediaGenerator
import com.inspiredandroid.kai.network.MediaOutput
import com.inspiredandroid.kai.saveMediaFile
import com.inspiredandroid.kai.ui.KaiOutlinedTextField
import com.inspiredandroid.kai.ui.kaiAdaptiveCardBorder
import com.inspiredandroid.kai.ui.kaiAdaptiveCardColors
import io.ktor.client.plugins.HttpTimeout
import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// A paid request outlives the settings tab, but not the app process.
private object MediaSession {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val generator by lazy {
        MediaGenerator(httpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 300_000L
                socketTimeoutMillis = 300_000L
            }
        })
    }
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var savedPaths by mutableStateOf<List<String>>(emptyList())
    var preview by mutableStateOf<ImageBitmap?>(null)
}

@Composable
internal fun MediaContent() = with(MediaSession) {
    val store = remember { MediaStore(createSecureSettings()) }
    var services by remember { mutableStateOf(store.services()) }
    var folder by remember { mutableStateOf(store.folder()) }
    var editor by remember { mutableStateOf<MediaServiceConfig?>(null) }
    var generating by remember { mutableStateOf<MediaServiceConfig?>(null) }

    fun persist(next: List<MediaServiceConfig>) {
        services = next
        store.saveServices(next)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            Modifier.fillMaxWidth(),
            colors = kaiAdaptiveCardColors(),
            border = kaiAdaptiveCardBorder(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("产物文件夹", style = MaterialTheme.typography.titleMedium)
                Text(
                    "生成的图片和视频存放在这里，写绝对路径。Download 目录在相册和文件管理器里都能直接看到。",
                    style = MaterialTheme.typography.bodySmall,
                )
                KaiOutlinedTextField(
                    value = folder,
                    onValueChange = {
                        folder = it
                        store.setFolder(it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("文件夹") },
                    placeholder = { Text(MediaStore.DEFAULT_FOLDER) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        folder = MediaStore.DEFAULT_FOLDER
                        store.setFolder(MediaStore.DEFAULT_FOLDER)
                    }) { Text("用默认目录") }
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = kaiAdaptiveCardColors(),
            border = kaiAdaptiveCardBorder(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("生图 / 视频服务", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        editor = MediaServiceConfig(
                            id = "media-" + Random.nextLong().toString(16),
                            name = "",
                            kind = MediaKind.IMAGE,
                            baseUrl = "https://",
                            apiKey = "",
                            model = "",
                        )
                    }) { Text("添加") }
                }

                if (services.isEmpty()) {
                    Text(
                        "还没有配置。添加一个服务，填服务商地址（含 /v1）、密钥和模型 ID 即可。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                services.forEach { service ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                service.name.ifBlank { service.model },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                buildString {
                                    append(if (service.kind == MediaKind.IMAGE) "图片" else "视频")
                                    append(" · ")
                                    append(service.model)
                                    if (service.kind == MediaKind.IMAGE) {
                                        append(" · ")
                                        append(service.size)
                                    } else {
                                        append(" · ")
                                        append(service.resolution)
                                        append(" · ")
                                        append(service.duration)
                                        append("s")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(service.baseUrl, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { editor = service }) { Text("编辑") }
                        TextButton(onClick = {
                            persist(services.filterNot { it.id == service.id })
                        }) { Text("删除") }
                    }
                }

                if (services.isNotEmpty()) {
                    Button(
                        enabled = !busy,
                        onClick = { generating = services.first() },
                    ) { Text("生成") }
                }
            }
        }

        if (busy || status.isNotBlank() || savedPaths.isNotEmpty() || error != null) {
            Card(
                Modifier.fillMaxWidth(),
                colors = kaiAdaptiveCardColors(),
                border = kaiAdaptiveCardBorder(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)
                    error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    preview?.let {
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth().height(240.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                    savedPaths.forEach { path ->
                        Text(path, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    editor?.let { draft ->
        MediaServiceEditorDialog(
            draft = draft,
            onDismiss = { editor = null },
            onSave = { updated ->
                val exists = services.any { it.id == updated.id }
                persist(if (exists) services.map { if (it.id == updated.id) updated else it } else services + updated)
                editor = null
            },
        )
    }

    generating?.let { target ->
        MediaGenerateDialog(
            services = services,
            initial = target,
            onDismiss = { if (!busy) generating = null },
            onGenerate = { service, prompt, count ->
                if (busy) return@MediaGenerateDialog
                busy = true
                generating = null
                val destination = folder.trim().ifBlank { MediaStore.DEFAULT_FOLDER }
                scope.launch {
                    error = null
                    savedPaths = emptyList()
                    preview = null
                    status = "检查保存目录…"
                    var submitted = false
                    try {
                        if (!withContext(getBackgroundDispatcher()) { canWriteMediaFolder(destination) }) {
                            error = "目录不可写，未提交生成。请检查文件权限或更换目录。"
                            status = destination
                            return@launch
                        }
                        submitted = true
                        status = "请求 ${service.model}…"
                        val image = service.kind == MediaKind.IMAGE
                        val outputs: List<MediaOutput> = if (image) {
                            withContext(getBackgroundDispatcher()) { generator.generateImages(service, prompt, count) }
                        } else {
                            listOf(generator.generateVideo(service, prompt) { status = it })
                        }
                        val stamp = Clock.System.now().toEpochMilliseconds()
                        val paths = withContext(getBackgroundDispatcher()) {
                            outputs.mapNotNull { output ->
                                val ext = output.extension() ?: return@mapNotNull null
                                saveMediaFile(destination, "$stamp-${output.baseName}.$ext", output.bytes)
                            }
                        }
                        savedPaths = paths
                        val expected = if (image) count else 1
                        status = if (paths.size == expected) {
                            "已保存 ${paths.size} 个文件"
                        } else {
                            "已保存 ${paths.size}/$expected 个文件。请检查 $destination 和服务商记录，避免重复扣费。"
                        }
                        if (image) {
                            preview = withContext(getBackgroundDispatcher()) { decodeToImageBitmap(outputs.first().bytes) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        status = if (submitted) "请先核对服务商记录，避免重复提交。" else "未提交生成"
                        error = e.message ?: "生成失败"
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }
}

@Composable
private fun MediaServiceEditorDialog(
    draft: MediaServiceConfig,
    onDismiss: () -> Unit,
    onSave: (MediaServiceConfig) -> Unit,
) {
    var name by remember { mutableStateOf(draft.name) }
    var kind by remember { mutableStateOf(draft.kind) }
    var baseUrl by remember { mutableStateOf(draft.baseUrl) }
    var apiKey by remember { mutableStateOf(draft.apiKey) }
    var model by remember { mutableStateOf(draft.model) }
    var size by remember { mutableStateOf(draft.size) }
    var resolution by remember { mutableStateOf(draft.resolution) }
    var duration by remember { mutableStateOf(draft.duration.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.name.isBlank()) "添加媒体服务" else "编辑媒体服务") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = kind == MediaKind.IMAGE, onClick = { kind = MediaKind.IMAGE })
                    Text("图片", Modifier.padding(end = 12.dp))
                    RadioButton(selected = kind == MediaKind.VIDEO, onClick = { kind = MediaKind.VIDEO })
                    Text("视频")
                }
                KaiOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("名称（随便起）") },
                )
                KaiOutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("HTTPS 服务地址（含 /v1）") },
                    placeholder = { Text("https://api.example.com/v1") },
                )
                KaiOutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    label = { Text("密钥") },
                )
                KaiOutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("模型 ID") },
                    placeholder = { Text(if (kind == MediaKind.IMAGE) "gpt-image-2" else "grok-imagine-video") },
                )
                if (kind == MediaKind.IMAGE) {
                    KaiOutlinedTextField(
                        value = size,
                        onValueChange = { size = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("尺寸") },
                        placeholder = { Text("1024x1024") },
                    )
                } else {
                    KaiOutlinedTextField(
                        value = resolution,
                        onValueChange = { resolution = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("分辨率") },
                        placeholder = { Text("720p") },
                    )
                    KaiOutlinedTextField(
                        value = duration,
                        onValueChange = { duration = it.filter { ch -> ch.isDigit() } },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("时长（秒）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = validMediaUrl(baseUrl) && model.isNotBlank() && apiKey.isNotBlank() &&
                    (kind == MediaKind.IMAGE || (duration.toIntOrNull() ?: 0) > 0),
                onClick = {
                    onSave(
                        draft.copy(
                            name = name.trim(),
                            kind = kind,
                            baseUrl = baseUrl.trim(),
                            apiKey = apiKey.trim(),
                            model = model.trim(),
                            size = size.trim(),
                            resolution = resolution.trim(),
                            duration = duration.toIntOrNull() ?: 8,
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun MediaGenerateDialog(
    services: List<MediaServiceConfig>,
    initial: MediaServiceConfig,
    onDismiss: () -> Unit,
    onGenerate: (MediaServiceConfig, String, Int) -> Unit,
) {
    var selected by remember { mutableStateOf(initial) }
    var prompt by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("1") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("生成") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                services.forEach { service ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected.id == service.id, onClick = { selected = service })
                        Column(Modifier.weight(1f)) {
                            Text(service.name.ifBlank { service.model }, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                (if (service.kind == MediaKind.IMAGE) "图片 · " else "视频 · ") + service.model,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                KaiOutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    label = { Text("提示词") },
                )
                if (selected.kind == MediaKind.IMAGE) {
                    KaiOutlinedTextField(
                        value = count,
                        onValueChange = { count = it.filter { ch -> ch.isDigit() } },
                        modifier = Modifier.width(120.dp),
                        singleLine = true,
                        label = { Text("张数（1–8）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                Text(
                    "费用按服务商标准结算；图片按张、视频按条计费。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = prompt.isNotBlank() && validMediaUrl(selected.baseUrl) && selected.apiKey.isNotBlank() &&
                    (selected.kind == MediaKind.VIDEO || (count.toIntOrNull() ?: 0) in 1..8),
                onClick = { onGenerate(selected, prompt.trim(), count.toIntOrNull() ?: 1) },
            ) { Text("开始") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun validMediaUrl(value: String): Boolean {
    val url = value.trim()
    return url.startsWith("https://", ignoreCase = true) && url.drop(8).substringBefore('/').isNotBlank() &&
        url.none { it.isWhitespace() || it == '?' || it == '#' || it == '@' }
}
