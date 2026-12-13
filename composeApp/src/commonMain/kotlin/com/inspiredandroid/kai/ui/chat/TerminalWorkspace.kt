package com.inspiredandroid.kai.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.inspiredandroid.kai.data.AppSettings
import org.koin.compose.koinInject

internal enum class TerminalPane { Closed, Split, Full }
private const val RatioKey = "terminal_split_ratio"

@Composable
internal fun TerminalWorkspace(
    modifier: Modifier,
    pane: TerminalPane,
    terminal: @Composable () -> Unit,
    chat: @Composable ColumnScope.() -> Unit,
) {
    val settings = if (!LocalInspectionMode.current && pane != TerminalPane.Closed) koinInject<AppSettings>().settings else null
    var ratio by remember(settings) { mutableStateOf(settings?.getFloat(RatioKey, .4f)?.coerceIn(.2f, .8f) ?: .4f) }
    BoxWithConstraints(modifier) {
        val dividerHeight = 4.dp
        val available = (maxHeight - dividerHeight).coerceAtLeast(1.dp)
        val pixels = with(androidx.compose.ui.platform.LocalDensity.current) { available.toPx() }
        // Temporary keyboard constraints must never overwrite the user's preference.
        val minimum = (104.dp / available).coerceIn(.2f, .5f)
        val share = ratio.coerceIn(minimum, 1f - minimum)
        val split = pane == TerminalPane.Split
        Column(Modifier.fillMaxSize()) {
            for (slot in 0..2) key(slot) {
                when (slot) {
                    // Keep the PTY and its coroutine attached while only the pane height changes.
                    0 -> if (pane != TerminalPane.Closed) {
                        Box(Modifier.fillMaxWidth().weight(if (split) share else 1f).clipToBounds()) {
                            terminal()
                        }
                    }
                    1 -> if (split) {
                        val drag = rememberDraggableState { dy ->
                            ratio = (ratio.coerceIn(minimum, 1f - minimum) + dy / pixels).coerceIn(minimum, 1f - minimum)
                        }
                        Box(
                            Modifier.fillMaxWidth().height(dividerHeight)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                                .draggable(drag, Orientation.Vertical, onDragStopped = {
                                    settings?.putFloat(RatioKey, ratio)
                                }),
                        )
                    }
                    2 -> if (pane != TerminalPane.Full) {
                        Column(Modifier.fillMaxWidth().weight(if (split) 1f - share else 1f).clipToBounds(), content = chat)
                    }
                }
            }
        }
    }
}
