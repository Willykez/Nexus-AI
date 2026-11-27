package com.nexusforge.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.nexusforge.app.data.FileNode
import com.nexusforge.app.data.Project
import com.nexusforge.app.data.ProjectSource
import com.nexusforge.app.data.WorkspaceStats
import com.nexusforge.app.data.workspace.ProjectType
import com.nexusforge.app.ui.components.CodeViewerDialog
import com.nexusforge.app.ui.components.CodeViewerPayload
import com.nexusforge.app.ui.components.ProjectTypeIconBadge
import com.nexusforge.app.ui.components.ProjectTypePill
import com.nexusforge.app.ui.theme.AccentAmber
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import com.nexusforge.app.viewmodel.AppUiState
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun WorkspaceScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onOpenProject: (String) -> Unit,
    onNavigateFolder: (String) -> Unit,
    onExitProject: () -> Unit,
    onActivateProject: (Project) -> Unit,
    onCreateSandboxProject: (String) -> Unit,
    onAttachFolder: () -> Unit,
    onRenameProject: (Project, String) -> Unit,
    onDeleteProject: (Project) -> Unit,
    onCreateFile: (projectId: String, path: String) -> Unit,
    onReadProjectFile: suspend (projectId: String, path: String) -> String,
    onRenameItem: (projectId: String, path: String, newName: String) -> Unit,
    onDeleteItem: (projectId: String, path: String) -> Unit,
    onZipProject: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var projectSearch by remember { mutableStateOf("") }
    var fileSearch by remember { mutableStateOf("") }
    var showCreateProjectDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var renameProjectTarget by remember { mutableStateOf<Project?>(null) }
    var renameProjectText by remember { mutableStateOf("") }
    var deleteProjectTarget by remember { mutableStateOf<Project?>(null) }

    var showCreateFileDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }
    var renameFileTarget by remember { mutableStateOf<Pair<String, FileNode>?>(null) }
    var renameFileText by remember { mutableStateOf("") }
    var deleteFileTarget by remember { mutableStateOf<Pair<String, FileNode>?>(null) }
    var codeViewerPayload by remember { mutableStateOf<CodeViewerPayload?>(null) }

    LaunchedEffect(Unit) {
        onRefresh()
    }

    val inspectedProject = remember(state.inspectedProjectId, state.projects) {
        state.inspectedProjectId?.let { id -> state.projects.find { it.id == id } }
    }

    // BackHandler inside WorkspaceScreen when drilled into a project or subfolder
    if (inspectedProject != null) {
        BackHandler {
            val currentFolder = state.inspectedFolderPath
            if (currentFolder.isNotBlank()) {
                val parent = currentFolder.substringBeforeLast('/', "")
                onNavigateFolder(parent)
            } else {
                fileSearch = ""
                onExitProject()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Exported ZIP banner
        if (state.lastExportedZip != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Archive ready: ${File(state.lastExportedZip).name}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val file = File(state.lastExportedZip)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(android.content.Intent.createChooser(intent, "Share archive"))
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share archive", modifier = Modifier.size(18.dp))
                    }
                }
            }
            HorizontalDivider()
        }

        if (inspectedProject == null) {
            // ---------------- LEVEL 1: EVERY PROJECT IN ITS OWN FOLDER ----------------
            WorkspaceProjectsRoot(
                projects = state.projects,
                activeProjectId = state.activeProject?.id,
                summaries = state.projectSummaries,
                projectTypes = state.projectTypes,
                searchQuery = projectSearch,
                onSearchChange = { projectSearch = it },
                onRefresh = onRefresh,
                onCreateSandbox = { showCreateProjectDialog = true },
                onAttachFolder = onAttachFolder,
                onOpenProject = { proj ->
                    fileSearch = ""
                    onOpenProject(proj.id)
                },
                onActivateProject = onActivateProject,
                onZipProject = { proj -> onZipProject(proj.id) },
                onRenameProject = { proj ->
                    renameProjectTarget = proj
                    renameProjectText = proj.name
                },
                onDeleteProject = { proj -> deleteProjectTarget = proj }
            )
        } else {
            // ---------------- LEVEL 2: INSIDE A SINGLE PROJECT FOLDER ----------------
            val tree = state.inspectedProjectTree
                ?: if (inspectedProject.id == state.activeProject?.id) state.fileTree
                else FileNode("", inspectedProject.name, true, 0)

            WorkspaceProjectBrowser(
                project = inspectedProject,
                projectType = state.projectTypes[inspectedProject.id] ?: ProjectType.GENERAL,
                isActive = inspectedProject.id == state.activeProject?.id,
                rootTree = tree,
                currentFolderPath = state.inspectedFolderPath,
                highlightedPath = if (inspectedProject.id == state.activeProject?.id) state.highlightedPath else null,
                searchQuery = fileSearch,
                onSearchChange = { fileSearch = it },
                onNavigateUp = {
                    if (state.inspectedFolderPath.isNotBlank()) {
                        onNavigateFolder(state.inspectedFolderPath.substringBeforeLast('/', ""))
                    } else {
                        fileSearch = ""
                        onExitProject()
                    }
                },
                onExitToProjects = {
                    fileSearch = ""
                    onExitProject()
                },
                onNavigateFolder = onNavigateFolder,
                onActivateProject = { onActivateProject(inspectedProject) },
                onRefresh = onRefresh,
                onZip = { onZipProject(inspectedProject.id) },
                onCreateFile = {
                    newFileName = ""
                    showCreateFileDialog = true
                },
                onOpenFile = { node ->
                    val lang = node.name.substringAfterLast('.', "").ifBlank { null }
                    codeViewerPayload = CodeViewerPayload(
                        title = node.path,
                        language = lang,
                        isLoading = true
                    )
                    scope.launch {
                        val content = onReadProjectFile(inspectedProject.id, node.path)
                        codeViewerPayload = CodeViewerPayload(
                            title = node.path,
                            language = lang,
                            code = content
                        )
                    }
                },
                onRenameNode = { node ->
                    renameFileTarget = inspectedProject.id to node
                    renameFileText = node.name
                },
                onDeleteNode = { node ->
                    deleteFileTarget = inspectedProject.id to node
                }
            )
        }
    }

    // Code viewer modal
    codeViewerPayload?.let { payload ->
        CodeViewerDialog(
            payload = payload,
            onDismiss = { codeViewerPayload = null }
        )
    }

    // Create sandbox project dialog
    if (showCreateProjectDialog) {
        AlertDialog(
            onDismissRequest = { showCreateProjectDialog = false },
            title = { Text("New project folder") },
            text = {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    placeholder = { Text("e.g. weather-app") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateSandboxProject(newProjectName.ifBlank { "New sandbox" })
                        newProjectName = ""
                        showCreateProjectDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateProjectDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Create file dialog
    if (showCreateFileDialog && inspectedProject != null) {
        AlertDialog(
            onDismissRequest = { showCreateFileDialog = false },
            title = { Text("New file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.inspectedFolderPath.isNotBlank()) {
                        Text(
                            "Inside ${state.inspectedFolderPath}/",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = newFileName,
                        onValueChange = { newFileName = it },
                        placeholder = { Text("e.g. Main.kt or utils/Helper.kt") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = newFileName.trim().trimStart('/')
                        if (cleaned.isNotBlank()) {
                            val targetPath = if (state.inspectedFolderPath.isBlank()) cleaned
                            else "${state.inspectedFolderPath}/$cleaned"
                            onCreateFile(inspectedProject.id, targetPath)
                        }
                        showCreateFileDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFileDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Rename project dialog
    renameProjectTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { renameProjectTarget = null },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(
                    value = renameProjectText,
                    onValueChange = { renameProjectText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { onRenameProject(proj, renameProjectText); renameProjectTarget = null }) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameProjectTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Delete project dialog
    deleteProjectTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { deleteProjectTarget = null },
            title = { Text("Delete \"${proj.name}\"?") },
            text = {
                Text(
                    if (proj.source is ProjectSource.Sandbox)
                        "This permanently deletes every file in this project folder. This can't be undone."
                    else
                        "This only detaches the folder from Nexus Forge — your real files on device remain untouched."
                )
            },
            confirmButton = {
                TextButton(onClick = { onDeleteProject(proj); deleteProjectTarget = null }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteProjectTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Rename file/folder dialog
    renameFileTarget?.let { (projId, node) ->
        AlertDialog(
            onDismissRequest = { renameFileTarget = null },
            title = { Text("Rename ${if (node.isDirectory) "folder" else "file"}") },
            text = {
                OutlinedTextField(
                    value = renameFileText,
                    onValueChange = { renameFileText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameItem(projId, node.path, renameFileText)
                    renameFileTarget = null
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameFileTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Delete file/folder dialog
    deleteFileTarget?.let { (projId, node) ->
        AlertDialog(
            onDismissRequest = { deleteFileTarget = null },
            title = { Text("Delete ${node.name}?") },
            text = { Text("${node.path} will be permanently deleted. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteItem(projId, node.path)
                    deleteFileTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteFileTarget = null }) { Text("Cancel") }
            }
        )
    }
}

private enum class DateFilter(val label: String) {
    ALL("All"),
    TODAY("Today"),
    WEEK("Last 7d")
}

private enum class ProjectSort(val label: String) {
    RECENT("Recent"),
    NAME("A–Z")
}

@Composable
private fun WorkspaceProjectsRoot(
    projects: List<Project>,
    activeProjectId: String?,
    summaries: Map<String, WorkspaceStats>,
    projectTypes: Map<String, ProjectType>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onCreateSandbox: () -> Unit,
    onAttachFolder: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onActivateProject: (Project) -> Unit,
    onZipProject: (Project) -> Unit,
    onRenameProject: (Project) -> Unit,
    onDeleteProject: (Project) -> Unit
) {
    var dateFilter by remember { mutableStateOf(DateFilter.ALL) }
    var typeFilter by remember { mutableStateOf<ProjectType?>(null) }
    var sortOrder by remember { mutableStateOf(ProjectSort.RECENT) }

    val availableTypes = remember(projects, projectTypes) {
        projects.mapNotNull { projectTypes[it.id] }
            .filter { it != ProjectType.EMPTY && it != ProjectType.GENERAL }
            .distinct()
    }

    val filtered = remember(projects, searchQuery, dateFilter, typeFilter, sortOrder, projectTypes) {
        val now = System.currentTimeMillis()
        val startOfToday = startOfDayMillis(now)
        val sevenDaysAgo = now - 7L * 24L * 60L * 60L * 1000L

        val base = projects.filter { proj ->
            val matchesQuery = searchQuery.isBlank() || matchesProjectQuery(proj, searchQuery, projectTypes[proj.id])
            val matchesDate = when (dateFilter) {
                DateFilter.ALL -> true
                DateFilter.TODAY -> proj.lastUsedAt >= startOfToday
                DateFilter.WEEK -> proj.lastUsedAt >= sevenDaysAgo
            }
            val matchesType = typeFilter == null || projectTypes[proj.id] == typeFilter
            matchesQuery && matchesDate && matchesType
        }
        when (sortOrder) {
            ProjectSort.RECENT -> base.sortedByDescending { it.lastUsedAt }
            ProjectSort.NAME -> base.sortedBy { it.name.lowercase() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("Project Folders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${filtered.size} of ${projects.size} ${if (projects.size == 1) "project" else "projects"} · tap a folder to browse",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCreateSandbox, modifier = Modifier.size(40.dp).testTag("workspace_new_project")) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New project folder", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onAttachFolder, modifier = Modifier.size(40.dp).testTag("workspace_attach_folder")) {
                    Icon(Icons.Default.FolderOpen, contentDescription = "Attach real folder", modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(40.dp).testTag("workspace_refresh")) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh workspace", modifier = Modifier.size(20.dp))
                }
            }
        }

        // Always-available search bar filtering by project name or last modified date
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    "Search by name or date (e.g. Nov 26, Today)…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .testTag("workspace_project_search")
        )

        // Quick date & type filter + sort strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)),
                modifier = Modifier
                    .clickable {
                        sortOrder = if (sortOrder == ProjectSort.RECENT) ProjectSort.NAME else ProjectSort.RECENT
                    }
                    .testTag("workspace_sort_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Sort, contentDescription = "Sort projects", modifier = Modifier.size(14.dp))
                    Text(sortOrder.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                }
            }

            DateFilter.entries.forEach { df ->
                val selected = dateFilter == df
                FilterChip(
                    selected = selected,
                    onClick = { dateFilter = df },
                    label = { Text(df.label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            availableTypes.forEach { pt ->
                val selected = typeFilter == pt
                FilterChip(
                    selected = selected,
                    onClick = { typeFilter = if (selected) null else pt },
                    label = { Text(pt.label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        if (projects.isEmpty()) "No projects yet" else "No matching projects",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (projects.isEmpty()) "Create a sandbox project or attach a folder on your device."
                        else "Try a different name, date (e.g. Today, Nov 26), or clear your filters.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { project ->
                    ProjectFolderCard(
                        project = project,
                        projectType = projectTypes[project.id] ?: ProjectType.GENERAL,
                        isActive = project.id == activeProjectId,
                        stats = summaries[project.id],
                        onOpen = { onOpenProject(project) },
                        onActivate = { onActivateProject(project) },
                        onZip = { onZipProject(project) },
                        onRename = { onRenameProject(project) },
                        onDelete = { onDeleteProject(project) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectFolderCard(
    project: Project,
    projectType: ProjectType,
    isActive: Boolean,
    stats: WorkspaceStats?,
    onOpen: () -> Unit,
    onActivate: () -> Unit,
    onZip: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isAttached = project.source is ProjectSource.AttachedFolder

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.50f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("project_folder_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProjectTypeIconBadge(
                projectType = projectType,
                isAttachedFolder = isAttached,
                isActive = isActive
            )

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isActive) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Active",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Type + storage indicator row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProjectTypePill(projectType = projectType)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = if (isAttached) "Device" else "Sandbox",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                val metaText = buildString {
                    if (stats != null) {
                        append("${stats.fileCount} ${if (stats.fileCount == 1) "file" else "files"}")
                        if (stats.directoryCount > 0) {
                            append(" · ${stats.directoryCount} ${if (stats.directoryCount == 1) "folder" else "folders"}")
                        }
                        if (stats.bytes > 0L) {
                            append(" · ${formatBytes(stats.bytes)}")
                        }
                    } else {
                        append(if (isAttached) "Attached folder" else "Sandbox")
                    }
                    append(" · ${formatModifiedLabel(project.lastUsedAt)}")
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Project options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Open folder") },
                        leadingIcon = { Icon(Icons.Default.FolderOpen, null) },
                        onClick = { menuOpen = false; onOpen() }
                    )
                    if (!isActive) {
                        DropdownMenuItem(
                            text = { Text("Set active for Chat") },
                            leadingIcon = { Icon(Icons.Default.CheckCircle, null) },
                            onClick = { menuOpen = false; onActivate() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Export ZIP") },
                        leadingIcon = { Icon(Icons.Default.FolderZip, null) },
                        onClick = { menuOpen = false; onZip() }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkspaceProjectBrowser(
    project: Project,
    projectType: ProjectType,
    isActive: Boolean,
    rootTree: FileNode,
    currentFolderPath: String,
    highlightedPath: String?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onExitToProjects: () -> Unit,
    onNavigateFolder: (String) -> Unit,
    onActivateProject: () -> Unit,
    onRefresh: () -> Unit,
    onZip: () -> Unit,
    onCreateFile: () -> Unit,
    onOpenFile: (FileNode) -> Unit,
    onRenameNode: (FileNode) -> Unit,
    onDeleteNode: (FileNode) -> Unit
) {
    val currentFolderNode = remember(rootTree, currentFolderPath) {
        findFolderNode(rootTree, currentFolderPath) ?: rootTree
    }

    // Either show search matches across the whole project, or ONLY the current folder's immediate contents
    val visibleItems = remember(rootTree, currentFolderNode, searchQuery) {
        if (searchQuery.isBlank()) {
            currentFolderNode.children
        } else {
            collectMatchingNodes(rootTree, searchQuery)
        }
    }

    val segments = remember(currentFolderPath) {
        if (currentFolderPath.isBlank()) emptyList() else currentFolderPath.split('/').filter { it.isNotBlank() }
    }

    Column(Modifier.fillMaxSize()) {
        // Project header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onNavigateUp, modifier = Modifier.size(40.dp).testTag("workspace_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }

            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    ProjectTypePill(projectType = projectType)
                    if (!isActive) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.clickable(onClick = onActivateProject)
                        ) {
                            Text(
                                text = "Use in Chat",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${currentFolderNode.children.size} items in this folder",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onCreateFile, modifier = Modifier.size(38.dp).testTag("workspace_new_file")) {
                Icon(Icons.Default.NoteAdd, contentDescription = "New file", modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onZip, modifier = Modifier.size(38.dp).testTag("workspace_zip_project")) {
                Icon(Icons.Default.FolderZip, contentDescription = "Export ZIP", modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(19.dp))
            }
        }

        // Breadcrumbs row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            BreadcrumbPill(label = "Projects", isCurrent = false, onClick = onExitToProjects)
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            BreadcrumbPill(
                label = project.name,
                isCurrent = segments.isEmpty(),
                onClick = { onNavigateFolder("") }
            )
            segments.forEachIndexed { idx, segment ->
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                val pathUpToHere = segments.subList(0, idx + 1).joinToString("/")
                BreadcrumbPill(
                    label = segment,
                    isCurrent = idx == segments.lastIndex,
                    onClick = { onNavigateFolder(pathUpToHere) }
                )
            }
        }

        // Search inside project
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search files in ${project.name}…") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        if (visibleItems.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        if (searchQuery.isNotBlank()) "No matching files" else "This folder is empty",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (searchQuery.isNotBlank()) "Try a different filename or path."
                        else "Ask the agent to write files, run Organize, or tap + to add a file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(visibleItems, key = { it.path }) { node ->
                    FolderEntryRow(
                        node = node,
                        showRelativePath = searchQuery.isNotBlank(),
                        isHighlighted = node.path == highlightedPath,
                        onClick = {
                            if (node.isDirectory) {
                                onSearchChange("")
                                onNavigateFolder(node.path)
                            } else {
                                onOpenFile(node)
                            }
                        },
                        onRename = { onRenameNode(node) },
                        onDelete = { onDeleteNode(node) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BreadcrumbPill(label: String, isCurrent: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(enabled = !isCurrent, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFamily,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun FolderEntryRow(
    node: FileNode,
    showRelativePath: Boolean,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surface,
        animationSpec = tween(500),
        label = "entry_bg"
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (isHighlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val (entryIcon, entryTint) = if (node.isDirectory) {
                Icons.Default.Folder to MaterialTheme.colorScheme.secondary
            } else {
                fileIconAndTint(node.name, MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (node.isDirectory) MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                else entryTint.copy(alpha = 0.13f)
            ) {
                Icon(
                    imageVector = entryIcon,
                    contentDescription = null,
                    tint = entryTint,
                    modifier = Modifier.padding(7.dp).size(18.dp)
                )
            }

            Column(Modifier.weight(1f)) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (node.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = when {
                    showRelativePath -> node.path
                    node.isDirectory -> "${node.children.size} ${if (node.children.size == 1) "item" else "items"}"
                    else -> formatBytes(node.sizeBytes)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = if (showRelativePath) MonoFamily else MaterialTheme.typography.labelSmall.fontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (node.isDirectory) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open folder",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!node.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("View code") },
                            leadingIcon = { Icon(Icons.Default.InsertDriveFile, null) },
                            onClick = { menuOpen = false; onClick() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

private fun findFolderNode(root: FileNode, path: String): FileNode? {
    if (path.isBlank()) return root
    val parts = path.split('/').filter { it.isNotBlank() }
    var current: FileNode = root
    for (part in parts) {
        current = current.children.find { it.isDirectory && it.name == part } ?: return null
    }
    return current
}

private fun collectMatchingNodes(root: FileNode, query: String): List<FileNode> {
    val results = mutableListOf<FileNode>()
    fun walk(node: FileNode) {
        for (child in node.children) {
            if (child.name.contains(query, ignoreCase = true) || child.path.contains(query, ignoreCase = true)) {
                results.add(child)
            }
            if (child.isDirectory) walk(child)
        }
    }
    walk(root)
    return results.sortedWith(compareBy({ !it.isDirectory }, { it.path.lowercase() }))
}

private fun fileIconAndTint(name: String, defaultTint: Color): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color> {
    return when (name.substringAfterLast('.', "").lowercase()) {
        "kt", "kts" -> Icons.Default.Code to Color(0xFFA855F7)
        "java" -> Icons.Default.Code to Color(0xFFF97316)
        "html", "htm", "css", "scss", "js", "jsx", "ts", "tsx", "vue", "svelte" -> Icons.Default.Language to Color(0xFF10B981)
        "json", "xml", "yaml", "yml", "toml" -> Icons.Default.DataObject to AccentAmber
        "md", "txt" -> Icons.Default.Description to Color(0xFF38BDF8)
        "py" -> Icons.Default.Code to AccentAmber
        else -> Icons.Default.InsertDriveFile to defaultTint
    }
}

private fun matchesProjectQuery(project: Project, query: String, type: ProjectType?): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    if (project.name.contains(q, ignoreCase = true)) return true
    if (type != null && type.label.contains(q, ignoreCase = true)) return true

    val now = System.currentTimeMillis()
    val startToday = startOfDayMillis(now)
    val startYesterday = startToday - 24L * 60L * 60L * 1000L
    if (project.lastUsedAt >= startToday && "today".contains(q, ignoreCase = true)) return true
    if (project.lastUsedAt in startYesterday until startToday && "yesterday".contains(q, ignoreCase = true)) return true

    val date = Date(project.lastUsedAt)
    val medium = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(date)
    if (medium.contains(q, ignoreCase = true)) return true
    val isoAndCompact = SimpleDateFormat("yyyy-MM-dd MMM d MM/dd", Locale.US).format(date)
    return isoAndCompact.contains(q, ignoreCase = true)
}

private fun startOfDayMillis(now: Long): Long = Calendar.getInstance().apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun formatModifiedLabel(millis: Long): String {
    val startToday = startOfDayMillis(System.currentTimeMillis())
    val startYesterday = startToday - 24L * 60L * 60L * 1000L
    return when {
        millis >= startToday -> "Today · ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))}"
        millis >= startYesterday -> "Yesterday"
        else -> formatShortDate(millis)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun formatShortDate(millis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
