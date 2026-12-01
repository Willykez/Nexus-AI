package com.nexusforge.app

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import com.nexusforge.app.data.AppTab
import com.nexusforge.app.data.SettingsStore
import com.nexusforge.app.data.ThemeMode
import com.nexusforge.app.ui.components.FileTreeBottomSheet
import com.nexusforge.app.ui.components.HistorySidebarContent
import com.nexusforge.app.ui.components.ProjectPickerSheet
import com.nexusforge.app.ui.components.ProviderFormDialog
import com.nexusforge.app.ui.components.ProviderPickerSheet
import com.nexusforge.app.ui.screens.ChatScreen
import com.nexusforge.app.ui.screens.HistoryScreen
import com.nexusforge.app.ui.screens.OrganizerScreen
import com.nexusforge.app.ui.screens.SettingsScreen
import com.nexusforge.app.ui.screens.WorkspaceScreen
import com.nexusforge.app.ui.theme.NexusForgeTheme
import com.nexusforge.app.ui.theme.SuccessGreen
import com.nexusforge.app.viewmodel.AppViewModel
import kotlinx.coroutines.launch

/** Width, in dp, past which we treat the device as wide enough for a side-by-side layout. */
private const val WIDE_LAYOUT_BREAKPOINT_DP = 840

/** Two back-presses within this window on the Chat tab exits the app. */
private const val EXIT_CONFIRM_WINDOW_MS = 2000L

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsState()
            val useDarkTheme = when (state.settings?.themeMode ?: ThemeMode.SYSTEM) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDarkTheme
                controller.isAppearanceLightNavigationBars = !useDarkTheme
            }
            NexusForgeTheme(themeMode = state.settings?.themeMode ?: ThemeMode.SYSTEM) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NexusForgeApp(viewModel)
                }
            }
        }
    }
}

@Composable
private fun NexusForgeApp(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val isWide = LocalConfiguration.current.screenWidthDp >= WIDE_LAYOUT_BREAKPOINT_DP
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    LaunchedEffect(Unit) {
        viewModel.snackbar.collect { message -> if (message.isNotBlank()) snackbarHostState.showSnackbar(message) }
    }

    // Keep the drawer and the ViewModel's notion of "sidebar open" in sync in both directions —
    // a swipe-to-close or scrim tap changes drawerState directly without going through us.
    LaunchedEffect(state.showHistorySidebar) {
        if (state.showHistorySidebar) drawerState.open() else drawerState.close()
    }
    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.currentValue == DrawerValue.Closed && state.showHistorySidebar) viewModel.dismissHistorySidebar()
    }

    // Back priority, most-specific first: close the drawer, then leave a non-Chat tab, then
    // require a confirming second press to actually exit from Chat.
    if (drawerState.isOpen) {
        BackHandler { scope.launch { drawerState.close() } }
    } else if (state.currentTab != AppTab.CHAT) {
        BackHandler { viewModel.selectTab(AppTab.CHAT) }
    } else {
        var lastBackPressAt by remember { mutableLongStateOf(0L) }
        val activity = context as? Activity
        BackHandler {
            val now = System.currentTimeMillis()
            if (now - lastBackPressAt < EXIT_CONFIRM_WINDOW_MS) {
                activity?.finish()
            } else {
                lastBackPressAt = now
                scope.launch { snackbarHostState.showSnackbar("Press back again to exit") }
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Attached folder"
            viewModel.attachFolderAsProject(uri, name)
        }
    }

    val tabs = listOf(
        AppTab.CHAT to Icons.Default.Chat,
        AppTab.WORKSPACE to Icons.Default.Folder,
        AppTab.ORGANIZER to Icons.Default.MergeType,
        AppTab.HISTORY to Icons.Default.History,
        AppTab.SETTINGS to Icons.Default.Settings
    )

    val activeProfile = state.activeProviderProfile
    val providerStatusLabel = activeProfile?.let { "${it.name} · ${it.model}" } ?: "No provider configured"
    val isProviderReady = activeProfile != null && (activeProfile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(activeProfile.baseUrl))

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            HistorySidebarContent(
                sessions = state.sessionSummaries,
                activeSessionId = state.sessionId,
                providerStatusLabel = providerStatusLabel,
                isProviderReady = isProviderReady,
                onNewChat = { viewModel.newChat(); viewModel.selectTab(AppTab.CHAT); scope.launch { drawerState.close() } },
                onOpenSession = { id -> viewModel.loadSession(id); scope.launch { drawerState.close() } },
                onDeleteSession = viewModel::deleteSession,
                onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS); scope.launch { drawerState.close() } }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier.imePadding(), // keeps the chat input bar (and message list) above the keyboard
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        actionColor = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Terminal,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(5.dp).size(16.dp)
                                    )
                                }
                                Text(
                                    text = "Nexus Forge",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                AnimatedVisibility(
                                    visible = state.isAgentRunning || state.organizerRunning,
                                    enter = scaleIn(tween(180)) + fadeIn(tween(180)),
                                    exit = scaleOut(tween(140)) + fadeOut(tween(140))
                                ) {
                                    val pulse = rememberInfiniteTransition(label = "topbar_pulse")
                                    val dotAlpha by pulse.animateFloat(
                                        initialValue = 0.35f,
                                        targetValue = 1f,
                                        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
                                        label = "topbar_dot"
                                    )
                                    Surface(
                                        color = SuccessGreen.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(20.dp),
                                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Surface(
                                                color = SuccessGreen.copy(alpha = dotAlpha),
                                                shape = CircleShape,
                                                modifier = Modifier.size(6.dp)
                                            ) {}
                                            Text(
                                                text = "Live",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = SuccessGreen
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Chat history")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.background
                        ),
                        actions = {
                            state.activeProject?.let { proj ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .padding(end = if (state.currentTab == AppTab.CHAT) 2.dp else 10.dp)
                                        .clickable(onClick = viewModel::openProjectPicker)
                                ) {
                                    Text(
                                        text = proj.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (state.currentTab == AppTab.CHAT) {
                                IconButton(onClick = { viewModel.newChat() }) {
                                    Icon(Icons.Default.Add, contentDescription = "New chat")
                                }
                            }
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                }
            },
            bottomBar = {
                if (!isWide) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                            tabs.forEach { (tab, icon) ->
                                NavigationBarItem(
                                    selected = state.currentTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Row(Modifier.padding(padding).fillMaxSize()) {
                if (isWide) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.background) {
                        tabs.forEach { (tab, icon) ->
                            NavigationRailItem(
                                selected = state.currentTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }

                if (isWide && state.currentTab == AppTab.CHAT) {
                    Row(Modifier.fillMaxSize()) {
                        Row(Modifier.weight(0.58f)) {
                            ChatScreen(
                                state = state,
                                onSend = viewModel::sendMessage,
                                onStop = viewModel::stopAgent,
                                onRetryTurn = viewModel::retryTurn,
                                onContinueTurn = viewModel::continueInterruptedTurn,
                                onReadWorkspaceFile = viewModel::readFileContent,
                                onOpenWorkspace = {
                                    state.activeProject?.id?.let(viewModel::openWorkspaceProject)
                                    viewModel.selectTab(AppTab.WORKSPACE)
                                },
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onOpenProviderPicker = viewModel::openProviderPicker,
                                onSelectModel = viewModel::selectModelForActiveProvider,
                                onToggleDeepThink = viewModel::setDeepThinkEnabled,
                                onOpenFileTree = viewModel::openFileTreeSheet
                            )
                        }
                        Row(Modifier.weight(0.42f)) {
                            WorkspaceScreen(
                                state = state,
                                onRefresh = viewModel::refreshWorkspace,
                                onOpenProject = viewModel::openWorkspaceProject,
                                onNavigateFolder = viewModel::navigateWorkspaceFolder,
                                onExitProject = viewModel::exitWorkspaceProject,
                                onActivateProject = { project -> viewModel.selectProject(project) },
                                onCreateSandboxProject = viewModel::createSandboxProject,
                                onAttachFolder = { folderPicker.launch(null) },
                                onRenameProject = viewModel::renameProject,
                                onDeleteProject = viewModel::deleteProject,
                                onCreateFile = { projectId, path -> viewModel.createFileInProject(projectId, path) },
                                onReadProjectFile = viewModel::readProjectFile,
                                onRenameItem = viewModel::renameInProject,
                                onDeleteItem = viewModel::deleteInProject,
                                onZipProject = viewModel::zipProjectById
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = state.currentTab,
                        transitionSpec = {
                            (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 32 }) togetherWith
                                fadeOut(tween(140))
                        },
                        label = "main_tab_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { activeTab ->
                        when (activeTab) {
                            AppTab.CHAT -> ChatScreen(
                                state = state,
                                onSend = viewModel::sendMessage,
                                onStop = viewModel::stopAgent,
                                onRetryTurn = viewModel::retryTurn,
                                onContinueTurn = viewModel::continueInterruptedTurn,
                                onReadWorkspaceFile = viewModel::readFileContent,
                                onOpenWorkspace = {
                                    state.activeProject?.id?.let(viewModel::openWorkspaceProject)
                                    viewModel.selectTab(AppTab.WORKSPACE)
                                },
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onOpenProviderPicker = viewModel::openProviderPicker,
                                onSelectModel = viewModel::selectModelForActiveProvider,
                                onToggleDeepThink = viewModel::setDeepThinkEnabled,
                                onOpenFileTree = viewModel::openFileTreeSheet
                            )
                            AppTab.WORKSPACE -> WorkspaceScreen(
                                state = state,
                                onRefresh = viewModel::refreshWorkspace,
                                onOpenProject = viewModel::openWorkspaceProject,
                                onNavigateFolder = viewModel::navigateWorkspaceFolder,
                                onExitProject = viewModel::exitWorkspaceProject,
                                onActivateProject = { project -> viewModel.selectProject(project) },
                                onCreateSandboxProject = viewModel::createSandboxProject,
                                onAttachFolder = { folderPicker.launch(null) },
                                onRenameProject = viewModel::renameProject,
                                onDeleteProject = viewModel::deleteProject,
                                onCreateFile = { projectId, path -> viewModel.createFileInProject(projectId, path) },
                                onReadProjectFile = viewModel::readProjectFile,
                                onRenameItem = viewModel::renameInProject,
                                onDeleteItem = viewModel::deleteInProject,
                                onZipProject = viewModel::zipProjectById
                            )
                            AppTab.ORGANIZER -> OrganizerScreen(
                                state = state,
                                onSelectMode = viewModel::setOrganizerMode,
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onOpenProviderPicker = viewModel::openProviderPicker,
                                onReorganizeProject = viewModel::reorganizeProject,
                                onOrganizeDump = viewModel::organizeDump,
                                onStop = viewModel::stopOrganizer,
                                onClear = viewModel::clearOrganizer,
                                onViewProjectInWorkspace = {
                                    state.activeProject?.id?.let(viewModel::openWorkspaceProject)
                                    viewModel.selectTab(AppTab.WORKSPACE)
                                },
                                onReadWorkspaceFile = viewModel::readFileContent,
                                onRefreshHealth = viewModel::refreshActiveProjectHealth
                            )
                            AppTab.HISTORY -> HistoryScreen(
                                sessions = state.sessionSummaries, onOpen = viewModel::loadSession, onDelete = viewModel::deleteSession
                            )
                            AppTab.SETTINGS -> SettingsScreen(
                                settings = state.settings,
                                activeProject = state.activeProject,
                                providerProfiles = state.providerProfiles,
                                activeProviderProfileId = state.activeProviderProfile?.id,
                                onSaveCapabilities = viewModel::saveCapabilities,
                                onToggleDeepThink = viewModel::setDeepThinkEnabled,
                                onSaveGeneration = viewModel::saveGenerationParams,
                                onOpenProjectPicker = viewModel::openProjectPicker,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSelectProvider = viewModel::selectProviderProfile,
                                onSelectProviderAndModel = viewModel::selectProviderAndModel,
                                onAddModelsToProvider = viewModel::addModelsToProvider,
                                onRemoveModelFromProvider = viewModel::removeModelFromProvider,
                                onQuickAddPreset = { preset -> viewModel.requestAddProvider(preset) },
                                onAddProvider = { viewModel.requestAddProvider() },
                                onEditProvider = viewModel::requestEditProvider,
                                onDeleteProvider = viewModel::deleteProviderProfile
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showProjectPicker) {
        ProjectPickerSheet(
            projects = state.projects,
            activeProjectId = state.activeProject?.id,
            projectSummaries = state.projectSummaries,
            projectTypes = state.projectTypes,
            onSelect = { project -> viewModel.selectProject(project) },
            onCreateSandbox = viewModel::createSandboxProject,
            onAttachFolder = { folderPicker.launch(null) },
            onRename = viewModel::renameProject,
            onDelete = viewModel::deleteProject,
            onDismiss = viewModel::dismissProjectPicker
        )
    }

    if (state.showProviderPicker) {
        ProviderPickerSheet(
            profiles = state.providerProfiles,
            activeProfileId = state.activeProviderProfile?.id,
            onSelect = { profile -> viewModel.selectProviderProfile(profile) },
            onSelectModel = viewModel::selectProviderAndModel,
            onAddModel = viewModel::addModelsToProvider,
            onAddRequested = { viewModel.requestAddProvider() },
            onEditRequested = viewModel::requestEditProvider,
            onDelete = viewModel::deleteProviderProfile,
            onDismiss = viewModel::dismissProviderPicker
        )
    }

    if (state.showProviderForm) {
        ProviderFormDialog(
            editing = state.providerFormEditing,
            initialPreset = state.providerFormPreset,
            onFetchModels = viewModel::fetchModelsForEndpoint,
            onDismiss = viewModel::dismissProviderForm,
            onSave = { name, baseUrl, apiKey, model, models ->
                viewModel.saveProviderProfile(name, baseUrl, apiKey, model, models)
            }
        )
    }

    if (state.showFileTreeSheet) {
        FileTreeBottomSheet(
            root = state.fileTree,
            onReadFile = { path -> viewModel.readFileContent(path) },
            onDismiss = viewModel::dismissFileTreeSheet
        )
    }
}
