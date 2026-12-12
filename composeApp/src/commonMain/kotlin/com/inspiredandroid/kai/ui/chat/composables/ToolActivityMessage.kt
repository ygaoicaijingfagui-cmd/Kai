package com.inspiredandroid.kai.ui.chat.composables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Tool output is plain selectable text, never interpreted as interactive model UI. */
@Composable
internal fun ToolActivityMessage(name: String, output: String, running: Boolean, millis: Long? = null) {
    val result = remember(output) {
        runCatching { kotlinx.serialization.json.Json.parseToJsonElement(output) as? kotlinx.serialization.json.JsonObject }.getOrNull()
    }
    val code = result?.get("exit_code")?.toString()?.toIntOrNull()
    val failed = result?.get("success")?.toString() == "false" ||
        result?.get("error")?.toString()?.let { it != "null" && it != "\"\"" && it != "false" } == true || (code != null && code != 0)
    val status = when {
        running -> "● 正在执行"
        failed -> "✕ 失败"
        result?.get("success")?.toString() == "true" || code == 0 -> "✓ 成功"
        else -> "已返回"
    }
    val duration = millis?.let { " · $it ms" }.orEmpty()
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = "$status · $name$duration ${if (expanded) "▾" else "▸"}",
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(8.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        if (expanded && output.isNotBlank()) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    text = output.take(12000),
                    modifier = Modifier.padding(8.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
