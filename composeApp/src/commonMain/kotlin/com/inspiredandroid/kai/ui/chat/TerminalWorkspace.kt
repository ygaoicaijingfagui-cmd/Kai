package com.inspiredandroid.kai.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import com.inspiredandroid.kai.SandboxController
import com.inspiredandroid.kai.data.AppSettings
import com.inspiredandroid.kai.ui.sandbox.SandboxSessionViewModel
import com.inspiredandroid.kai.ui.sandbox.SessionChipRow
import com.inspiredandroid.kai.ui.settings.TerminalContent
import com.inspiredandroid.kai.ui.settings.TerminalDarkBg
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt

internal enum class TerminalPane { Closed, Split, Collapsed, Full }
private const val RatioKey = "terminal_split_ratio"

@Composable
internal fun TerminalWorkspace(
    modifier: Modifier,
    pane: TerminalPane,
    onPane: (TerminalPane) -> Unit,
    standalone: @Composable () -> Unit,
    chat: @Composable ColumnScope.() -> Unit,
) {
    val settings = if (!LocalInspectionMode.current && pane != TerminalPane.Closed) koinInject<AppSettings>().settings else null
    var top by rememberSaveable { mutableStateOf(true) }
    var ratio by remember(settings) { mutableStateOf(settings?.getFloat(RatioKey, .4f)?.coerceIn(.2f, .8f) ?: .4f) }
    BoxWithConstraints(modifier) {
        val available = (maxHeight - 40.dp).coerceAtLeast(1.dp)
        val pixels = with(androidx.compose.ui.platform.LocalDensity.current) { available.toPx() }
        // Temporary keyboard constraints must never overwrite the user's preference.
        val minimum = (104.dp / available).coerceIn(.2f, .5f)
        val share = ratio.coerceIn(minimum, 1f - minimum)
        val split = pane == TerminalPane.Split
        Column(Modifier.fillMaxSize()) {
            // Stable keys keep the composer and terminal attached when exchanging positions.
            for (slot in if (top) 0..2 else 2 downTo 0) key(slot) {
                when (slot) {
                    0 -> if (split) {
                        val vm = koinViewModel<SandboxSessionViewModel>()
                        Column(Modifier.fillMaxWidth().weight(share).clipToBounds()) {
                            SessionChipRow(vm)
                            TerminalContent(
                                sandboxController = koinInject<SandboxController>(),
                                sessionViewModel = vm,
                                darkBackground = true,
                                autoFocus = false,
                                modifier = Modifier.weight(1f).fillMaxWidth().background(TerminalDarkBg),
                            )
                        }
                    } else if (pane == TerminalPane.Full) {
                        Box(Modifier.weight(1f)) { standalone() }
                    }
                    1 -> if (pane != TerminalPane.Closed) {
                        Row(
                            Modifier.fillMaxWidth().height(40.dp).background(MaterialTheme.colorScheme.surfaceVariant),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val drag = rememberDraggableState { dy ->
                                ratio = (ratio.coerceIn(minimum, 1f - minimum) + (if (top) dy else -dy) / pixels)
                                    .coerceIn(minimum, 1f - minimum)
                            }
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .draggable(drag, Orientation.Vertical, enabled = split, onDragStopped = { settings?.putFloat(RatioKey, ratio) })
                                    .pointerInput(split, settings) {
                                        if (split) detectTapGestures(onDoubleTap = {
                                            ratio = .5f
                                            settings?.putFloat(RatioKey, ratio)
                                        })
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (split) "━  终端 ${(share * 100).roundToInt()}%" else "终端", style = MaterialTheme.typography.labelMedium)
                            }
                            if (split) PaneButton("互换") { top = !top }
                            if (!split) PaneButton("分屏") { onPane(TerminalPane.Split) }
                            if (pane != TerminalPane.Collapsed) PaneButton("收起") { onPane(TerminalPane.Collapsed) }
                            if (pane != TerminalPane.Full) PaneButton("全屏") { onPane(TerminalPane.Full) }
                            PaneButton("关闭") { onPane(TerminalPane.Closed) }
                        }
                    }
                    2 -> if (pane != TerminalPane.Full) {
                        Column(Modifier.fillMaxWidth().weight(if (split) 1f - share else 1f).clipToBounds(), content = chat)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneButton(label: String, click: () -> Unit) {
    Box(Modifier.width(50.dp).fillMaxHeight().clickable(onClick = click), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
