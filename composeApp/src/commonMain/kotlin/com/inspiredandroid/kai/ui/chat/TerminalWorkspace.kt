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
import com.inspiredandroid.kai.SandboxController
import com.inspiredandroid.kai.data.AppSettings
import com.inspiredandroid.kai.ui.sandbox.SandboxSessionViewModel
import com.inspiredandroid.kai.ui.sandbox.SessionChipRow
import com.inspiredandroid.kai.ui.settings.TerminalContent
import com.inspiredandroid.kai.ui.settings.TerminalDarkBg
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

internal enum class TerminalPane { Closed, Split, Full }
private const val RatioKey = "terminal_split_ratio"

@Composable
internal fun TerminalWorkspace(
    modifier: Modifier,
    pane: TerminalPane,
    standalone: @Composable () -> Unit,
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
