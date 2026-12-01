package com.nexusforge.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.app.data.SettingsStore
import com.nexusforge.app.data.ToolChip
import com.nexusforge.app.data.ToolStatus
import com.nexusforge.app.data.UiChatMessage
import com.nexusforge.app.data.organizer.LogLine
import com.nexusforge.app.data.workspace.IssueSeverity
import com.nexusforge.app.data.workspace.ProjectHealthSummary
import com.nexusforge.app.data.workspace.ProjectType
import com.nexusforge.app.data.workspace.StructuralIssue
import com.nexusforge.app.ui.components.ActionCard
import com.nexusforge.app.ui.components.CodeViewerDialog
import com.nexusforge.app.ui.components.CodeViewerPayload
import com.nexusforge.app.ui.components.ProjectTypeIconBadge
import com.nexusforge.app.ui.components.ProjectTypePill
import com.nexusforge.app.ui.components.ReadFilesGroupCard
import com.nexusforge.app.ui.components.ThinkingIndicator
import com.nexusforge.app.ui.components.isReadInspectionTool
import com.nexusforge.app.ui.markdown.MarkdownText
import com.nexusforge.app.ui.theme.AccentAmber
import com.nexusforge.app.ui.theme.AccentForge
import com.nexusforge.app.ui.theme.ErrorRed
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import com.nexusforge.app.viewmodel.AppUiState
import com.nexusforge.app.viewmodel.OrganizerMode
import com.nexusforge.app.viewmodel.OrganizerPhase
import com.nexusforge.app.viewmodel.OrganizerStats
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch

private data class ReorganizePreset(
    val label: String,
    val prompt: String
)

private val REORGANIZE_PRESETS = listOf(
    ReorganizePreset(
        label = "Clean Architecture",
        prompt = "Analyze imports and dependencies across the project, then reorganize files into clean layers (data, model, ui, utils) and update affected references."
    ),
    ReorganizePreset(
        label = "Group by Feature",
        prompt = "Understand every feature in the codebase and group related screens, state, models, and helpers into cohesive feature folders."
    ),
    ReorganizePreset(
        label = "Split Large Files",
        prompt = "Read the codebase, identify overly large or multi-responsibility files, split them into focused modules, and keep everything navigable."
    ),
    ReorganizePreset(
        label = "Tidy & Dedupe",
        prompt = "Standardize folder and file naming, consolidate scattered helpers, remove dead or duplicate files, and leave a clean root structure."
    )
)

@Composable
fun OrganizerScreen(
    state: AppUiState,
    onSelectMode: (OrganizerMode) -> Unit,
    onOpenProjectPicker: () -> Unit,
    onOpenProviderPicker: () -> Unit,
    onReorganizeProject: (strategyGoal: String) -> Unit,
    onOrganizeDump: (rawDump: String, createNewProject: Boolean, newProjectName: String) -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onViewProjectInWorkspace: () -> Unit,
    onReadWorkspaceFile: suspend (String) -> String,
    onRefreshHealth: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var selectedPreset by rememberSaveable { mutableStateOf<String?>(null) }
    var strategyGoal by rememberSaveable { mutableStateOf("") }
    var dumpText by rememberSaveable { mutableStateOf("") }
    var createNewProject by rememberSaveable { mutableStateOf(false) }
    var newProjectName by rememberSaveable { mutableStateOf("") }
    var codeViewerPayload by remember { mutableStateOf<CodeViewerPayload?>(null) }

    val openChipInViewer: (ToolChip) -> Unit = { chip ->
        val path = chip.path ?: "file"
        val ext = path.substringAfterLast('.', "").ifBlank { null }
        val inline = chip.codePreview
        if (!inline.isNullOrBlank()) {
            codeViewerPayload = CodeViewerPayload(title = path, language = ext, code = inline)
        } else {
            codeViewerPayload = CodeViewerPayload(title = path, language = ext, isLoading = true)
            scope.launch {
                val content = onReadWorkspaceFile(path)
                codeViewerPayload = CodeViewerPayload(title = path, language = ext, code = content, isLoading = false)
            }
        }
    }

    // Auto-scroll to latest step while organizer agent is running
    LaunchedEffect(state.organizerMessages.size, state.organizerDumpChips.size) {
        if (state.organizerRunning && listState.layoutInfo.totalItemsCount > 0) {
            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1)
        }
    }

    val activeProfile = state.activeProviderProfile
    val isProviderReady = activeProfile != null &&
        (activeProfile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(activeProfile.baseUrl))
    val activeProject = state.activeProject
    val hasOutput = state.organizerMessages.isNotEmpty() ||
        state.organizerDumpChips.isNotEmpty() ||
        state.organizerLog.isNotEmpty() ||
        state.organizerResultSummary != null

    Column(Modifier.fillMaxSize()) {
        // Fixed top header with target project + provider + mode switch
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Code Organizer",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (state.organizerMode == OrganizerMode.REORGANIZE) {
                                "Reads project files first, then restructures for clarity"
                            } else {
                                "Splits pasted source blobs into structured project files"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (hasOutput && !state.organizerRunning) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier.testTag("organizer_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CleaningServices,
                                contentDescription = "Clear organizer log",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Context pills: Target Project & Active Model
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContextPill(
                        icon = Icons.Default.FolderOpen,
                        label = activeProject?.let { proj ->
                            val count = state.workspaceStats?.fileCount
                            if (count != null) "${proj.name} · $count files" else proj.name
                        } ?: "Select project",
                        dotColor = if (activeProject != null) MaterialTheme.colorScheme.primary else ErrorRed,
                        onClick = onOpenProjectPicker,
                        enabled = !state.organizerRunning,
                        testTag = "organizer_project_pill"
                    )

                    ContextPill(
                        icon = Icons.Default.AutoAwesome,
                        label = activeProfile?.let { "${it.name} · ${it.model}" } ?: "Add provider",
                        dotColor = if (isProviderReady) SuccessGreen else ErrorRed,
                        onClick = onOpenProviderPicker,
                        enabled = !state.organizerRunning,
                        testTag = "organizer_provider_pill"
                    )
                }

                // Mode Switcher
                OrganizerModeSwitcher(
                    selected = state.organizerMode,
                    enabled = !state.organizerRunning,
                    onSelect = onSelectMode
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.organizerMode == OrganizerMode.REORGANIZE) {
                if (activeProject != null) {
                    item(key = "project_health_summary") {
                        ProjectHealthSummaryCard(
                            projectName = activeProject.name,
                            health = state.activeProjectHealth,
                            isAnalyzing = state.isAnalyzingHealth,
                            onRefresh = onRefreshHealth
                        )
                    }

                    state.activeProjectHealth?.let { healthSummary ->
                        item(key = "cleanup_wizard_card") {
                            CleanupWizardCard(
                                projectId = activeProject.id,
                                projectName = activeProject.name,
                                issues = healthSummary.structuralIssues,
                                isRunning = state.organizerRunning,
                                canApply = isProviderReady,
                                onInspectFile = { path ->
                                    val ext = path.substringAfterLast('.', "").ifBlank { null }
                                    codeViewerPayload = CodeViewerPayload(title = path, language = ext, isLoading = true)
                                    scope.launch {
                                        val content = onReadWorkspaceFile(path)
                                        codeViewerPayload = CodeViewerPayload(title = path, language = ext, code = content, isLoading = false)
                                    }
                                },
                                onConfirmApply = { confirmedIssues ->
                                    val prompt = buildWizardCleanupPrompt(confirmedIssues)
                                    strategyGoal = prompt
                                    selectedPreset = null
                                    onReorganizeProject(prompt)
                                }
                            )
                        }
                    }
                }

                item(key = "reorganize_controls") {
                    ReorganizeControlsCard(
                        projectName = activeProject?.name,
                        fileCount = state.workspaceStats?.fileCount ?: 0,
                        isRunning = state.organizerRunning,
                        canStart = activeProject != null && activeProfile != null,
                        phase = state.organizerPhase,
                        selectedPreset = selectedPreset,
                        strategyGoal = strategyGoal,
                        onSelectPreset = { preset ->
                            if (selectedPreset == preset.label) {
                                selectedPreset = null
                            } else {
                                selectedPreset = preset.label
                                strategyGoal = preset.prompt
                            }
                        },
                        onGoalChange = {
                            strategyGoal = it
                            if (selectedPreset != null && REORGANIZE_PRESETS.none { p -> p.prompt == it }) {
                                selectedPreset = null
                            }
                        },
                        onStart = { onReorganizeProject(strategyGoal) },
                        onStop = onStop
                    )
                }

                if (state.organizerPhase != OrganizerPhase.IDLE || state.organizerMessages.isNotEmpty()) {
                    item(key = "reorganize_stepper") {
                        OrganizerProgressCard(
                            phase = state.organizerPhase,
                            statusLabel = state.organizerStatusLabel,
                            stats = state.organizerStats,
                            isRunning = state.organizerRunning
                        )
                    }
                }

                items(state.organizerMessages, key = { it.id }) { msg ->
                    OrganizerAgentStepCard(
                        message = msg,
                        onExpandCode = { lang, code ->
                            codeViewerPayload = CodeViewerPayload(
                                title = lang?.uppercase()?.let { "$it snippet" } ?: "Code snippet",
                                language = lang,
                                code = code
                            )
                        },
                        onExpandChip = openChipInViewer
                    )
                }

                if (state.organizerPhase == OrganizerPhase.DONE && state.organizerResultSummary != null) {
                    item(key = "reorganize_done_banner") {
                        OrganizerSuccessBanner(
                            summary = state.organizerResultSummary,
                            onViewWorkspace = onViewProjectInWorkspace
                        )
                    }
                } else if (state.organizerPhase == OrganizerPhase.FAILED && state.organizerResultSummary != null) {
                    item(key = "reorganize_failed_banner") {
                        OrganizerErrorBanner(
                            summary = state.organizerResultSummary,
                            onRetry = { onReorganizeProject(strategyGoal) }
                        )
                    }
                }
            } else {
                // IMPORT_DUMP MODE
                item(key = "dump_controls") {
                    ImportDumpControlsCard(
                        activeProjectName = activeProject?.name,
                        dumpText = dumpText,
                        onDumpChange = { dumpText = it },
                        onPaste = { clipboard.getText()?.text?.let { dumpText = it } },
                        createNewProject = createNewProject,
                        onToggleCreateNew = { createNewProject = it },
                        newProjectName = newProjectName,
                        onNewProjectNameChange = { newProjectName = it },
                        isRunning = state.organizerRunning,
                        onStart = { onOrganizeDump(dumpText, createNewProject, newProjectName) },
                        onStop = onStop
                    )
                }

                if (state.organizerPhase == OrganizerPhase.THINKING && state.organizerRunning) {
                    item(key = "dump_thinking") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ThinkingIndicator()
                                Text(
                                    text = if (state.organizerThinkingChars > 0) {
                                        "Parsing & structuring files… (${state.organizerThinkingChars} chars received)"
                                    } else {
                                        "Analyzing pasted source…"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (state.organizerLog.isNotEmpty() && state.organizerDumpChips.isEmpty()) {
                    items(state.organizerLog) { line ->
                        DumpLogRow(line)
                    }
                }

                if (state.organizerDumpChips.isNotEmpty()) {
                    item(key = "dump_files_header") {
                        Text(
                            text = "Organized Files (${state.organizerDumpChips.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    items(state.organizerDumpChips) { chip ->
                        ActionCard(
                            chip = chip,
                            onExpand = openChipInViewer
                        )
                    }
                    // Surface any skipped/error log lines below chips
                    val errorLines = state.organizerLog.filter { it.isError }
                    if (errorLines.isNotEmpty()) {
                        items(errorLines) { line ->
                            DumpLogRow(line)
                        }
                    }
                }

                if (state.organizerPhase == OrganizerPhase.DONE && state.organizerResultSummary != null) {
                    item(key = "dump_done_banner") {
                        OrganizerSuccessBanner(
                            summary = state.organizerResultSummary,
                            onViewWorkspace = onViewProjectInWorkspace
                        )
                    }
                } else if (state.organizerPhase == OrganizerPhase.FAILED && state.organizerResultSummary != null) {
                    item(key = "dump_failed_banner") {
                        OrganizerErrorBanner(
                            summary = state.organizerResultSummary,
                            onRetry = { onOrganizeDump(dumpText, createNewProject, newProjectName) }
                        )
                    }
                }
            }
        }
    }

    codeViewerPayload?.let { payload ->
        CodeViewerDialog(
            payload = payload,
            onDismiss = { codeViewerPayload = null }
        )
    }
}

@Composable
private fun ContextPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    dotColor: Color,
    onClick: () -> Unit,
    enabled: Boolean,
    testTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
        modifier = Modifier
            .testTag(testTag)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(color = dotColor, shape = CircleShape, modifier = Modifier.size(7.dp)) {}
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OrganizerModeSwitcher(
    selected: OrganizerMode,
    enabled: Boolean,
    onSelect: (OrganizerMode) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModeTabButton(
                label = "Reorganize Project",
                icon = Icons.Default.AccountTree,
                selected = selected == OrganizerMode.REORGANIZE,
                enabled = enabled,
                onClick = { onSelect(OrganizerMode.REORGANIZE) },
                modifier = Modifier.weight(1f).testTag("organizer_mode_reorganize")
            )
            ModeTabButton(
                label = "Import Dump",
                icon = Icons.Default.ContentPaste,
                selected = selected == OrganizerMode.IMPORT_DUMP,
                enabled = enabled,
                onClick = { onSelect(OrganizerMode.IMPORT_DUMP) },
                modifier = Modifier.weight(1f).testTag("organizer_mode_dump")
            )
        }
    }
}

@Composable
private fun ModeTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
        modifier = modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReorganizeControlsCard(
    projectName: String?,
    fileCount: Int,
    isRunning: Boolean,
    canStart: Boolean,
    phase: OrganizerPhase,
    selectedPreset: String?,
    strategyGoal: String,
    onSelectPreset: (ReorganizePreset) -> Unit,
    onGoalChange: (String) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountTree,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(7.dp).size(16.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (projectName != null) "Restructure \"$projectName\"" else "Select a project to reorganize",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (fileCount > 0) {
                            "$fileCount files will be scanned & analyzed before any edits"
                        } else {
                            "Agent reads every file first, then moves, splits, and cleans folders"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Quick strategy preset chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                REORGANIZE_PRESETS.forEach { preset ->
                    val isSelected = selectedPreset == preset.label
                    FilterChip(
                        selected = isSelected,
                        enabled = !isRunning,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            OutlinedTextField(
                value = strategyGoal,
                onValueChange = onGoalChange,
                enabled = !isRunning,
                maxLines = 3,
                placeholder = {
                    Text(
                        "Optional focus (e.g. group UI screens under ui/, extract models, fix imports)…",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                trailingIcon = {
                    if (strategyGoal.isNotEmpty() && !isRunning) {
                        IconButton(onClick = { onGoalChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear goal")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("organizer_goal_input")
            )

            if (isRunning) {
                OutlinedButton(
                    onClick = onStop,
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                    modifier = Modifier.fillMaxWidth().testTag("organizer_stop_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop Reorganization")
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = canStart,
                    modifier = Modifier.fillMaxWidth().testTag("organizer_start_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when (phase) {
                            OrganizerPhase.FAILED -> "Retry Reorganization"
                            OrganizerPhase.DONE -> "Reorganize Again"
                            else -> "Analyze & Reorganize"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OrganizerProgressCard(
    phase: OrganizerPhase,
    statusLabel: String,
    stats: OrganizerStats,
    isRunning: Boolean
) {
    val hasChanges = stats.filesWritten > 0 || stats.filesMoved > 0 || stats.filesDeleted > 0
    val step1Done = hasChanges || phase == OrganizerPhase.DONE
    val step2Active = phase == OrganizerPhase.WRITING
    val step2Done = phase == OrganizerPhase.DONE
    val step3Done = phase == OrganizerPhase.DONE
    val failed = phase == OrganizerPhase.FAILED

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        failed -> ErrorRed
                        phase == OrganizerPhase.DONE -> SuccessGreen
                        isRunning -> AccentForge
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = "${stats.filesRead} read · ${stats.filesMoved} moved · ${stats.filesWritten} updated",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 3-step visual workflow bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StepPill(
                    number = "1",
                    title = "Read & Map",
                    active = phase == OrganizerPhase.THINKING && !step1Done,
                    done = step1Done,
                    failed = failed && !step1Done,
                    modifier = Modifier.weight(1f)
                )
                StepPill(
                    number = "2",
                    title = "Restructure",
                    active = step2Active,
                    done = step2Done,
                    failed = failed && step1Done && !step2Done,
                    modifier = Modifier.weight(1f)
                )
                StepPill(
                    number = "3",
                    title = "Verified",
                    active = false,
                    done = step3Done,
                    failed = failed,
                    modifier = Modifier.weight(1f)
                )
            }

            if (stats.filesRead > 0 || hasChanges) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatBadge("Read", stats.filesRead, MaterialTheme.colorScheme.primary)
                    StatBadge("Moved", stats.filesMoved, AccentForge)
                    StatBadge("Written", stats.filesWritten, SuccessGreen)
                    if (stats.filesDeleted > 0) {
                        StatBadge("Removed", stats.filesDeleted, ErrorRed)
                    }
                }
            }
        }
    }
}

@Composable
private fun StepPill(
    number: String,
    title: String,
    active: Boolean,
    done: Boolean,
    failed: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = when {
        failed -> ErrorRed
        done -> SuccessGreen
        active -> AccentForge
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = if (active || done || failed) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            if (active || done || failed) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (done) {
                Icon(Icons.Default.Check, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(13.dp))
            } else {
                Text(
                    text = number,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (active || done || failed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatBadge(label: String, count: Int, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = "$label: $count",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFamily,
            fontSize = 10.5.sp,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun OrganizerAgentStepCard(
    message: UiChatMessage,
    onExpandCode: (language: String?, code: String) -> Unit,
    onExpandChip: (ToolChip) -> Unit
) {
    val isWaiting = message.isStreaming && message.text.isBlank() && message.toolChips.isEmpty()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            when {
                message.isError -> ErrorRed.copy(alpha = 0.5f)
                message.isStreaming -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isWaiting) {
                ThinkingIndicator()
            } else {
                if (message.text.isNotBlank()) {
                    MarkdownText(
                        raw = message.text,
                        isStreaming = message.isStreaming,
                        onExpandCode = onExpandCode
                    )
                }
                if (message.toolChips.isNotEmpty()) {
                    val groupedRuns = remember(message.toolChips) {
                        val runs = mutableListOf<List<ToolChip>>()
                        for (chip in message.toolChips) {
                            val lastRun = runs.lastOrNull()
                            if (lastRun != null && isReadInspectionTool(lastRun.first().toolName) && isReadInspectionTool(chip.toolName)) {
                                runs[runs.lastIndex] = lastRun + chip
                            } else {
                                runs.add(listOf(chip))
                            }
                        }
                        runs
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        groupedRuns.forEachIndexed { idx, run ->
                            if (isReadInspectionTool(run.first().toolName)) {
                                val isReadingNow = run.any { it.status == ToolStatus.RUNNING } ||
                                    (message.isStreaming && idx == groupedRuns.lastIndex)
                                ReadFilesGroupCard(
                                    chips = run,
                                    isActivelyReading = isReadingNow,
                                    groupKey = "org_read_${message.id}_$idx",
                                    onExpand = onExpandChip
                                )
                            } else {
                                run.forEach { chip ->
                                    ActionCard(
                                        chip = chip,
                                        onExpand = onExpandChip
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

@Composable
private fun ImportDumpControlsCard(
    activeProjectName: String?,
    dumpText: String,
    onDumpChange: (String) -> Unit,
    onPaste: () -> Unit,
    createNewProject: Boolean,
    onToggleCreateNew: (Boolean) -> Unit,
    newProjectName: String,
    onNewProjectNameChange: (String) -> Unit,
    isRunning: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Import & split a source dump",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Paste concatenated source files — labeled or unlabeled — and let the organizer split them into clean folders.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !createNewProject,
                    enabled = !isRunning,
                    onClick = { onToggleCreateNew(false) },
                    label = {
                        Text(
                            "Into ${activeProjectName ?: "active project"}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                FilterChip(
                    selected = createNewProject,
                    enabled = !isRunning,
                    onClick = { onToggleCreateNew(true) },
                    label = { Text("New project folder") }
                )
            }

            AnimatedVisibility(visible = createNewProject) {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = onNewProjectNameChange,
                    enabled = !isRunning,
                    singleLine = true,
                    label = { Text("New project folder name") },
                    placeholder = { Text("e.g. weather-dashboard") },
                    modifier = Modifier.fillMaxWidth().testTag("organizer_new_project_input")
                )
            }

            Box {
                OutlinedTextField(
                    value = dumpText,
                    onValueChange = onDumpChange,
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .testTag("organizer_dump_input"),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFamily),
                    placeholder = { Text("Paste project source code here…") }
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                ) {
                    if (dumpText.isNotEmpty() && !isRunning) {
                        IconButton(onClick = { onDumpChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear pasted dump")
                        }
                    }
                    IconButton(onClick = onPaste, enabled = !isRunning) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste from clipboard")
                    }
                }
            }

            if (dumpText.isNotEmpty()) {
                val lines = remember(dumpText) { dumpText.count { it == '\n' } + 1 }
                Text(
                    text = "${dumpText.length} chars · $lines lines",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isRunning) {
                OutlinedButton(
                    onClick = onStop,
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                    modifier = Modifier.fillMaxWidth().testTag("organizer_stop_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop Import")
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = dumpText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("organizer_dump_submit")
                ) {
                    Icon(Icons.Default.AccountTree, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Split & Organize Files")
                }
            }
        }
    }
}

@Composable
private fun DumpLogRow(line: LogLine) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            if (line.isError) Icons.Default.ErrorOutline else Icons.Default.Check,
            contentDescription = null,
            tint = if (line.isError) ErrorRed else SuccessGreen,
            modifier = Modifier.size(16.dp)
        )
        Text(
            line.text,
            fontFamily = MonoFamily,
            style = MaterialTheme.typography.bodySmall,
            color = if (line.isError) ErrorRed else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun OrganizerSuccessBanner(summary: String, onViewWorkspace: () -> Unit) {
    Surface(
        color = SuccessGreen.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.TaskAlt, contentDescription = null, tint = SuccessGreen)
            Text(summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = onViewWorkspace,
                modifier = Modifier.testTag("organizer_view_workspace")
            ) {
                Text("Inspect")
            }
        }
    }
}

@Composable
private fun ProjectHealthSummaryCard(
    projectName: String,
    health: ProjectHealthSummary?,
    isAnalyzing: Boolean,
    onRefresh: () -> Unit
) {
    val healthColor = when (health?.healthStatus) {
        "Healthy" -> SuccessGreen
        "Needs Split" -> ErrorRed
        "Moderate" -> AccentAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("organizer_health_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProjectTypeIconBadge(
                    projectType = health?.projectType ?: ProjectType.GENERAL,
                    containerSize = 38.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Code Health Summary",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (health != null) {
                            ProjectTypePill(projectType = health.projectType)
                        }
                    }
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (health != null) {
                    Surface(
                        color = healthColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, healthColor.copy(alpha = 0.38f))
                    ) {
                        Text(
                            text = health.healthStatus,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = healthColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    enabled = !isAnalyzing,
                    modifier = Modifier.size(32.dp).testTag("organizer_refresh_health")
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh code health metrics",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            if (health == null) {
                Text(
                    text = if (isAnalyzing) "Scanning files, classes, and lines of code…" else "Tap refresh to scan project health.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // 2x2 Metrics Grid
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HealthMetricTile(
                            label = "Files",
                            value = "${health.totalFiles}",
                            detail = "${health.totalFolders} ${if (health.totalFolders == 1) "folder" else "folders"} · ${formatHealthBytes(health.totalBytes)}",
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        HealthMetricTile(
                            label = "Lines of Code",
                            value = formatCompactNumber(health.totalLinesOfCode),
                            detail = if (health.totalFiles > 0) "~${health.avgLinesPerFile} lines/file" else "0 lines",
                            accent = Color(0xFF38BDF8),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HealthMetricTile(
                            label = "Classes & Types",
                            value = "${health.classCount}",
                            detail = "${health.functionCount} functions / composables",
                            accent = Color(0xFFA855F7),
                            modifier = Modifier.weight(1f)
                        )
                        HealthMetricTile(
                            label = "Modularity Score",
                            value = "${health.healthScore}%",
                            detail = if (health.largeFileCount > 0) {
                                "${health.largeFileCount} large (>250 ln)"
                            } else {
                                "No oversized files"
                            },
                            accent = healthColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Stacked language breakdown bar + legend
                if (health.languages.isNotEmpty()) {
                    val total = health.languages.sumOf { it.fileCount }.coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            health.languages.forEach { lang ->
                                val weight = (lang.fileCount.toFloat() / total.toFloat()).coerceAtLeast(0.05f)
                                Box(
                                    modifier = Modifier
                                        .weight(weight)
                                        .fillMaxHeight()
                                        .background(Color(lang.colorHex))
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            health.languages.take(5).forEach { lang ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        color = Color(lang.colorHex),
                                        shape = CircleShape,
                                        modifier = Modifier.size(7.dp)
                                    ) {}
                                    Text(
                                        text = "${lang.label} (${lang.fileCount})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFamily,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun HealthMetricTile(
    label: String,
    value: String,
    detail: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = MonoFamily,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatCompactNumber(value: Int): String = when {
    value >= 1000 -> String.format("%,d", value)
    else -> value.toString()
}

private fun formatHealthBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}

@Composable
private fun OrganizerErrorBanner(summary: String, onRetry: () -> Unit) {
    Surface(
        color = ErrorRed.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = ErrorRed)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            TextButton(
                onClick = onRetry,
                modifier = Modifier.testTag("organizer_retry_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Retry")
            }
        }
    }
}

private enum class WizardStep { IDLE, WALKTHROUGH, CONFIRM }

private fun buildWizardCleanupPrompt(issues: List<StructuralIssue>): String = buildString {
    append("Apply the confirmed Cleanup Wizard plan step by step. Read affected files first, reorganize cleanly, and update all affected imports/packages:\n")
    issues.forEachIndexed { index, issue ->
        append("${index + 1}. ${issue.title}: ${issue.suggestedPlan}")
        if (issue.affectedPaths.isNotEmpty()) {
            append(" (Affected: ${issue.affectedPaths.joinToString(", ")})")
        }
        append("\n")
    }
}.trim()

@Composable
private fun CleanupWizardCard(
    projectId: String,
    projectName: String,
    issues: List<StructuralIssue>,
    isRunning: Boolean,
    canApply: Boolean,
    onInspectFile: (String) -> Unit,
    onConfirmApply: (List<StructuralIssue>) -> Unit
) {
    var step by remember(projectId, issues) { mutableStateOf(WizardStep.IDLE) }
    var currentIndex by remember(projectId, issues) { mutableIntStateOf(0) }
    var selectedIds by remember(projectId, issues) { mutableStateOf(issues.map { it.id }.toSet()) }

    if (issues.isEmpty()) {
        Surface(
            color = SuccessGreen.copy(alpha = 0.08f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().testTag("organizer_wizard_clean")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = SuccessGreen,
                    modifier = Modifier.size(20.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Cleanup Wizard · Clean Structure",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "No structural issues detected in \"$projectName\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    val safeIndex = currentIndex.coerceIn(0, issues.lastIndex)
    val selectedIssues = remember(issues, selectedIds) { issues.filter { it.id in selectedIds } }
    val highCount = remember(issues) { issues.count { it.severity == IssueSeverity.HIGH } }
    val medCount = remember(issues) { issues.count { it.severity == IssueSeverity.MEDIUM } }
    val lowCount = remember(issues) { issues.count { it.severity == IssueSeverity.LOW } }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (step != WizardStep.IDLE) AccentAmber.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier.fillMaxWidth().testTag("organizer_cleanup_wizard_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (step) {
                WizardStep.IDLE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = AccentAmber.copy(alpha = 0.14f),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                tint = AccentAmber,
                                modifier = Modifier.padding(8.dp).size(18.dp)
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Cleanup Wizard",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${issues.size} structural ${if (issues.size == 1) "issue" else "issues"} found — review step by step before organizing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (highCount > 0) SeverityBadge(IssueSeverity.HIGH, count = highCount)
                        if (medCount > 0) SeverityBadge(IssueSeverity.MEDIUM, count = medCount)
                        if (lowCount > 0) SeverityBadge(IssueSeverity.LOW, count = lowCount)
                    }

                    OutlinedButton(
                        onClick = {
                            currentIndex = 0
                            selectedIds = issues.map { it.id }.toSet()
                            step = WizardStep.WALKTHROUGH
                        },
                        enabled = !isRunning,
                        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentAmber),
                        modifier = Modifier.fillMaxWidth().testTag("organizer_start_wizard")
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Launch Cleanup Wizard (${issues.size})")
                    }
                }

                WizardStep.WALKTHROUGH -> {
                    val issue = issues[safeIndex]
                    val isIncluded = issue.id in selectedIds
                    val severityColor = severityColorFor(issue.severity)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Step ${safeIndex + 1} of ${issues.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            SeverityBadge(issue.severity)
                        }
                        TextButton(
                            onClick = { step = WizardStep.IDLE },
                            enabled = !isRunning
                        ) {
                            Text("Exit")
                        }
                    }

                    LinearProgressIndicator(
                        progress = { (safeIndex + 1).toFloat() / issues.size.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                    )

                    Text(
                        text = issue.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = issue.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        color = severityColor.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, severityColor.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Recommended Fix",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = severityColor
                            )
                            Text(
                                text = issue.suggestedPlan,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (issue.affectedPaths.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Affected files (tap to inspect):",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                issue.affectedPaths.take(8).forEach { path ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                        modifier = Modifier.clickable { onInspectFile(path) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Description,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = path,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = MonoFamily,
                                                fontSize = 10.5.sp
                                            )
                                        }
                                    }
                                }
                                if (issue.affectedPaths.size > 8) {
                                    Text(
                                        text = "+${issue.affectedPaths.size - 8} more",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedIds = if (isIncluded) selectedIds - issue.id else selectedIds + issue.id
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (isIncluded) "Included in cleanup plan" else "Skipped for now",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${selectedIssues.size} of ${issues.size} issues queued",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = isIncluded,
                                onCheckedChange = { checked ->
                                    selectedIds = if (checked) selectedIds + issue.id else selectedIds - issue.id
                                },
                                modifier = Modifier.testTag("wizard_toggle_issue")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (safeIndex > 0) currentIndex = safeIndex - 1 else step = WizardStep.IDLE
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (safeIndex == 0) "Cancel" else "Previous")
                        }

                        Button(
                            onClick = {
                                if (safeIndex < issues.lastIndex) {
                                    currentIndex = safeIndex + 1
                                } else {
                                    step = WizardStep.CONFIRM
                                }
                            },
                            enabled = safeIndex < issues.lastIndex || selectedIssues.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("wizard_next_button")
                        ) {
                            Text(if (safeIndex < issues.lastIndex) "Next Issue" else "Review & Confirm")
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                WizardStep.CONFIRM -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Confirm Automatic Reorganization",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${selectedIssues.size} of ${issues.size} fixes selected for \"$projectName\"",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        selectedIssues.forEach { issue ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = true,
                                        onCheckedChange = { selectedIds = selectedIds - issue.id }
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = issue.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${issue.affectedPaths.size} affected files · ${issue.suggestedPlan}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!canApply) {
                        Text(
                            text = "Select or add a configured AI provider above to apply the cleanup.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ErrorRed
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { step = WizardStep.WALKTHROUGH },
                            enabled = !isRunning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Back")
                        }
                        Button(
                            onClick = {
                                val toApply = selectedIssues
                                step = WizardStep.IDLE
                                onConfirmApply(toApply)
                            },
                            enabled = canApply && !isRunning && selectedIssues.isNotEmpty(),
                            modifier = Modifier.weight(1.4f).testTag("wizard_confirm_apply")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Apply Cleanup")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeverityBadge(severity: IssueSeverity, count: Int? = null) {
    val color = severityColorFor(severity)
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = if (count != null) "$count ${severity.label}" else severity.label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun severityColorFor(severity: IssueSeverity): Color = when (severity) {
    IssueSeverity.HIGH -> ErrorRed
    IssueSeverity.MEDIUM -> AccentAmber
    IssueSeverity.LOW -> Color(0xFF38BDF8)
}

