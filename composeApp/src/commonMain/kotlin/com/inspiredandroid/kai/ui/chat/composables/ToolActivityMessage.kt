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
import org.jetbrains.compose.resources.stringResource
import kai.composeapp.generated.resources.Res
import kai.composeapp.generated.resources.activity_running
import kai.composeapp.generated.resources.activity_returned

/** Tool output is plain selectable text, never interpreted as interactive model UI. */
@Composable
internal fun ToolActivityMessage(name: String, output: String, running: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = "${if (running) stringResource(Res.string.activity_running) else stringResource(Res.string.activity_returned)} · $name ${if (expanded) "▾" else "▸"}",
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(8.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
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
