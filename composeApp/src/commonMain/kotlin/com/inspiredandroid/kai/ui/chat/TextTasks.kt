package com.inspiredandroid.kai.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.inspiredandroid.kai.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import org.koin.compose.koinInject

@Serializable
internal data class TextWork(
    val id: Long, val prompt: String, val instance: String, val model: String,
    val stage: String = "排队中", val plan: String = "", val answer: String = "",
) {
    val live get() = stage in listOf("排队中", "制定计划", "生成结果")
}

// Singleton. UI events and job state transitions are confined to Main.
internal class TextTasks(private val repo: DataRepository, private val settings: AppSettings) {
    private val scope = MainScope()
    private val jobs = mutableMapOf<Long, Job>()
    private val codec = ListSerializer(TextWork.serializer())
    var warning by mutableStateOf("")
    var rows by mutableStateOf(runCatching {
        SharedJson.decodeFromString(codec, settings.readTextTasks()).map {
            if (it.live) it.copy(stage = "已中断") else it
        }
    }.getOrElse { warning = "历史读取失败，暂不写入"; emptyList() })
        private set
    private var next = rows.maxOfOrNull { it.id } ?: 0L
    fun provider() = repo.getServiceEntries().firstOrNull()?.takeUnless { Service.fromId(it.serviceId).isOnDevice }
    private fun save(list: List<TextWork>) {
        val history = list.filterNot { it.live }.takeLast(20)
        rows = list.filter { it.live || it in history }
        if (warning.isEmpty()) runCatching { settings.writeTextTasks(SharedJson.encodeToString(codec, rows)) }
            .onFailure { warning = "保存失败，本次变更仅在内存中" }
    }
    private fun change(row: TextWork) = save(rows.map { if (it.id == row.id) row else it })
    fun enqueue(text: String, service: ServiceEntry) {
        if (text.isBlank() || rows.count { it.live } >= 10) return
        save(rows + TextWork(++next, text.trim(), service.instanceId, service.modelId))
        drain()
    }
    fun stop(row: TextWork) {
        if (row !in rows) return
        if (!row.live) { save(rows - row); return }
        change(row.copy(stage = "已取消"))
        jobs[row.id]?.cancel()
    }
    private fun drain() {
        while (jobs.size < 2) {
            val row = rows.firstOrNull { it.stage == "排队中" } ?: break
            change(row.copy(stage = "制定计划"))
            val job = scope.launch(start = CoroutineStart.LAZY) {
                var current = row.copy(stage = "制定计划")
                suspend fun ask(input: String): String {
                    ensureActive()
                    check(repo.getServiceEntries().any { it.instanceId == row.instance && it.modelId == row.model })
                    val result = repo.askSilentlyWithInstance(row.instance, input, 120000L).trim()
                    ensureActive()
                    check(result.isNotEmpty())
                    return result
                }
                try {
                    val plan = ask("为下面的纯文本任务写出不超过三步的简短计划，不执行任务：\n${row.prompt}").take(1500)
                    current = row.copy(stage = "生成结果", plan = plan)
                    change(current)
                    val answer = ask("请完成以下纯文本任务，直接交付结果。没有外部工具，不得声称已执行外部操作。\n任务：${row.prompt}\n参考计划：$plan")
                    change(current.copy(stage = "已完成", answer = if (answer.length > 12000) answer.take(12000) + "…（已截断）" else answer))
                } catch (e: Exception) {
                    ensureActive()
                    change(current.copy(stage = "失败", answer = "请检查模型配置、网络和额度。"))
                }
            }
            job.invokeOnCompletion {
                scope.launch {
                    jobs.remove(row.id)
                    drain()
                }
            }
            jobs[row.id] = job
            job.start()
        }
    }
}

@Composable
internal fun TextTaskCenter() {
    val tasks = koinInject<TextTasks>()
    val rows = tasks.rows
    val waiting = rows.count { it.stage == "排队中" }
    val active = rows.count { it.live }
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    TextButton(onClick = { open = true }) { Text("任务中心 · ${active - waiting} 运行 · $waiting 排队") }
    if (!open) return
    val service = tasks.provider()
    Dialog(onDismissRequest = { open = false }) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f).padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("文本任务", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { open = false }) { Text("关闭") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(if (service == null) "请先配置云端模型并排在首位" else "${service.serviceName} · ${service.modelId} · 每项先计划再生成，最多两次模型请求。")
                        Text("独立于聊天，不调用工具。并行 2 项，保留最近 20 条记录，重启不自动重发。", style = MaterialTheme.typography.bodySmall)
                        if (tasks.warning.isNotEmpty()) Text(tasks.warning, color = MaterialTheme.colorScheme.error)
                        OutlinedTextField(value = draft, onValueChange = { draft = it.take(4000) }, label = { Text("输入独立任务") }, maxLines = 4)
                        Button(enabled = service != null && draft.isNotBlank() && active < 10, onClick = {
                            if (service != null) { tasks.enqueue(draft, service); draft = "" }
                        }) { Text(if (active >= 10) "队列已满" else "加入队列") }
                    }
                    items(rows.filter { it.live } + rows.filterNot { it.live }.asReversed(), key = { it.id }) { row ->
                        var expanded by remember { mutableStateOf(false) }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text("#${row.id} · ${row.stage} · ${row.model}", color = MaterialTheme.colorScheme.primary)
                                SelectionContainer {
                                    Column {
                                        Text(row.prompt, maxLines = if (expanded) Int.MAX_VALUE else 2)
                                        if (expanded && row.plan.isNotEmpty()) Text("计划\n${row.plan}")
                                        if (expanded && row.answer.isNotEmpty()) Text(row.answer)
                                    }
                                }
                                Row {
                                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "详情") }
                                    if (!row.live) TextButton(enabled = draft.isBlank(), onClick = { draft = row.prompt }) { Text("复用") }
                                    TextButton(onClick = { tasks.stop(row) }) { Text(if (row.live) "取消" else "删除") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
