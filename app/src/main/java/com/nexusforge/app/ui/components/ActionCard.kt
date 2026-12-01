package com.nexusforge.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.nexusforge.app.ui.theme.ErrorRed
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

private fun iconFor(toolName: String) = when (toolName) {
    ToolRegistry.READ_FILE -> Icons.Default.Description
    ToolRegistry.WRITE_FILE -> Icons.Default.EditNote
    ToolRegistry.PATCH_FILE -> Icons.Default.AutoFixHigh
    ToolRegistry.SEARCH_IN_FILES -> Icons.Default.FindInPage
    ToolRegistry.LIST_FILES -> Icons.Default.ListAlt
    ToolRegistry.ZIP_PROJECT -> Icons.Default.FolderZip
    ToolRegistry.MOVE_FILE -> Icons.AutoMirrored.Filled.DriveFileMove
    ToolRegistry.DELETE_FILE -> Icons.Default.DeleteOutline
    else -> Icons.Default.Description
}

private fun labelFor(toolName: String, status: ToolStatus) = when (toolName) {
    ToolRegistry.READ_FILE -> if (status == ToolStatus.RUNNING) "Reading" else "Read"
    ToolRegistry.WRITE_FILE -> when (status) {
        ToolStatus.RUNNING -> "Writing"
        ToolStatus.DONE -> "Wrote"
        ToolStatus.ERROR -> "Write failed"
    }
    ToolRegistry.PATCH_FILE -> when (status) {
        ToolStatus.RUNNING -> "Patching"
        ToolStatus.DONE -> "Patched"
        ToolStatus.ERROR -> "Patch failed"
    }
    ToolRegistry.SEARCH_IN_FILES -> when (status) {
        ToolStatus.RUNNING -> "Searching"
        ToolStatus.DONE -> "Searched"
        ToolStatus.ERROR -> "Search failed"
    }
    ToolRegistry.LIST_FILES -> if (status == ToolStatus.RUNNING) "Scanning" else "Scanned"
    ToolRegistry.ZIP_PROJECT -> if (status == ToolStatus.RUNNING) "Zipping" else "Zipped"
    ToolRegistry.MOVE_FILE -> when (status) {
        ToolStatus.RUNNING -> "Moving"
        ToolStatus.DONE -> "Moved"
        ToolStatus.ERROR -> "Move failed"
    }
    ToolRegistry.DELETE_FILE -> when (status) {
        ToolStatus.RUNNING -> "Removing"
        ToolStatus.DONE -> "Removed"
        ToolStatus.ERROR -> "Remove failed"
    }
    else -> toolName
}

fun isReadInspectionTool(toolName: String): Boolean =
    toolName == ToolRegistry.READ_FILE ||
        toolName == ToolRegistry.LIST_FILES ||
        toolName == ToolRegistry.SEARCH_IN_FILES

@Composable
fun ReadFilesGroupCard(
    chips: List<ToolChip>,
    isActivelyReading: Boolean,
    groupKey: String,
    modifier: Modifier = Modifier,
    onExpand: ((ToolChip) -> Unit)? = null
) {
    if (chips.isEmpty()) return

    var expanded by remember(groupKey) { mutableStateOf(isActivelyReading) }
    var manuallyHiddenWhileReading by remember(groupKey) { mutableStateOf(false) }

    LaunchedEffect(isActivelyReading) {
        if (isActivelyReading) {
            if (!manuallyHiddenWhileReading) {
                expanded = true
            }
        } else {
            expanded = false
            manuallyHiddenWhileReading = false
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "read_group_chevron"
    )

    val hasRunning = chips.any { it.status == ToolStatus.RUNNING }
    val hasError = chips.any { it.status == ToolStatus.ERROR }
    val doneCount = chips.count { it.status == ToolStatus.DONE }
    val accentColor = when {
        hasRunning -> MaterialTheme.colorScheme.primary
        hasError -> ErrorRed
        else -> SuccessGreen
    }

    val summaryLabel = remember(chips, isActivelyReading) {
        val activeFile = chips.lastOrNull { it.status == ToolStatus.RUNNING }
        if (isActivelyReading && activeFile != null) {
            val target = activeFile.path?.substringAfterLast('/')
            when (activeFile.toolName) {
                ToolRegistry.SEARCH_IN_FILES -> if (target != null) "Searching \"$target\"…" else "Searching files…"
                ToolRegistry.LIST_FILES -> "Scanning project files…"
                else -> if (target != null) "Reading $target…" else "Reading files…"
            }
        } else if (chips.size == 1) {
            val only = chips.first()
            val name = only.path?.substringAfterLast('/')
            when (only.toolName) {
                ToolRegistry.LIST_FILES -> if (name.isNullOrBlank()) "Scanned project files" else "Scanned $name"
                ToolRegistry.SEARCH_IN_FILES -> if (name.isNullOrBlank()) "Searched files" else "Searched \"$name\""
                else -> if (name.isNullOrBlank()) "Read 1 file" else "Read $name"
            }
        } else {
            val reads = chips.count { it.toolName == ToolRegistry.READ_FILE }
            val scans = chips.count { it.toolName == ToolRegistry.LIST_FILES }
            val searches = chips.count { it.toolName == ToolRegistry.SEARCH_IN_FILES }
            val parts = buildList {
                if (reads > 0) add("Read $reads ${if (reads == 1) "file" else "files"}")
                if (scans > 0) add("$scans ${if (scans == 1) "scan" else "scans"}")
                if (searches > 0) add("$searches ${if (searches == 1) "search" else "searches"}")
            }
            if (isActivelyReading) {
                "${parts.joinToString(" · ")}…"
            } else {
                parts.joinToString(" · ")
            }
        }
    }

    val headerIcon = when {
        chips.all { it.toolName == ToolRegistry.SEARCH_IN_FILES } -> Icons.Default.FindInPage
        chips.all { it.toolName == ToolRegistry.LIST_FILES } -> Icons.Default.ListAlt
        else -> Icons.Default.Description
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                hasRunning -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                hasError -> ErrorRed.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = !expanded
                        expanded = next
                        if (isActivelyReading) {
                            manuallyHiddenWhileReading = !next
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("read_files_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = accentColor.copy(alpha = 0.14f),
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.padding(5.dp).size(13.dp)
                    )
                }

                Text(
                    text = summaryLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (chips.size > 1 || hasRunning) {
                    Surface(
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = if (hasRunning) "$doneCount/${chips.size}" else "${chips.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = if (expanded) "Hide" else "Show",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when {
                    hasRunning -> SpinningDot(color = accentColor)
                    hasError -> Icon(
                        Icons.Default.Close,
                        contentDescription = "Some reads failed",
                        tint = ErrorRed,
                        modifier = Modifier.size(14.dp)
                    )
                    else -> Icon(
                        Icons.Default.Check,
                        contentDescription = "All read",
                        tint = SuccessGreen,
                        modifier = Modifier.size(14.dp)
                    )
                }

                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Hide read files" else "Show read files",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }

            if (hasRunning) {
                RunningShimmerBar(color = accentColor)
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(140))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (chip in chips) {
                        ActionCard(
                            chip = chip,
                            onExpand = onExpand
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionCard(
    chip: ToolChip,
    modifier: Modifier = Modifier,
    onExpand: ((ToolChip) -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    val accentColor = when (chip.status) {
        ToolStatus.RUNNING -> MaterialTheme.colorScheme.primary
        ToolStatus.DONE -> SuccessGreen
        ToolStatus.ERROR -> ErrorRed
    }

    val isWriteLikeTool = chip.toolName == ToolRegistry.WRITE_FILE || chip.toolName == ToolRegistry.PATCH_FILE
    val isCodeCapable = isWriteLikeTool ||
        chip.toolName == ToolRegistry.READ_FILE ||
        chip.toolName == ToolRegistry.SEARCH_IN_FILES
    val hasPreviewCode = !chip.codePreview.isNullOrBlank()
    val canExpand = onExpand != null && isCodeCapable && (!chip.path.isNullOrBlank() || hasPreviewCode)

    val lineCount = chip.lineCount ?: chip.codePreview?.let {
        if (it.isEmpty()) 0 else it.count { c -> c == '\n' } + 1
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (chip.status == ToolStatus.RUNNING) {
                accentColor.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = accentColor.copy(alpha = 0.16f),
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = iconFor(chip.toolName),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.padding(5.dp).size(14.dp)
                    )
                }

                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = labelFor(chip.toolName, chip.status),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (chip.status == ToolStatus.RUNNING) accentColor else MaterialTheme.colorScheme.onSurface
                        )
                        if (!chip.path.isNullOrBlank()) {
                            Text(
                                text = chip.path,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }

                if (lineCount != null && lineCount > 0 && isWriteLikeTool) {
                    Surface(
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "$lineCount ln",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (hasPreviewCode && chip.status != ToolStatus.RUNNING) {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(chip.codePreview.orEmpty()))
                            copied = true
                        },
                        modifier = Modifier.size(28.dp).testTag("tool_copy_button")
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = if (copied) "Copied code" else "Copy written code",
                            tint = if (copied) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                if (canExpand) {
                    IconButton(
                        onClick = { onExpand?.invoke(chip) },
                        modifier = Modifier.size(28.dp).testTag("tool_expand_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInFull,
                            contentDescription = "Expand to view code",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                when (chip.status) {
                    ToolStatus.RUNNING -> SpinningDot(color = accentColor)
                    ToolStatus.DONE -> Icon(
                        Icons.Default.Check,
                        contentDescription = "Done",
                        tint = SuccessGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    ToolStatus.ERROR -> Icon(
                        Icons.Default.Close,
                        contentDescription = "Failed",
                        tint = ErrorRed,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            if (chip.status == ToolStatus.RUNNING) {
                RunningShimmerBar(color = accentColor)
            }

            // Live cloud preview while writing/patching OR compact finished snippet
            AnimatedVisibility(
                visible = isWriteLikeTool && hasPreviewCode,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(140))
            ) {
                val previewText = chip.codePreview.orEmpty()
                val previewBg = MaterialTheme.colorScheme.background
                val verticalScroll = rememberScrollState()
                val horizontalScroll = rememberScrollState()

                LaunchedEffect(previewText, chip.status) {
                    if (chip.status == ToolStatus.RUNNING) {
                        verticalScroll.scrollTo(verticalScroll.maxValue)
                    }
                }

                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(previewBg)
                            .then(
                                if (canExpand && chip.status == ToolStatus.DONE) {
                                    Modifier.clickable { onExpand?.invoke(chip) }
                                } else Modifier
                            )
                    ) {
                        if (chip.status == ToolStatus.RUNNING) {
                            // Live "cloud" preview: shows just the newest ~4-5 lines scrolling smoothly
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp, max = 94.dp)
                                    .verticalScroll(verticalScroll)
                                    .horizontalScroll(horizontalScroll)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = previewText,
                                    fontFamily = MonoFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f)
                                )
                            }
                            // Top fade cloud mask so earlier lines soften out smoothly
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(22.dp)
                                    .align(Alignment.TopCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(previewBg, previewBg.copy(alpha = 0f))
                                        )
                                    )
                            )
                        } else {
                            // Completed write_file compact snippet preview (tap or Expand icon to view full file)
                            val snippetLines = remember(previewText) {
                                previewText.replace("\r\n", "\n").split("\n").take(4).joinToString("\n")
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 78.dp)
                                    .horizontalScroll(horizontalScroll)
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = snippetLines,
                                    fontFamily = MonoFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.5.sp,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if ((lineCount ?: 0) > 4) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(20.dp)
                                        .align(Alignment.BottomCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(previewBg.copy(alpha = 0f), previewBg)
                                            )
                                        )
                                )
                            }
                        }
                    }
                }
            }

            if (chip.status == ToolStatus.ERROR && !chip.detail.isNullOrBlank()) {
                Text(
                    text = chip.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = ErrorRed,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun RunningShimmerBar(color: Color) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer_shift"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color.Transparent, color.copy(alpha = 0.85f), Color.Transparent),
                    start = Offset(shift * 400f - 180f, 0f),
                    end = Offset(shift * 400f + 180f, 0f)
                )
            )
    )
}

@Composable
private fun SpinningDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "spin")
    val alpha by transition.animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    Surface(
        color = color.copy(alpha = alpha),
        shape = CircleShape,
        modifier = Modifier.size(9.dp).clip(CircleShape)
    ) {}
}
