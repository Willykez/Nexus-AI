package com.nexusforge.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.app.data.ProjectSource
import com.nexusforge.app.data.SettingsStore
import com.nexusforge.app.data.ToolChip
import com.nexusforge.app.data.UiChatMessage
import com.nexusforge.app.ui.components.AgentTurnBubble
import com.nexusforge.app.ui.components.ChatInputBar
import com.nexusforge.app.ui.components.CodeViewerDialog
import com.nexusforge.app.ui.components.CodeViewerPayload
import com.nexusforge.app.ui.components.MentionPopup
import com.nexusforge.app.ui.components.UserChatBubble
import com.nexusforge.app.ui.theme.AccentAmber
import com.nexusforge.app.ui.theme.AccentForge
import com.nexusforge.app.ui.theme.ErrorRed
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import com.nexusforge.app.viewmodel.AppUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class HeroSuggestion(val icon: ImageVector, val title: String, val subtitle: String, val prompt: String)

private val HERO_SUGGESTIONS = listOf(
    HeroSuggestion(Icons.Default.Search, "Explain the codebase", "Map structure & patterns", "Explain the architecture of this project and suggest improvements"),
    HeroSuggestion(Icons.Default.AutoAwesome, "Write a function", "Clean, tested code", "Write a well-typed, production-ready function that parses nested JSON safely"),
    HeroSuggestion(Icons.Default.BugReport, "Fix a bug", "Root-cause analysis", "Find and fix the bug in this code, and explain the root cause"),
    HeroSuggestion(Icons.Default.Edit, "Scaffold a feature", "Multi-file agent build", "Create the files needed for a clean modular feature in this project")
)

private data class QuickChip(val label: String, val prompt: String)

private val QUICK_CHIPS = listOf(
    QuickChip("Debug", "Debug the following code. Find the root cause and give a minimal fix: "),
    QuickChip("Agent build", "Act as an autonomous coding agent. Break this task into steps and execute: "),
    QuickChip("Write code", "Write clean, production-ready code for: "),
    QuickChip("Explain", "Explain how this works, step by step: ")
)

private sealed class ChatTurn {
    abstract val key: String

    data class User(val message: UiChatMessage) : ChatTurn() {
        override val key: String = "user_${message.id}"
    }

    data class Agent(val steps: List<UiChatMessage>) : ChatTurn() {
        override val key: String = "agent_${steps.first().id}"
    }
}

private fun groupMessagesIntoTurns(messages: List<UiChatMessage>): List<ChatTurn> {
    if (messages.isEmpty()) return emptyList()
    val turns = mutableListOf<ChatTurn>()
    val pendingAgentSteps = mutableListOf<UiChatMessage>()

    fun flushAgent() {
        if (pendingAgentSteps.isNotEmpty()) {
            turns.add(ChatTurn.Agent(pendingAgentSteps.toList()))
            pendingAgentSteps.clear()
        }
    }

    for (msg in messages) {
        if (msg.role == "user") {
            flushAgent()
            turns.add(ChatTurn.User(msg))
        } else {
            pendingAgentSteps.add(msg)
        }
    }
    flushAgent()
    return turns
}

/** Where an active "@" mention starts and what's been typed after it, or null if none is active. */
private data class MentionState(val atIndex: Int, val query: String)

private fun findActiveMention(value: TextFieldValue): MentionState? {
    val cursor = value.selection.end
    if (cursor <= 0) return null
    val upto = value.text.substring(0, cursor)
    val at = upto.lastIndexOf('@')
    if (at < 0) return null
    if (at > 0 && !upto[at - 1].isWhitespace()) return null
    val query = upto.substring(at + 1)
    if (query.contains(' ') || query.contains('\n')) return null
    return MentionState(at, query)
}

@Composable
fun ChatScreen(
    state: AppUiState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRetryTurn: (String?) -> Unit = {},
    onContinueTurn: (String?) -> Unit = {},
    onSelectModel: (String) -> Unit = {},
    onToggleDeepThink: (Boolean) -> Unit = {},
    onReadWorkspaceFile: suspend (String) -> String = { "" },
    onOpenWorkspace: () -> Unit = {},
    onOpenProjectPicker: () -> Unit,
    onOpenProviderPicker: () -> Unit,
    onOpenFileTree: () -> Unit
) {
    var draft by remember { mutableStateOf(TextFieldValue("")) }
    var codeViewerPayload by remember { mutableStateOf<CodeViewerPayload?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val turns = remember(state.messages) { groupMessagesIntoTurns(state.messages) }

    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        }
    }

    val lastMsg = state.messages.lastOrNull()
    val lastLiveCodeLen = lastMsg?.toolChips?.lastOrNull()?.codePreview?.length ?: 0

    LaunchedEffect(turns.size, lastMsg?.text?.length, lastLiveCodeLen) {
        if (turns.isNotEmpty() && isNearBottom) {
            listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        }
    }

    val mention = remember(draft.text, draft.selection) { findActiveMention(draft) }
    val mentionResults = remember(mention, state.projectFilePaths) {
        if (mention == null) emptyList()
        else state.projectFilePaths.filter { it.contains(mention.query, ignoreCase = true) }.take(8)
    }

    fun pickMention(path: String) {
        val m = mention ?: return
        val newText = draft.text.substring(0, m.atIndex) + "@" + path + " " + draft.text.substring(draft.selection.end)
        val newCursor = m.atIndex + path.length + 2
        draft = TextFieldValue(newText, TextRange(newCursor))
    }

    fun openExpandedMarkdownCode(language: String?, code: String) {
        codeViewerPayload = CodeViewerPayload(
            title = language?.takeIf { it.isNotBlank() }?.let { "${it.uppercase()} Snippet" } ?: "Code Snippet",
            language = language,
            code = code
        )
    }

    fun openExpandedToolChip(chip: ToolChip) {
        val path = chip.path
        val lang = path?.substringAfterLast('.', "")?.ifBlank { null }
        val title = path ?: chip.toolName
        val existingCode = chip.codePreview
        if (!existingCode.isNullOrBlank()) {
            codeViewerPayload = CodeViewerPayload(title = title, language = lang, code = existingCode)
        } else if (!path.isNullOrBlank()) {
            codeViewerPayload = CodeViewerPayload(title = title, language = lang, isLoading = true)
            scope.launch {
                val loaded = onReadWorkspaceFile(path)
                codeViewerPayload = CodeViewerPayload(title = title, language = lang, code = loaded)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.isAgentRunning,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(140))
        ) {
            AgentExecutionHud(
                step = state.agentStep,
                maxSteps = state.agentMaxSteps,
                filesTouched = state.agentFilesTouched,
                startedAtMs = state.agentStartedAtMs,
                statusLabel = state.statusLabel,
                onStop = onStop
            )
        }

        if (state.messages.isEmpty()) {
            EmptyChatHint(
                projectName = state.activeProject?.name,
                providerName = state.activeProviderProfile?.let { "${it.name} · ${it.model}" },
                modifier = Modifier.weight(1f),
                onSuggestionSelected = { draft = TextFieldValue(it, TextRange(it.length)) }
            )
        } else {
            Box(Modifier.weight(1f).fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(turns, key = { it.key }) { turn ->
                        when (turn) {
                            is ChatTurn.User -> UserChatBubble(
                                message = turn.message,
                                onExpandCode = ::openExpandedMarkdownCode,
                                onReusePrompt = { promptText ->
                                    draft = TextFieldValue(promptText, TextRange(promptText.length))
                                }
                            )
                            is ChatTurn.Agent -> AgentTurnBubble(
                                steps = turn.steps,
                                activeModelFallback = state.activeProviderProfile?.model,
                                isAgentRunning = state.isAgentRunning,
                                onRetryTurn = { anchorId -> onRetryTurn(anchorId) },
                                onContinueTurn = { anchorId -> onContinueTurn(anchorId) },
                                onExpandCode = ::openExpandedMarkdownCode,
                                onExpandToolChip = ::openExpandedToolChip,
                                onOpenWorkspace = onOpenWorkspace
                            )
                        }
                    }

                    // If the session ends on a user prompt (e.g. stopped/failed before any assistant
                    // message was rendered), provide an immediate Retry card at the end of the session.
                    if (!state.isAgentRunning && state.messages.lastOrNull()?.role == "user") {
                        item(key = "orphan_retry_footer") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "No response yet for your last message.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .clickable { onRetryTurn(null) }
                                            .testTag("session_retry_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Refresh,
                                                contentDescription = "Retry",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                "Retry",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.isAgentRunning) {
                        item(key = "agent_status_row") {
                            StatusRow(label = state.statusLabel)
                        }
                    }
                }

                // Floating Jump-to-latest pill when scrolled up
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom && turns.size > 1,
                    enter = scaleIn(
                        initialScale = 0.8f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                    ) + fadeIn(tween(160)),
                    exit = scaleOut(targetScale = 0.8f, animationSpec = tween(120)) + fadeOut(tween(120)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .clickable {
                                scope.launch {
                                    listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                                }
                            }
                            .testTag("scroll_to_bottom_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = "Scroll to latest",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp).size(18.dp)
                        )
                    }
                }
            }
        }

        val profile = state.activeProviderProfile
        val providerLabel = profile?.let { SettingsStore.providerLabel(it.baseUrl) } ?: "No provider"
        val isReady = profile != null && (profile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(profile.baseUrl))
        val deepThinkEnabled = state.settings?.deepThinkEnabled ?: true
        var modelMenuOpen by remember { mutableStateOf(false) }

        AnimatedVisibility(
            visible = mention != null,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(160)),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(120))
        ) {
            mention?.let { activeMention ->
                MentionPopup(query = activeMention.query, results = mentionResults, onPick = ::pickMention)
            }
        }

        AnimatedVisibility(
            visible = mention == null && state.messages.isEmpty() && !state.isAgentRunning,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(160)),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(120))
        ) {
            QuickChipsRow(onPick = { draft = TextFieldValue(it, TextRange(it.length)) })
        }

        ChatInputBar(
            value = draft,
            onValueChange = { draft = it },
            onSend = { onSend(draft.text); draft = TextFieldValue("") },
            onStop = onStop,
            isRunning = state.isAgentRunning,
            providerBadge = {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Provider status chip -> switches provider or opens multi-provider sheet
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .clickable(onClick = onOpenProviderPicker)
                            .testTag("chat_provider_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Surface(
                                color = if (isReady) SuccessGreen else ErrorRed,
                                shape = CircleShape,
                                modifier = Modifier.size(7.dp)
                            ) {}
                            Text(
                                text = profile?.name ?: providerLabel,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // In-chat Model Switcher dropdown -> change model directly without visiting Settings
                    if (profile != null) {
                        val switcherChevron by animateFloatAsState(
                            targetValue = if (modelMenuOpen) 180f else 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                            label = "model_switcher_chevron"
                        )
                        Box {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .clickable { modelMenuOpen = true }
                                    .testTag("chat_model_switcher")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = profile.model,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFamily,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = "Switch model",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = switcherChevron }
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = modelMenuOpen,
                                onDismissRequest = { modelMenuOpen = false }
                            ) {
                                profile.effectiveModels.forEach { modelId ->
                                    val selected = modelId == profile.model
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = modelId,
                                                fontFamily = MonoFamily,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        },
                                        leadingIcon = {
                                            if (selected) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        onClick = {
                                            modelMenuOpen = false
                                            onSelectModel(modelId)
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Add models / Switch provider…") },
                                    leadingIcon = { Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        modelMenuOpen = false
                                        onOpenProviderPicker()
                                    }
                                )
                            }
                        }
                    }

                    // Deep Think mode toggle chip
                    Surface(
                        color = if (deepThinkEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(20.dp),
                        border = if (deepThinkEnabled) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) else null,
                        modifier = Modifier
                            .clickable { onToggleDeepThink(!deepThinkEnabled) }
                            .testTag("chat_think_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = "Toggle Think mode",
                                tint = if (deepThinkEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Think",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (deepThinkEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (deepThinkEnabled) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }

                    ProjectChip(
                        name = state.activeProject?.name ?: "Pick a project",
                        isAttached = state.activeProject?.source is ProjectSource.AttachedFolder,
                        onClick = onOpenProjectPicker
                    )
                    IconButton(onClick = onOpenFileTree, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.AccountTree, contentDescription = "Project files", modifier = Modifier.size(18.dp))
                    }
                }
            }
        )
    }

    codeViewerPayload?.let { payload ->
        CodeViewerDialog(
            payload = payload,
            onDismiss = { codeViewerPayload = null }
        )
    }
}

@Composable
private fun QuickChipsRow(onPick: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (chip in QUICK_CHIPS) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.clickable { onPick(chip.prompt) }
            ) {
                Text(
                    chip.label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ProjectChip(name: String, isAttached: Boolean, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                if (isAttached) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                modifier = Modifier.size(13.dp)
            )
            Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, contentDescription = "Switch project", modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun AgentExecutionHud(
    step: Int,
    maxSteps: Int,
    filesTouched: Int,
    startedAtMs: Long,
    statusLabel: String,
    onStop: () -> Unit
) {
    var elapsedSec by remember(startedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(startedAtMs) {
        if (startedAtMs > 0L) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
                delay(500L)
            }
        }
    }
    val pulseTransition = rememberInfiniteTransition(label = "hud_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "hud_dot"
    )
    val elapsedLabel = remember(elapsedSec) {
        if (elapsedSec >= 60L) "${elapsedSec / 60L}m ${elapsedSec % 60L}s" else "${elapsedSec}s"
    }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("agent_execution_hud")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = dotAlpha),
                shape = CircleShape,
                modifier = Modifier.size(8.dp)
            ) {}

            if (step > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Step $step/$maxSteps",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            if (filesTouched > 0) {
                Surface(
                    color = SuccessGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "$filesTouched edited",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SuccessGreen,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = elapsedLabel,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = ErrorRed.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                modifier = Modifier
                    .clickable(onClick = onStop)
                    .testTag("hud_stop_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop agent",
                        tint = ErrorRed,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Stop",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ErrorRed
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val CAPABILITY_BADGES = listOf("Search", "Patch", "Multi-file", "Deep Think")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatHint(
    projectName: String?,
    providerName: String?,
    modifier: Modifier = Modifier,
    onSuggestionSelected: (String) -> Unit
) {
    val glowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)

    Column(
        modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glowColor, Color.Transparent),
                            radius = size.minDimension * 0.68f
                        )
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(listOf(AccentForge, AccentAmber))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Text("Nexus Coding Agent", style = MaterialTheme.typography.titleLarge)

        Text(
            "Ask in plain language, type @ to reference a file, and watch live searches, patches, and edits stream in.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            for (badge in CAPABILITY_BADGES) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (!projectName.isNullOrBlank() || !providerName.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                Text(
                    text = listOfNotNull(projectName, providerName).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(HERO_SUGGESTIONS) { suggestion ->
                HeroCard(suggestion) { onSuggestionSelected(suggestion.prompt) }
            }
        }
    }
}

@Composable
private fun HeroCard(suggestion: HeroSuggestion, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                            Color.Transparent
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Icon(
                    suggestion.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(6.dp).size(18.dp)
                )
            }
            Text(suggestion.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                suggestion.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
