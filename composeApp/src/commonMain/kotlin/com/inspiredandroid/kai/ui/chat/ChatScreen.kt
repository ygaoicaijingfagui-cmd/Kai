@file:OptIn(
    ExperimentalFoundationApi::class,
)

package com.inspiredandroid.kai.ui.chat

import com.inspiredandroid.kai.data.ModelCatalog
import com.inspiredandroid.kai.data.estimatedTextTokens
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment.Companion.BottomCenter
import androidx.compose.ui.Alignment.Companion.CenterEnd
import androidx.compose.ui.Alignment.Companion.CenterHorizontally
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inspiredandroid.kai.BackIcon
import com.inspiredandroid.kai.TerminalLine
import com.inspiredandroid.kai.data.Service
import com.inspiredandroid.kai.data.supportsAgenticFlows
import com.inspiredandroid.kai.getBackgroundDispatcher
import com.inspiredandroid.kai.onDragAndDropEventDropped
import com.inspiredandroid.kai.ui.build.KaiBuildScreen
import com.inspiredandroid.kai.ui.chat.composables.BotMessage
import com.inspiredandroid.kai.ui.chat.composables.ChatHistorySheet
import com.inspiredandroid.kai.ui.chat.composables.CircleIconButton
import com.inspiredandroid.kai.ui.chat.composables.EmptyState
import com.inspiredandroid.kai.ui.chat.composables.ErrorMessage
import com.inspiredandroid.kai.ui.chat.composables.FreeProviderSuggestionsPanel
import com.inspiredandroid.kai.ui.chat.composables.HeartbeatBanner
import com.inspiredandroid.kai.ui.chat.composables.PendingSmsBanners
import com.inspiredandroid.kai.ui.chat.composables.QuestionInput
import com.inspiredandroid.kai.ui.chat.composables.ServiceSelector
import com.inspiredandroid.kai.ui.chat.composables.TopBar
import com.inspiredandroid.kai.ui.chat.composables.TrailingIcon
import com.inspiredandroid.kai.ui.chat.composables.UserMessage
import com.inspiredandroid.kai.ui.chat.composables.ToolActivityMessage
import com.inspiredandroid.kai.ui.chat.composables.WaitingResponseRow
import com.inspiredandroid.kai.ui.chat.composables.uiErrorText
import com.inspiredandroid.kai.ui.components.LogoAnimation
import com.inspiredandroid.kai.ui.components.VerticalScrollbarForList
import com.inspiredandroid.kai.ui.components.animatedGradientBorder
import com.inspiredandroid.kai.ui.dynamicui.FrozenSubmission
import com.inspiredandroid.kai.ui.dynamicui.KaiUiRenderer
import com.inspiredandroid.kai.ui.dynamicui.toSpeakableText
import com.inspiredandroid.kai.ui.handCursor
import com.inspiredandroid.kai.ui.markdown.KaiUiBlock
import com.inspiredandroid.kai.ui.markdown.parseMarkdown
import com.inspiredandroid.kai.ui.sandbox.SandboxTabsContent
import com.inspiredandroid.kai.ui.settings.SandboxUiState
import com.inspiredandroid.kai.ui.settings.SandboxViewModel
import com.inspiredandroid.kai.PreviewHooks
import io.github.vinceglb.filekit.extension
import kai.composeapp.generated.resources.Res
import kai.composeapp.generated.resources.fallback_answered_by
import kai.composeapp.generated.resources.fallback_service_failed
import kai.composeapp.generated.resources.fallback_trying_next
import kai.composeapp.generated.resources.ic_stop
import kai.composeapp.generated.resources.interactive_back_content_description
import kai.composeapp.generated.resources.interactive_exit_content_description
import kai.composeapp.generated.resources.interactive_title
import kai.composeapp.generated.resources.interactive_ui_parsing_failed
import kai.composeapp.generated.resources.interactive_welcome_subtitle
import kai.composeapp.generated.resources.interactive_welcome_title
import kai.composeapp.generated.resources.scroll_to_bottom_content_description
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import nl.marc_apps.tts.TextToSpeechInstance
import nl.marc_apps.tts.errors.TextToSpeechSynthesisInterruptedError
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ChatScreen(
    viewModel: ChatViewModel = koinViewModel(),
    textToSpeech: TextToSpeechInstance?,
    onNavigateToSettings: () -> Unit,
    isSandboxAvailable: Boolean = false,
    isKaiBuildAvailable: Boolean = false,
    navigationTabBar: (@Composable () -> Unit)? = null,
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    com.inspiredandroid.kai.ui.settings.ChatMediaConfirmation(uiState.currentConversationId)

    ChatScreenContent(
        uiState = uiState,
        textToSpeech = textToSpeech,
        onNavigateToSettings = onNavigateToSettings,
        isSandboxAvailable = isSandboxAvailable,
        isKaiBuildAvailable = isKaiBuildAvailable,
        navigationTabBar = navigationTabBar,
    )
}

@Composable
fun ChatScreenContent(
    uiState: ChatUiState,
    textToSpeech: TextToSpeechInstance? = null,
    onNavigateToSettings: () -> Unit = {},
    isSandboxAvailable: Boolean = false,
    isKaiBuildAvailable: Boolean = false,
    navigationTabBar: (@Composable () -> Unit)? = null,
    initialSandboxOpen: Boolean = false,
    previewSandboxState: SandboxUiState? = null,
    previewSandboxLines: ImmutableList<TerminalLine> = persistentListOf(),
) {
    // Kai Build is a transient surface, not a conversation — unlike interactive
    // mode it needs no persistence beyond surviving configuration changes.
    var isKaiBuildOpen by rememberSaveable { mutableStateOf(false) }

    // Shared text opens a new chat; leave Kai Build so the composer is visible.
    LaunchedEffect(uiState.composerPrefill) {
        if (uiState.composerPrefill != null && isKaiBuildOpen) {
            isKaiBuildOpen = false
        }
    }

    when {
        uiState.isInteractiveMode && !uiState.isRestoring -> InteractiveModeScreen(
            uiState = uiState,
        )

        isKaiBuildOpen -> KaiBuildScreen(onExit = { isKaiBuildOpen = false })

        else -> ChatModeScreen(
            uiState = uiState,
            textToSpeech = textToSpeech,
            onNavigateToSettings = onNavigateToSettings,
            isSandboxAvailable = isSandboxAvailable,
            onOpenKaiBuild = { isKaiBuildOpen = true }.takeIf { isKaiBuildAvailable },
            navigationTabBar = navigationTabBar,
            initialSandboxOpen = initialSandboxOpen,
            previewSandboxState = previewSandboxState,
            previewSandboxLines = previewSandboxLines,
        )
    }
}

// --- Interactive Mode ---

@Composable
private fun InteractiveModeScreen(
    uiState: ChatUiState,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    // Intercept system back to exit interactive mode instead of closing the app
    com.inspiredandroid.kai.PlatformBackHandler(enabled = true) {
        uiState.actions.exitInteractiveMode()
    }

    val hasAssistantResponse = remember(uiState.history) {
        uiState.history.any { it.role == History.Role.ASSISTANT }
    }
    // Interactive mode drives a tool-calling loop and emits kai-ui JSON, so the
    // switcher only lists services/models capable of agentic flows.
    val interactiveServices = remember(uiState.availableServices) {
        uiState.availableServices
            .filter { supportsAgenticFlows(it.serviceId, it.modelId) }
            .toImmutableList()
    }
    var inputExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(hasAssistantResponse, uiState.history.size) {
        if (hasAssistantResponse) inputExpanded = false
    }
    val showFullInput = inputExpanded && !uiState.isLoading
    var questionInputText by remember(uiState.actions, uiState.currentConversationId) {
        uiState.actions.draftFor?.invoke(uiState.currentConversationId.orEmpty()) ?: mutableStateOf(TextFieldValue(""))
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            // Top bar with back and close
            InteractiveModeTopBar(
                onBack = uiState.actions.goBackInteractiveMode,
                onExit = uiState.actions.exitInteractiveMode,
                isLoading = uiState.isLoading,
                showBack = hasAssistantResponse,
            )

            Box(
                modifier = Modifier.fillMaxSize(),
            ) {
                // Content area fills remaining space
                if (!hasAssistantResponse && !uiState.isLoading) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        LogoAnimation()
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(Res.string.interactive_welcome_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(Res.string.interactive_welcome_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                } else {
                    SelectionContainer {
                        InteractiveModeContent(
                            uiState = uiState,
                            modifier = Modifier.fillMaxSize(),
                            bottomPadding = 88.dp,
                        )
                    }
                }

                // Full QuestionInput stays in the column flow
                if (showFullInput) {
                    QuestionInput(
                        modifier = Modifier.align(Alignment.BottomEnd),
                        files = uiState.files,
                        addFile = uiState.actions.addFile,
                        removeFile = uiState.actions.removeFile,
                        ask = {
                            inputExpanded = false
                            uiState.actions.ask(it)
                        },
                        supportedFileExtensions = uiState.supportedFileExtensions,
                        textState = questionInputText,
                        onTextStateChange = { questionInputText = it },
                        isLoading = uiState.isLoading,
                        cancel = uiState.actions.cancel,
                        availableServices = interactiveServices,
                        onSelectService = uiState.actions.selectService,
                        installedSkills = uiState.installedSkills,
                    )
                }
            }
        }

        // Animated gradient frame signals the AI is working, mirroring the
        // "Start Interactive UI" button's border on the empty state.
        if (uiState.isLoading) {
            Box(
                Modifier
                    .matchParentSize()
                    .animatedGradientBorder(cornerRadius = 28.dp),
            )
        }

        // Collapsed pill floats over content at the bottom-end
        if (!showFullInput) {
            val gradientBrush = com.inspiredandroid.kai.ui.gradientBrush
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
                    .border(
                        BorderStroke(2.dp, gradientBrush),
                        RoundedCornerShape(28.dp),
                    )
                    .handCursor()
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (uiState.isLoading) {
                    TrailingIcon(
                        icon = Res.drawable.ic_stop,
                        onClick = { uiState.actions.cancel() },
                        isPulsing = true,
                    )
                } else {
                    CircleIconButton(
                        icon = Icons.Default.Edit,
                        onClick = { inputExpanded = true },
                    )
                }
                if (interactiveServices.size > 1) {
                    ServiceSelector(
                        services = interactiveServices,
                        onSelectService = uiState.actions.selectService,
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(BottomCenter).padding(bottom = 80.dp),
        ) { data ->
            Snackbar(snackbarData = data)
        }
    }
}

@Composable
private fun InteractiveModeTopBar(
    onBack: () -> Unit,
    onExit: () -> Unit,
    isLoading: Boolean,
    showBack: Boolean,
) {
    val iconColor = MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth(),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(
                onClick = onBack,
                enabled = !isLoading,
                modifier = Modifier.handCursor(),
            ) {
                Icon(
                    BackIcon,
                    contentDescription = stringResource(Res.string.interactive_back_content_description),
                    tint = iconColor,
                )
            }
        } else {
            // Placeholder to keep close button aligned right
            Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(Res.string.interactive_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = onExit,
            modifier = Modifier.handCursor(),
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(Res.string.interactive_exit_content_description),
                tint = iconColor,
            )
        }
    }
}

@Composable
private fun InteractiveModeContent(
    uiState: ChatUiState,
    modifier: Modifier = Modifier,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val lastAssistant = remember(uiState.history) { uiState.history.lastRenderedAssistant() }

    Box(modifier.fillMaxWidth()) {
        if (uiState.isLoading && lastAssistant == null) {
            // First load — show centered loading
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                WaitingResponseRow(
                    executingTools = remember { kotlinx.collections.immutable.persistentListOf() },
                )
            }
        } else if (lastAssistant != null) {
            val contentId = lastAssistant.id
            AnimatedContent(
                targetState = contentId,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.fillMaxSize(),
            ) { _ ->
                val blocks = remember(lastAssistant.content) { parseMarkdown(lastAssistant.content).blocks }
                val uiBlocks = blocks.filterIsInstance<KaiUiBlock>()

                if (uiBlocks.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp + bottomPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (block in uiBlocks) {
                            KaiUiRenderer(
                                node = block.node,
                                isInteractive = !uiState.isLoading,
                                onCallback = { event, data ->
                                    uiState.actions.submitUiCallback(event, data)
                                },
                                wrapInCard = false,
                            )
                        }
                    }
                } else if (uiState.error == null) {
                    // AI responded with no valid kai-ui AND there's no API error underneath —
                    // this is a genuine parse failure (retries exhausted). When an API error is
                    // set, the ErrorMessage overlay below takes over with the correct message.
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Column(horizontalAlignment = CenterHorizontally) {
                            Text(
                                text = stringResource(Res.string.interactive_ui_parsing_failed),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Error state
        uiState.error?.let { error ->
            Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                if (uiState.showFreeProviderSuggestions) {
                    FreeProviderSuggestionsPanel(
                        error = error,
                        retry = uiState.actions.retry,
                    )
                } else {
                    ErrorMessage(error = error, retry = uiState.actions.retry)
                }
            }
        }
    }
}

// --- Regular Chat Mode ---

@Composable
private fun ChatModeScreen(
    uiState: ChatUiState,
    textToSpeech: TextToSpeechInstance?,
    onNavigateToSettings: () -> Unit,
    isSandboxAvailable: Boolean,
    onOpenKaiBuild: (() -> Unit)?,
    navigationTabBar: (@Composable () -> Unit)?,
    initialSandboxOpen: Boolean = false,
    previewSandboxState: SandboxUiState? = null,
    previewSandboxLines: ImmutableList<TerminalLine> = persistentListOf(),
) {
    var showHistorySheet by remember { mutableStateOf(false) }
    var pane by rememberSaveable { mutableStateOf(if (initialSandboxOpen) TerminalPane.Full else TerminalPane.Closed) }
    val isSandboxOpen = pane != TerminalPane.Closed
    val sandboxViewModel = if (isSandboxOpen && !LocalInspectionMode.current) koinViewModel<SandboxViewModel>() else null
    val sandboxState = sandboxViewModel?.state?.collectAsStateWithLifecycle()?.value ?: previewSandboxState ?: SandboxUiState()
    val visiblePane = if (isSandboxOpen && !sandboxState.sandboxReady) TerminalPane.Full else pane
    fun revealChat() {
        if (pane == TerminalPane.Full) pane = TerminalPane.Split
    }
    // Hoisted here so the draft survives toggling the sandbox/terminal view, which
    // removes QuestionInput from composition and would otherwise drop the text.
    var questionInputText by remember(uiState.actions, uiState.currentConversationId) {
        uiState.actions.draftFor?.invoke(uiState.currentConversationId.orEmpty()) ?: mutableStateOf(TextFieldValue(""))
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.composerPrefill) {
        val prefill = uiState.composerPrefill ?: return@LaunchedEffect
        questionInputText = TextFieldValue(
            text = prefill,
            selection = TextRange(prefill.length),
        )
        revealChat()
        uiState.actions.consumeComposerPrefill()
    }

    // When the active conversation changes (e.g. user starts a new chat from the
    // top bar or taps the heartbeat banner), collapse the sandbox view so the
    // user lands on the chat they just opened. Tracking the previous id avoids
    // firing on the initial composition — important when returning from Settings,
    // where rememberSaveable has just restored isSandboxOpen.
    var lastConversationId by remember { mutableStateOf(uiState.currentConversationId) }
    LaunchedEffect(uiState.currentConversationId) {
        if (lastConversationId != uiState.currentConversationId) {
            revealChat()
            lastConversationId = uiState.currentConversationId
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val resource = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(getString(resource))
        uiState.actions.clearSnackbar()
    }

    val filteredConversations = remember(uiState.savedConversations, uiState.pendingConversationDeletion) {
        val pendingId = uiState.pendingConversationDeletion
        if (pendingId != null) uiState.savedConversations.filter { it.id != pendingId }.toImmutableList() else uiState.savedConversations
    }

    val historyState = rememberUpdatedState(uiState.history)
    val isShellExecuting by remember {
        derivedStateOf {
            historyState.value.any { it.role == History.Role.TOOL_EXECUTING && it.content == "execute_shell_command" }
        }
    }

    // Restoring the chat after fullscreen must not replay speech or reset its scroll position.
    val listState = rememberLazyListState()
    val componentScope = rememberCoroutineScope()
    if (uiState.history.isNotEmpty()) {
        LaunchedEffect(uiState.history.size) {
            // Capture history at effect start to prevent race conditions
            val history = uiState.history
            if (history.isNotEmpty()) {
                listState.requestScrollToItem(history.lastIndex)
                val lastMessage = history.last()
                if (uiState.isSpeechOutputEnabled && lastMessage.role == History.Role.ASSISTANT) {
                    componentScope.launch(getBackgroundDispatcher()) {
                        textToSpeech?.stop()
                        uiState.actions.setIsSpeaking(true, lastMessage.id)
                        try {
                            textToSpeech?.say(lastMessage.content.toSpeakableText())
                        } catch (_: TextToSpeechSynthesisInterruptedError) {
                            // Speech was interrupted by user
                        } catch (_: Exception) {
                            // Handle TTS errors gracefully (service failure, audio issues, etc.)
                        } finally {
                            uiState.actions.setIsSpeaking(false, lastMessage.id)
                        }
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding().statusBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                textToSpeech = textToSpeech,
                isSpeechOutputEnabled = uiState.isSpeechOutputEnabled,
                isSpeaking = uiState.isSpeaking,
                actions = uiState.actions,
                isChatHistoryEmpty = uiState.history.isEmpty() && !uiState.isLoading,
                hasSavedConversations = filteredConversations.any { it.id != uiState.currentConversationId },
                onNavigateToSettings = onNavigateToSettings,
                isSandboxAvailable = isSandboxAvailable,
                isSandboxOpen = isSandboxOpen,
                isShellExecuting = isShellExecuting,
                onToggleSandbox = { pane = if (isSandboxOpen) TerminalPane.Closed else TerminalPane.Split },
                terminalFullscreen = visiblePane == TerminalPane.Full,
                onToggleTerminalLayout = if (isSandboxOpen && sandboxState.sandboxReady) {
                    { pane = if (pane == TerminalPane.Split) TerminalPane.Full else TerminalPane.Split }
                } else null,
                onShowHistory = {
                    keyboardController?.hide()
                    showHistorySheet = true
                },
                navigationTabBar = navigationTabBar,
            )

            HeartbeatBanner(
                visible = uiState.hasUnreadHeartbeat,
                onTap = {
                    uiState.heartbeatConversationId?.let { uiState.actions.loadConversation(it) }
                    uiState.actions.clearUnreadHeartbeat()
                    revealChat()
                },
                onDismiss = {
                    uiState.actions.clearUnreadHeartbeat()
                },
            )

            PendingSmsBanners(
                drafts = uiState.smsDrafts,
                onSend = uiState.actions.sendSmsDraft,
                onDiscard = uiState.actions.discardSmsDraft,
            )

            uiState.warning?.let { warning ->
                Text(
                    text = stringResource(warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            TerminalWorkspace(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                pane = visiblePane,
                terminal = {
                    SandboxTabsContent(
                        sandboxState = sandboxState,
                        split = visiblePane == TerminalPane.Split,
                        onSetupSandbox = { sandboxViewModel?.onSetupSandbox() },
                        onCancelSandbox = { sandboxViewModel?.onCancelSandbox() },
                        previewLines = previewSandboxLines,
                        modifier = Modifier.fillMaxSize().padding(horizontal = if (visiblePane == TerminalPane.Split) 0.dp else 16.dp),
                    )
                },
            ) {
                if (uiState.isLoading) {
                    TaskStrip(uiState.history)
                } else if (uiState.history.lastOrNull()?.repeatPaused == true) {
                    androidx.compose.material3.TextButton(
                        enabled = uiState.files.isEmpty(),
                        onClick = { uiState.actions.ask("请从上次暂停处继续，先核对已有结果，换一种方法，不要重复已完成的操作。") },
                    ) { Text("继续执行 · 换一种方法") }
                }
                Box(Modifier.weight(1f)) {
                    PreviewHooks.wallpaper.invoke()
                    var isDropping by remember {
                        mutableStateOf(false)
                    }
                    val addFile by rememberUpdatedState(uiState.actions.addFile)
                    val canAcceptDrop by rememberUpdatedState(uiState.supportedFileExtensions.isNotEmpty())
                    val shouldStartDragAndDrop = remember { { _: DragAndDropEvent -> canAcceptDrop } }
                    val dropTarget = remember {
                        object : DragAndDropTarget {
                            override fun onEntered(event: DragAndDropEvent) {
                                super.onEntered(event)
                                isDropping = true
                            }
                            override fun onExited(event: DragAndDropEvent) {
                                super.onExited(event)
                                isDropping = false
                            }
                            override fun onDrop(event: DragAndDropEvent): Boolean {
                                val file = onDragAndDropEventDropped(event)
                                if (file != null) addFile(file)
                                isDropping = false
                                return file != null
                            }
                        }
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .blur(radius = if (isDropping) 4.dp else 0.dp)
                            .dragAndDropTarget(
                                shouldStartDragAndDrop = shouldStartDragAndDrop,
                                target = dropTarget,
                            ),
                    ) {
                        if (uiState.history.isEmpty()) {
                            // Interactive UI mode isn't offered on on-device LiteRT: the kai-ui
                            // component schema is too large for small Gemma models to coherently
                            // attend to, and even the minimal variant we tried was unreliable.
                            val primaryIsOnDevice = uiState.availableServices
                                .firstOrNull()
                                ?.let { Service.fromId(it.serviceId).isOnDevice } == true
                            EmptyState(
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                isUsingSharedKey = uiState.showPrivacyInfo,
                                onStartInteractiveMode = uiState.actions.enterInteractiveMode
                                    .takeUnless { primaryIsOnDevice },
                                onOpenKaiBuild = onOpenKaiBuild,
                            )
                        } else {
                            val lastAssistantId = remember(uiState.history) { uiState.history.lastRenderedAssistant()?.id }
                            // Pair every user submission with its originating assistant so the kai-ui
                            // renders once (on the assistant side) with a frozen snapshot — never as a
                            // separate user-side card. pressedEvent + values persist across the loading
                            // transition; isPending is only set for the latest in-flight submission.
                            val pairings = remember(uiState.history, uiState.isLoading) {
                                val history = uiState.history
                                val lastUserIdx = history.indexOfLast { it.role == History.Role.USER }
                                val frozen = mutableMapOf<String, FrozenSubmission>()
                                val userIdByAssistant = mutableMapOf<String, String>()
                                for ((i, h) in history.withIndex()) {
                                    if (h.role != History.Role.USER) continue
                                    val sub = h.uiSubmission ?: continue
                                    val originId = (i - 1 downTo 0).firstNotNullOfOrNull { j ->
                                        history[j].takeIf {
                                            it.role == History.Role.ASSISTANT &&
                                                it.content.isNotEmpty() && !it.isThinking &&
                                                it.content == sub.sourceContent
                                        }?.id
                                    } ?: (i - 1 downTo 0).firstNotNullOfOrNull { j ->
                                        history[j].takeIf {
                                            it.role == History.Role.ASSISTANT &&
                                                it.content.isNotEmpty() && !it.isThinking
                                        }?.id
                                    } ?: continue
                                    frozen[originId] = FrozenSubmission(
                                        values = sub.values,
                                        pressedEvent = sub.pressedEvent,
                                        isPending = uiState.isLoading && i == lastUserIdx,
                                    )
                                    userIdByAssistant[originId] = h.id
                                }
                                frozen.toMap() to userIdByAssistant.toMap()
                            }
                            val frozenByAssistantId = pairings.first
                            val userIdByAssistantId = pairings.second
                            val executingToolsState = rememberExecutingTools(uiState.history)

                            val fallbackStatusText = uiState.fallbackStatus?.let { status ->
                                val failed = stringResource(Res.string.fallback_service_failed, status.serviceName, uiErrorText(status.errorReason))
                                val next = status.nextServiceName?.let { stringResource(Res.string.fallback_trying_next, it) }
                                if (next != null) "$failed\n$next" else failed
                            }

                            // Group every reasoning segment in a response (intermediate tool-call /
                            // thinking-only turns plus the final answer's own reasoning) under the
                            // answer-bearing assistant message, so each response shows a single
                            // collapsible "Thinking" section instead of N standalone ones.
                            val (reasoningSegmentsByAssistantId, suppressedThinkingIds) = remember(uiState.history) {
                                val byAnswerId = mutableMapOf<String, ImmutableList<String>>()
                                val suppressed = mutableSetOf<String>()
                                val pending = mutableListOf<String>()
                                val pendingThinkingIds = mutableListOf<String>()
                                for (entry in uiState.history) {
                                    when {
                                        entry.role == History.Role.USER -> {
                                            pending.clear()
                                            pendingThinkingIds.clear()
                                        }

                                        entry.role == History.Role.ASSISTANT &&
                                            entry.isThinking &&
                                            entry.content.isNotEmpty() -> {
                                            pending.add(entry.content)
                                            pendingThinkingIds.add(entry.id)
                                        }

                                        entry.role == History.Role.ASSISTANT &&
                                            !entry.isThinking &&
                                            entry.content.isNotEmpty() -> {
                                            val combined = buildList {
                                                addAll(pending)
                                                entry.reasoningContent?.takeIf { it.isNotBlank() }?.let { add(it) }
                                            }
                                            if (combined.isNotEmpty()) byAnswerId[entry.id] = combined.toImmutableList()
                                            suppressed.addAll(pendingThinkingIds)
                                            pending.clear()
                                            pendingThinkingIds.clear()
                                        }

                                        entry.role == History.Role.ASSISTANT &&
                                            entry.toolCalls != null -> {
                                            // Assistant turn with tool calls but no answer text yet —
                                            // capture its reasoning, attach to the eventual answer.
                                            entry.reasoningContent
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let { pending.add(it) }
                                        }
                                    }
                                }
                                // In-flight: the user is still waiting for the answer but earlier
                                // thinking turns are already in history. Collapse them into the most
                                // recent thinking entry so the user sees ONE growing Thinking section
                                // instead of a separate bubble per tool-loop iteration.
                                if (pendingThinkingIds.isNotEmpty()) {
                                    val lastId = pendingThinkingIds.last()
                                    byAnswerId[lastId] = pending.toImmutableList()
                                    for (i in 0 until pendingThinkingIds.size - 1) {
                                        suppressed.add(pendingThinkingIds[i])
                                    }
                                }
                                byAnswerId to suppressed
                            }

                            val toolGroups = remember(uiState.history) {
                                var turn = 0
                                uiState.history.groupBy { if (it.role == History.Role.USER) turn++; turn }.values
                                    .map { group -> group.filter { it.role == History.Role.TOOL } }
                                    .filter { it.isNotEmpty() }.associateBy { it.first().id }
                            }
                            val showScrollToBottom by remember {
                                derivedStateOf {
                                    val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                                    lastVisibleItem != null && lastVisibleItem.index < listState.layoutInfo.totalItemsCount - 1
                                }
                            }

                            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = listState,
                                    horizontalAlignment = CenterHorizontally,
                                ) {
                                    items(uiState.history, key = { it.id }, contentType = { it.role }) { history ->
                                        when (history.role) {
                                            History.Role.USER -> {
                                                // Submissions are shown by the paired assistant's frozen kai-ui card
                                                // above; the "Responded with: …" text bubble would be redundant.
                                                if (history.uiSubmission == null) {
                                                    UserMessage(
                                                        message = history.content,
                                                        attachments = history.attachments,
                                                        onEdit = if (history.content.isNotBlank() && !uiState.isLoading &&
                                                            questionInputText.text.isBlank() && uiState.files.isEmpty()
                                                        ) {
                                                            { questionInputText = TextFieldValue(history.content, TextRange(history.content.length)) }
                                                        } else null,
                                                    )
                                                }
                                            }

                                            History.Role.ASSISTANT -> {
                                                if (history.content.isNotEmpty() && !history.isThinking) {
                                                    val isLastAssistant = history.id == lastAssistantId
                                                    val frozen = frozenByAssistantId[history.id]
                                                    val pairedUserId = userIdByAssistantId[history.id]
                                                    val source = uiState.currentConversationId
                                                    BotMessage(
                                                        onBranch = if (source != null && source != uiState.heartbeatConversationId &&
                                                            !uiState.isInteractiveMode && !uiState.isLoading &&
                                                            questionInputText.text.isBlank() && uiState.files.isEmpty() &&
                                                            uiState.history.takeLast(40).any { it.id == history.id }
                                                        ) {
                                                            { uiState.actions.branchAfterReply(source, history.id) }
                                                        } else null,
                                                        message = history.content,
                                                        textToSpeech = textToSpeech,
                                                        isSpeaking = uiState.isSpeaking && uiState.isSpeakingContentId == history.id,
                                                        setIsSpeaking = {
                                                            uiState.actions.setIsSpeaking(it, history.id)
                                                        },
                                                        onRegenerate = if (isLastAssistant) uiState.actions.regenerate else null,
                                                        isInteractive = isLastAssistant && !uiState.isLoading && frozen == null,
                                                        onUiCallback = { event, data ->
                                                            uiState.actions.submitUiCallback(event, data)
                                                        },
                                                        frozen = frozen,
                                                        onResubmit = if (pairedUserId != null && !uiState.isLoading) {
                                                            { event, data -> uiState.actions.resubmit(pairedUserId, event, data) }
                                                        } else {
                                                            null
                                                        },
                                                        reasoningSegments = reasoningSegmentsByAssistantId[history.id] ?: persistentListOf(),
                                                    )
                                                    if (history.fallbackServiceName != null) {
                                                        androidx.compose.material3.Text(
                                                            text = stringResource(Res.string.fallback_answered_by, history.fallbackServiceName),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                                                        )
                                                    }
                                                } else if (history.isThinking &&
                                                    history.content.isNotEmpty() &&
                                                    history.id !in suppressedThinkingIds
                                                ) {
                                                    // Thinking-only turn still in flight — render as a standalone
                                                    // reasoning bubble. The precomputation above has already gathered
                                                    // every earlier thinking segment in this cycle under this id.
                                                    BotMessage(
                                                        message = "",
                                                        textToSpeech = null,
                                                        isSpeaking = false,
                                                        setIsSpeaking = {},
                                                        reasoningSegments = reasoningSegmentsByAssistantId[history.id]
                                                            ?: persistentListOf(history.content),
                                                    )
                                                }
                                            }

                                            History.Role.TOOL_EXECUTING -> {
                                                ToolActivityMessage(history.toolName.orEmpty(), history.content, running = true)
                                            }

                                            History.Role.TOOL -> {
                                                toolGroups[history.id]?.let { tools ->
                                                    var showTools by remember { mutableStateOf(false) }
                                                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                                                        androidx.compose.material3.TextButton(onClick = { showTools = !showTools }) {
                                                            Text("${tools.size} 次工具调用 · ${if (showTools) "收起" else "查看记录"}", style = MaterialTheme.typography.labelMedium)
                                                        }
                                                        if (showTools) tools.forEach { tool ->
                                                            ToolActivityMessage(tool.toolName.orEmpty(), tool.content, running = false, millis = tool.toolMillis)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    // Skip the generic "thinking" row during a pending kai-ui submission — the
                                    // pressed button's pulse already signals work in flight. Keep it for tool
                                    // activity so tool feedback isn't lost.
                                    val showWaitingRow = uiState.isLoading &&
                                        (frozenByAssistantId.values.none { it.isPending } || executingToolsState.tools.isNotEmpty())
                                    if (showWaitingRow) {
                                        item(key = "loading") {
                                            WaitingResponseRow(
                                                executingTools = executingToolsState.tools,
                                                isStatusOnly = executingToolsState.isStatusOnly,
                                                statusText = fallbackStatusText,
                                            )
                                        }
                                    }
                                    uiState.error?.let { error ->
                                        item(key = "error") {
                                            if (uiState.showFreeProviderSuggestions) {
                                                FreeProviderSuggestionsPanel(
                                                    error = error,
                                                    retry = uiState.actions.retry,
                                                )
                                            } else {
                                                ErrorMessage(error = error, retry = uiState.actions.retry)
                                            }
                                        }
                                    }
                                }

                                VerticalScrollbarForList(
                                    listState = listState,
                                    modifier = Modifier.align(CenterEnd).fillMaxHeight(),
                                )

                                androidx.compose.animation.AnimatedVisibility(
                                    visible = showScrollToBottom,
                                    modifier = Modifier.align(BottomCenter).padding(bottom = 8.dp),
                                    enter = fadeIn() + scaleIn(),
                                    exit = fadeOut() + scaleOut(),
                                ) {
                                    SmallFloatingActionButton(
                                        modifier = Modifier
                                            .handCursor(),
                                        onClick = {
                                            componentScope.launch {
                                                val totalItems = listState.layoutInfo.totalItemsCount
                                                if (totalItems > 0) {
                                                    listState.animateScrollToItem(totalItems - 1)
                                                }
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(Res.string.scroll_to_bottom_content_description))
                                    }
                                }
                            }
                        }
                    }
                }

                val needsSandbox = isSandboxAvailable && uiState.files.any {
                    it.extension.lowercase() in sandboxAttachmentExtensions &&
                        !(PreviewHooks.extract != null && it.extension.lowercase() in PreviewHooks.formats)
                }
                val setupNeeded = if (needsSandbox && !LocalInspectionMode.current) {
                    val status by koinViewModel<SandboxViewModel>().state.collectAsStateWithLifecycle()
                    !status.sandboxReady
                } else {
                    needsSandbox && previewSandboxState?.sandboxReady != true
                }
                var dismissedRetries by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
                val pendingMessage = uiState.history.lastOrNull()
                val retryKey = "${uiState.currentConversationId}:${pendingMessage?.id}"
                if (!uiState.isLoading && pendingMessage?.role == History.Role.USER && uiState.error == null && retryKey !in dismissedRetries) {
                    var confirm by remember(retryKey) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.TextButton(
                            onClick = { confirm = true },
                            modifier = Modifier.weight(1f, fill = false),
                        ) {
                            Text("未收到完整回复 · 重新请求")
                        }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { dismissedRetries = ArrayList(dismissedRetries).apply { add(retryKey) } },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                        ) {
                            Text("× 关闭")
                        }
                    }
                    if (confirm) androidx.compose.material3.AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("重新发送上次请求？") },
                        text = { Text("将使用当前模型和已保存的消息重新请求，可能重复计费或执行工具。请先核对已完成的操作。") },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirm = false; uiState.actions.retry() }) { Text("重新请求") } },
                        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("取消") } },
                    )
                }
                QuestionInput(
                    contextRing = {
                        if (PreviewHooks.showBudget.value) {
                            ConversationBudget(uiState.history, uiState.availableServices.firstOrNull()?.modelId.orEmpty())
                        }
                    },
                    onAttachmentSetup = if (setupNeeded) ({ pane = TerminalPane.Full }) else null,
                    files = uiState.files,
                    addFile = uiState.actions.addFile,
                    removeFile = uiState.actions.removeFile,
                    ask = uiState.actions.ask,
                    supportedFileExtensions = uiState.supportedFileExtensions,
                    textState = questionInputText,
                    onTextStateChange = { questionInputText = it },
                    isLoading = uiState.isLoading,
                    cancel = uiState.actions.cancel,
                    availableServices = uiState.availableServices,
                    onSelectService = uiState.actions.selectService,
                    installedSkills = uiState.installedSkills,
                )
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(BottomCenter).padding(bottom = 80.dp),
        ) { data ->
            Snackbar(snackbarData = data)
        }
    }

    if (showHistorySheet) {
        ChatHistorySheet(
            conversations = filteredConversations,
            currentConversationId = uiState.currentConversationId,
            pendingConversationDeletion = uiState.pendingConversationDeletion,
            actions = uiState.actions,
            onDismiss = { showHistorySheet = false },
            onConversationSelected = { revealChat() },
        )
    }
}

private data class ExecutingToolsState(
    val tools: ImmutableList<Pair<String, String>>,
    val isStatusOnly: Boolean,
)

@Composable
private fun rememberExecutingTools(history: ImmutableList<History>): ExecutingToolsState {
    // Wrap the history parameter in State so derivedStateOf can observe it, then
    // only recompute (and only emit) when the executing-tools subset actually changes.
    // Streaming tokens mutate `history` on every frame but rarely change this derived slice.
    val historyState = rememberUpdatedState(history)
    val state by remember {
        derivedStateOf {
            val executing = historyState.value.filter { it.role == History.Role.TOOL_EXECUTING }
            ExecutingToolsState(
                tools = executing.map { it.id to (it.toolName ?: "tool") }.toImmutableList(),
                isStatusOnly = executing.any { it.isStatusMessage },
            )
        }
    }
    return state
}

private val sandboxAttachmentExtensions = setOf(
    "zip", "7z", "rar", "tar", "gz", "xz", "bz2", "tgz", "doc", "docx", "xls", "xlsx",
    "ppt", "pptx", "odt", "ods", "odp", "epub", "apk", "mp3", "mp4", "wav",
)

@Composable
private fun TaskStrip(history: List<History>) {
    val recent = history.takeLastWhile { it.role != History.Role.USER }
    val running = recent.filter { it.role == History.Role.TOOL_EXECUTING }
    var seconds by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        val mark = kotlin.time.TimeSource.Monotonic.markNow()
        while (true) {
            kotlinx.coroutines.delay(1000L)
            seconds = mark.elapsedNow().inWholeSeconds
        }
    }
    val label = running.joinToString(limit = 3) { it.toolName ?: it.content }.ifBlank { "处理中" }
    val rounds = recent.count { it.role == History.Role.ASSISTANT && !it.toolCalls.isNullOrEmpty() }
    Text("工具 $rounds 轮 · $label · 已返回 ${recent.count { it.role == History.Role.TOOL }} 项 · ${seconds}s",
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium, maxLines = 2)
    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun ConversationBudget(history: List<History>, modelId: String) {
    val window = remember(modelId) {
        if (modelId.isBlank()) null else ModelCatalog.lookup(modelId)?.contextWindow?.takeIf { it > 0L }
    }
    val counts = remember(history) {
        history.filterNot { it.role == History.Role.TOOL_EXECUTING }.groupBy { it.role }
            .mapValues { (_, rows) -> rows.sumOf { estimatedTextTokens(it.content) } }
    }
    val total = counts.values.sum()
    val ratio = if (window == null) "窗口未知" else "主模型约 ${total * 100 / window}%（$window）"
    var details by remember { mutableStateOf(false) }
    val fraction = window?.let { (total.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
    val track = MaterialTheme.colorScheme.outlineVariant
    val fill = if ((fraction ?: 0f) >= .9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    androidx.compose.material3.IconButton(onClick = { details = true }, modifier = Modifier.size(36.dp).semantics {
        contentDescription = "上下文估算：$ratio，约 $total Token"
    }) {
        androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx())
            drawCircle(track, style = stroke)
            if (fraction != null) drawArc(fill, -90f, 360f * fraction, false, style = stroke)
            else drawCircle(fill, radius = 1.5.dp.toPx())
        }
    }
    if (details) androidx.compose.material3.AlertDialog(
        onDismissRequest = { details = false }, title = { Text("上下文估算") },
        text = { Text("正文约 $total Token · $ratio\n提问 ${counts[History.Role.USER] ?: 0} · 回复 ${counts[History.Role.ASSISTANT] ?: 0} · 工具 ${counts[History.Role.TOOL] ?: 0}\n不含系统提示和附件，不代表实际计费。") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { details = false }) { Text("关闭") } },
    )
}
