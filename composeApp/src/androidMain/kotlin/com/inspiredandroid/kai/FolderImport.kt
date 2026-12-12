package com.inspiredandroid.kai

import android.provider.DocumentsContract as Docs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

@Composable
internal fun FolderImport(receive: (List<Pair<String, String>>) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) scope.launch {
            busy = true
            try {
                val docs = withContext(Dispatchers.IO) {
                    val found = mutableListOf<Pair<String, String>>()
                    val children = Docs.buildChildDocumentsUriUsingTree(tree, Docs.getTreeDocumentId(tree))
                    val cols = arrayOf(Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_DISPLAY_NAME, Docs.Document.COLUMN_MIME_TYPE)
                    resolver.query(children, cols, null, null, null)?.use { c ->
                        var scanned = 0
                        while (found.size < 12 && scanned++ < 250 && c.moveToNext()) {
                            ensureActive()
                            val name = c.getString(1) ?: continue
                            if (c.getString(2) == Docs.Document.MIME_TYPE_DIR || name.substringAfterLast('.').lowercase() !in setOf("txt", "md", "csv")) continue
                            val uri = Docs.buildDocumentUriUsingTree(tree, c.getString(0))
                            val text = runCatching {
                                resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                                    val buf = CharArray(4000)
                                    var n = 0
                                    while (n < buf.size) {
                                        val r = reader.read(buf, n, buf.size - n)
                                        if (r <= 0) break
                                        n += r
                                    }
                                    String(buf, 0, n)
                                }
                            }.getOrNull() ?: continue
                            if (text.isNotBlank()) found.add(name.take(120) to text)
                        }
                    }
                    found
                }
                if (docs.isNotEmpty()) receive(docs)
                note = if (docs.isEmpty()) "未找到可读文本，保留原库" else "已读取 ${docs.size} 份文本"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { note = "读取失败，请重新授权或换一个文件夹" }
            finally { busy = false }
        }
    }
    OutlinedButton(enabled = !busy, onClick = { picker.launch(null) }) { Text(if (busy) "读取中…" else "选择文件夹并替换本地库") }
    if (note.isNotBlank()) Text(note)
}
