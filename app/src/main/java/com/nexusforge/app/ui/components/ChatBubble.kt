package com.nexusforge.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.app.data.ToolChip
import com.nexusforge.app.data.ToolRegistry
import com.nexusforge.app.data.ToolStatus
import com.nexusforge.app.data.UiChatMessage
import com.nexusforge.app.ui.markdown.MarkdownText
import com.nexusforge.app.ui.theme.AccentAmber
import com.nexusforge.app.ui.theme.AccentForge
import com.nexusforge.app.ui.theme.ErrorRed
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MENTION_REGEX = Regex("@([\\w\\-./]+)")

@Composable
fun UserChatBubble(
    message: UiChatMessage,
    onExpandCode: (language: String?, code: String) -> Unit,
    modifier: Modifier = Modifier,
    onReusePrompt: ((String) -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    val mentions = remember(message.text) {
        MENTION_REGEX.findAll(message.text).map { it.groupValues[1] }.distinct().toList()
    }
    val hasRichMarkdown = remember(message.text) {
        message.text.contains("```") || message.text.contains("`")
    }
    val timeLabel = remember(message.timestamp) { formatTime(message.timestamp) }

    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 4.dp,
        bottomStart = 18.dp,
        bottomEnd = 18.dp
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = bubbleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Box(
                modifier = Modifier.background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.09f),
                            MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Sender header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = CircleShape
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(4.dp).size(12.dp)
                                )
                            }
                            Text(
                                text = "You",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = timeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (onReusePrompt != null) {
                                IconButton(
                                    onClick = { onReusePrompt(message.text) },
                                    modifier = Modifier.size(26.dp).testTag("user_reuse_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Reuse prompt in input",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(message.text))
                                    copied = true
                                },
                                modifier = Modifier.size(26.dp).testTag("user_copy_button")
                            ) {
                                Icon(
                                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = if (copied) "Copied prompt" else "Copy prompt",
                                    tint = if (copied) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }

                    // Body — supports code blocks inside sender bubbles too
                    if (hasRichMarkdown) {
                        MarkdownText(
                            raw = message.text,
                            isStreaming = false,
                            onExpandCode = onExpandCode
                        )
                    } else {
                        SelectionContainer {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // @mention attachment chips
                    if (mentions.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (path in mentions) {
                                Surface(
                                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AlternateEmail,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = path,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AgentTurnBubble(
    steps: List<UiChatMessage>,
    activeModelFallback: String?,
    isAgentRunning: Boolean,
    onRetryTurn: (anchorMessageId: String) -> Unit,
    onContinueTurn: (anchorMessageId: String) -> Unit = onRetryTurn,
    onExpandCode: (language: String?, code: String) -> Unit,
    onExpandToolChip: (ToolChip) -> Unit,
    onOpenWorkspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    val isStreamingTurn = steps.any { it.isStreaming }
    val hasError = steps.any { it.isError }
    val isInterrupted = steps.any { it.isInterrupted }
    val modelLabel = steps.firstNotNullOfOrNull { it.modelLabel } ?: activeModelFallback
    val writtenFilesCount = remember(steps) {
        steps.flatMap { it.toolChips }
            .count {
                (it.toolName == ToolRegistry.WRITE_FILE ||
                    it.toolName == ToolRegistry.PATCH_FILE ||
                    it.toolName == ToolRegistry.MOVE_FILE) && it.status == ToolStatus.DONE
            }
    }
    val hasRunningTool = steps.any { msg -> msg.toolChips.any { it.status == ToolStatus.RUNNING } }
    val fullCopyableText = remember(steps) {
        steps.mapNotNull { splitThinkAndAnswer(it.text, it.reasoningText).answer.trim().ifBlank { null } }
            .joinToString("\n\n")
    }
    val anchorId = steps.lastOrNull()?.id ?: ""
    val timeLabel = remember(steps.lastOrNull()?.timestamp) {
        formatTime(steps.lastOrNull()?.timestamp ?: System.currentTimeMillis())
    }

    val targetBorderColor = when {
        isStreamingTurn -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        hasError -> ErrorRed.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outline
    }
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = tween(220),
        label = "turn_border"
    )

    val receiverShape = RoundedCornerShape(
        topStart = 4.dp,
        topEnd = 18.dp,
        bottomStart = 18.dp,
        bottomEnd = 18.dp
    )

    Surface(
        shape = receiverShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Coding-agent receiver header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Brush.linearGradient(listOf(AccentForge, AccentAmber))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Nexus Agent",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (!modelLabel.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Text(
                                text = modelLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Status badge on the right
                when {
                    isStreamingTurn -> {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                TypingDots(dotSize = 4.dp)
                                Text(
                                    text = if (hasRunningTool) "Coding" else "Live",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    hasError -> {
                        Surface(
                            color = ErrorRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text(
                                text = "Error",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ErrorRed,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Steps inside this agent turn — tight spacing, collapsible Thought Process & Read Files groups
            val turnBlocks = remember(steps) { buildTurnBlocks(steps) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                turnBlocks.forEachIndexed { idx, block ->
                    when (block) {
                        is TurnBlock.Thought -> ThoughtProcessCard(
                            thinkingText = block.text,
                            isActivelyThinking = block.isActivelyThinking,
                            thoughtKey = block.key
                        )
                        is TurnBlock.Answer -> MarkdownText(
                            raw = block.text,
                            isStreaming = block.isStreaming,
                            onExpandCode = onExpandCode
                        )
                        is TurnBlock.ThinkingLoader -> ThinkingIndicator()
                        is TurnBlock.ReadGroup -> {
                            val isActivelyReading = block.chips.any { it.status == ToolStatus.RUNNING } ||
                                (isStreamingTurn && turnBlocks.drop(idx + 1).all { it is TurnBlock.ThinkingLoader })
                            ReadFilesGroupCard(
                                chips = block.chips,
                                isActivelyReading = isActivelyReading,
                                groupKey = block.key,
                                onExpand = onExpandToolChip
                            )
                        }
                        is TurnBlock.SingleAction -> ActionCard(
                            chip = block.chip,
                            onExpand = onExpandToolChip
                        )
                    }
                }
            }

            // Error / Interrupted banner with Continue (for mid-stream or post-thought pauses) and Retry actions
            if ((hasError || isInterrupted) && !isStreamingTurn) {
                val bannerColor = if (hasError) ErrorRed else AccentAmber
                Surface(
                    color = bannerColor.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = bannerColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                isInterrupted && !hasError -> "Paused before finishing — tap Continue to proceed."
                                isInterrupted -> "Connection paused — partial output kept."
                                else -> "Something went wrong on this turn."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = bannerColor,
                            modifier = Modifier.weight(1f)
                        )
                        if (isInterrupted) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable(enabled = !isAgentRunning) { onContinueTurn(anchorId) }
                                    .testTag("error_continue_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Continue",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Continue",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                        Surface(
                            color = ErrorRed,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .clickable(enabled = !isAgentRunning) { onRetryTurn(anchorId) }
                                .testTag("error_retry_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Retry",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Retry",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Unified action bar shown at the bottom of EVERY completed assistant turn (not just the last)
            if (!isStreamingTurn) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 2.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (fullCopyableText.isNotBlank()) {
                            FooterActionChip(
                                icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                label = if (copied) "Copied" else "Copy",
                                tint = if (copied) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                onClick = {
                                    clipboard.setText(AnnotatedString(fullCopyableText))
                                    copied = true
                                },
                                modifier = Modifier.testTag("turn_copy_button")
                            )
                        }

                        FooterActionChip(
                            icon = Icons.Default.Refresh,
                            label = "Retry",
                            tint = if (!isAgentRunning) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            enabled = !isAgentRunning,
                            onClick = { onRetryTurn(anchorId) },
                            modifier = Modifier.testTag("turn_retry_button")
                        )
                    }

                    if (writtenFilesCount > 0) {
                        FooterActionChip(
                            icon = Icons.Default.FolderOpen,
                            label = "$writtenFilesCount ${if (writtenFilesCount == 1) "file" else "files"}",
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = onOpenWorkspace,
                            modifier = Modifier.testTag("turn_workspace_button")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FooterActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private data class ParsedThinkingResult(val thinking: String, val answer: String)

private val COMPLETED_THINK_REGEX = Regex("<think>([\\s\\S]*?)</think>", RegexOption.IGNORE_CASE)

private fun splitThinkAndAnswer(rawText: String, externalReasoning: String): ParsedThinkingResult {
    val thinkingParts = mutableListOf<String>()
    if (externalReasoning.isNotBlank()) thinkingParts.add(externalReasoning.trim())

    var remaining = COMPLETED_THINK_REGEX.replace(rawText) { match ->
        val inner = match.groupValues[1].trim()
        if (inner.isNotBlank()) thinkingParts.add(inner)
        ""
    }

    // Handle an in-progress unclosed <think> tag while streaming
    val openIdx = remaining.indexOf("<think>", ignoreCase = true)
    if (openIdx >= 0) {
        val partialThink = remaining.substring(openIdx + "<think>".length).trim()
        if (partialThink.isNotBlank()) thinkingParts.add(partialThink)
        remaining = remaining.substring(0, openIdx)
    }

    return ParsedThinkingResult(
        thinking = thinkingParts.joinToString("\n\n").trim(),
        answer = remaining.trimStart()
    )
}

private sealed interface TurnBlock {
    data class Thought(val key: String, val text: String, val isActivelyThinking: Boolean) : TurnBlock
    data class Answer(val key: String, val text: String, val isStreaming: Boolean) : TurnBlock
    data class ThinkingLoader(val key: String) : TurnBlock
    data class ReadGroup(val key: String, val chips: List<ToolChip>) : TurnBlock
    data class SingleAction(val key: String, val chip: ToolChip) : TurnBlock
}

private fun buildTurnBlocks(steps: List<UiChatMessage>): List<TurnBlock> {
    val blocks = mutableListOf<TurnBlock>()
    for (step in steps) {
        val parsed = splitThinkAndAnswer(step.text, step.reasoningText)

        if (parsed.thinking.isNotBlank()) {
            blocks.add(
                TurnBlock.Thought(
                    key = "thought_${step.id}",
                    text = parsed.thinking,
                    isActivelyThinking = step.isStreaming && parsed.answer.isBlank() && step.toolChips.isEmpty()
                )
            )
        }

        if (parsed.answer.isNotBlank()) {
            blocks.add(
                TurnBlock.Answer(
                    key = "ans_${step.id}",
                    text = parsed.answer,
                    isStreaming = step.isStreaming
                )
            )
        } else if (step.isStreaming && step.toolChips.isEmpty() && parsed.thinking.isBlank()) {
            blocks.add(TurnBlock.ThinkingLoader(key = "loader_${step.id}"))
        }

        step.toolChips.forEachIndexed { chipIdx, chip ->
            if (isReadInspectionTool(chip.toolName)) {
                val last = blocks.lastOrNull()
                if (last is TurnBlock.ReadGroup) {
                    blocks[blocks.lastIndex] = last.copy(chips = last.chips + chip)
                } else {
                    blocks.add(TurnBlock.ReadGroup(key = "read_${step.id}_$chipIdx", chips = listOf(chip)))
                }
            } else {
                blocks.add(TurnBlock.SingleAction(key = "act_${step.id}_$chipIdx", chip = chip))
            }
        }
    }
    return blocks
}

@Composable
private fun ThoughtProcessCard(
    thinkingText: String,
    isActivelyThinking: Boolean,
    thoughtKey: String
) {
    var expanded by remember(thoughtKey) { mutableStateOf(isActivelyThinking) }
    var manuallyHiddenWhileThinking by remember(thoughtKey) { mutableStateOf(false) }

    LaunchedEffect(isActivelyThinking) {
        if (isActivelyThinking) {
            if (!manuallyHiddenWhileThinking) expanded = true
        } else {
            expanded = false
            manuallyHiddenWhileThinking = false
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "thought_chevron"
    )

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (isActivelyThinking) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = !expanded
                        expanded = next
                        if (isActivelyThinking) {
                            manuallyHiddenWhileThinking = !next
                        }
                    }
                    .testTag("thought_process_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = null,
                    tint = if (isActivelyThinking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (isActivelyThinking) "Thinking… (${thinkingText.length} chars)"
                    else "Thought process · ${thinkingText.length} chars",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActivelyThinking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (isActivelyThinking) {
                    TypingDots(dotSize = 4.dp)
                }
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse thoughts" else "Expand thoughts",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(140))
            ) {
                Text(
                    text = thinkingText,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    }
}

private val THINKING_PHRASES = listOf(
    "Thinking…", "Reasoning through structure…", "Planning the approach…", "Keeping connection alive…", "Working through details…"
)

@Composable
fun ThinkingIndicator() {
    var index by remember { mutableIntStateOf(0) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            elapsedSec++
            if (elapsedSec % 2 == 0) {
                index = (index + 1) % THINKING_PHRASES.size
            }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        TypingDots()
        Text(
            text = if (elapsedSec >= 3) "${THINKING_PHRASES[index]} (${elapsedSec}s)" else THINKING_PHRASES[index],
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TypingDots(dotSize: androidx.compose.ui.unit.Dp = 6.dp) {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f, targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 600, delayMillis = i * 150),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot$i"
            )
            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
                shape = CircleShape,
                modifier = Modifier.size(dotSize)
            ) {}
        }
    }
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

