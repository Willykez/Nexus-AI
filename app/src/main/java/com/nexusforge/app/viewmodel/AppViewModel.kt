package com.nexusforge.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexusforge.app.data.AiClient
import com.nexusforge.app.data.AppSettings
import com.nexusforge.app.data.AppTab
import com.nexusforge.app.data.CapabilityFlags
import com.nexusforge.app.data.ChatMessage
import com.nexusforge.app.data.ChatRequest
import com.nexusforge.app.data.ChatResponseChunk
import com.nexusforge.app.data.ChunkToolCall
import com.nexusforge.app.data.FileNode
import com.nexusforge.app.data.FunctionCall
import com.nexusforge.app.data.Project
import com.nexusforge.app.data.ProjectSource
import com.nexusforge.app.data.ProjectStore
import com.nexusforge.app.data.ProviderPreset
import com.nexusforge.app.data.ProviderProfile
import com.nexusforge.app.data.ProviderProfileStore
import com.nexusforge.app.data.SettingsStore
import com.nexusforge.app.data.ThemeMode
import com.nexusforge.app.data.ToolCall
import com.nexusforge.app.data.ToolChip
import com.nexusforge.app.data.ToolRegistry
import com.nexusforge.app.data.ToolStatus
import com.nexusforge.app.data.UiChatMessage
import com.nexusforge.app.data.WorkspaceStats
import com.nexusforge.app.data.history.ChatHistoryStore
import com.nexusforge.app.data.history.ChatSession
import com.nexusforge.app.data.history.ChatSessionSummary
import com.nexusforge.app.data.history.PersistedMessage
import com.nexusforge.app.data.history.PersistedToolChip
import com.nexusforge.app.data.organizer.LogLine
import com.nexusforge.app.data.organizer.ProjectDumpEngine
import com.nexusforge.app.data.organizer.ProjectReorganizerEngine
import com.nexusforge.app.data.workspace.ProjectHealthAnalyzer
import com.nexusforge.app.data.workspace.ProjectHealthSummary
import com.nexusforge.app.data.workspace.ProjectTemplate
import com.nexusforge.app.data.workspace.ProjectType
import com.nexusforge.app.data.workspace.RealFolderWorkspaceEngine
import com.nexusforge.app.data.workspace.SandboxWorkspaceEngine
import com.nexusforge.app.data.workspace.WorkspaceEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.json.JSONObject
import java.io.File
import java.util.UUID

// A real multi-file build can easily need more than a handful of tool calls (list, then write
// each file, then maybe a zip) — 8 was cutting off legitimate work partway through and forcing
// the user to say "continue". This is a safety ceiling against a genuinely stuck loop, not a
// budget for normal work, so it can afford to be generous.
private const val MAX_AGENT_ROUNDS = 25
private const val MAX_STREAM_ATTEMPTS = 3

data class AppUiState(
    val settingsLoaded: Boolean = false,
    val settings: AppSettings? = null,
    val currentTab: AppTab = AppTab.CHAT,

    // project
    val activeProject: Project? = null,
    val projects: List<Project> = emptyList(),
    val showProjectPicker: Boolean = false,

    // provider profiles — see "Additional fix" thread: fully-saved credentials, switch by name
    val activeProviderProfile: ProviderProfile? = null,
    val providerProfiles: List<ProviderProfile> = emptyList(),
    val showProviderPicker: Boolean = false,
    val providerFormEditing: ProviderProfile? = null,
    val providerFormPreset: ProviderPreset? = null,
    val showProviderForm: Boolean = false,

    // chat
    val sessionId: String = UUID.randomUUID().toString(),
    val messages: List<UiChatMessage> = emptyList(),
    val isAgentRunning: Boolean = false,
    val agentStep: Int = 0,
    val agentMaxSteps: Int = MAX_AGENT_ROUNDS,
    val agentFilesTouched: Int = 0,
    val agentStartedAtMs: Long = 0L,
    val statusLabel: String = "Idle",
    val error: String? = null,

    // workspace (supports both multi-project root folders and inside-project browsing)
    val fileTree: FileNode = FileNode("", "project", true, 0),
    val projectFilePaths: List<String> = emptyList(), // flattened, for @ mentions
    val highlightedPath: String? = null,
    val selectedFile: String? = null,
    val selectedFileContent: String = "",
    val workspaceStats: WorkspaceStats? = null,
    val projectSummaries: Map<String, WorkspaceStats> = emptyMap(),
    val projectTypes: Map<String, ProjectType> = emptyMap(),
    val activeProjectHealth: ProjectHealthSummary? = null,
    val isAnalyzingHealth: Boolean = false,
    val inspectedProjectId: String? = null,
    val inspectedProjectTree: FileNode? = null,
    val inspectedFolderPath: String = "",
    val lastExportedZip: String? = null,
    val showFileTreeSheet: Boolean = false,

    // history
    val sessionSummaries: List<ChatSessionSummary> = emptyList(),
    val showHistorySidebar: Boolean = false,

    // organizer
    val organizerMode: OrganizerMode = OrganizerMode.REORGANIZE,
    val organizerLog: List<LogLine> = emptyList(),
    val organizerRunning: Boolean = false,
    val organizerPhase: OrganizerPhase = OrganizerPhase.IDLE,
    val organizerThinkingChars: Int = 0,
    val organizerResultSummary: String? = null,
    val organizerStatusLabel: String = "Idle",
    val organizerMessages: List<UiChatMessage> = emptyList(),
    val organizerDumpChips: List<ToolChip> = emptyList(),
    val organizerStats: OrganizerStats = OrganizerStats()
)

enum class OrganizerPhase { IDLE, THINKING, WRITING, DONE, FAILED }
enum class OrganizerMode { REORGANIZE, IMPORT_DUMP }

data class OrganizerStats(
    val filesRead: Int = 0,
    val filesWritten: Int = 0,
    val filesMoved: Int = 0,
    val filesDeleted: Int = 0
)

private fun flattenFiles(node: FileNode, acc: MutableList<String> = mutableListOf()): List<String> {
    if (!node.isDirectory && node.path.isNotBlank()) acc.add(node.path)
    node.children.forEach { flattenFiles(it, acc) }
    return acc
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val historyStore = ChatHistoryStore(application)
    private val projectStore = ProjectStore(application)
    private val providerProfileStore = ProviderProfileStore(application)
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    private var workspaceEngine: WorkspaceEngine? = null
    private var apiMessages = mutableListOf<ChatMessage>()
    private var agentJob: Job? = null
    private var organizerJob: Job? = null

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { settings ->
                _state.update { it.copy(settingsLoaded = true, settings = settings) }
            }
        }
        viewModelScope.launch { initializeActiveProject() }
        viewModelScope.launch { initializeActiveProvider() }
        refreshSessions()
    }

    private suspend fun initializeActiveProject() {
        val projects = projectStore.list()
        _state.update { it.copy(projects = projects) }
        if (projects.isEmpty()) {
            val created = projectStore.createSandbox("My Sandbox")
            selectProject(created)
            return
        }
        // Wait one tick for settingsFlow's first emission so lastActiveProjectId is available.
        val lastId = _state.value.settings?.lastActiveProjectId
        val target = projects.find { it.id == lastId } ?: projects.first()
        selectProject(target, persist = false)
    }

    private suspend fun initializeActiveProvider() {
        val profiles = providerProfileStore.list()
        _state.update { it.copy(providerProfiles = profiles) }
        if (profiles.isEmpty()) return // no default auto-created — nothing to guess a key for
        val lastId = _state.value.settings?.lastActiveProviderProfileId
        val target = profiles.find { it.id == lastId } ?: profiles.first()
        _state.update { it.copy(activeProviderProfile = target) }
    }

    private fun engineFor(source: ProjectSource): WorkspaceEngine = when (source) {
        is ProjectSource.Sandbox -> SandboxWorkspaceEngine(getApplication(), source.projectId)
        is ProjectSource.AttachedFolder -> RealFolderWorkspaceEngine(getApplication(), Uri.parse(source.treeUri), source.displayName)
    }

    // ---------- Navigation ----------

    fun selectTab(tab: AppTab) = _state.update { it.copy(currentTab = tab) }

    fun openHistorySidebar() = _state.update { it.copy(showHistorySidebar = true) }
    fun dismissHistorySidebar() = _state.update { it.copy(showHistorySidebar = false) }

    fun openFileTreeSheet() = _state.update { it.copy(showFileTreeSheet = true) }
    fun dismissFileTreeSheet() = _state.update { it.copy(showFileTreeSheet = false) }

    // ---------- Projects ----------

    fun openProjectPicker() {
        viewModelScope.launch { _state.update { it.copy(projects = projectStore.list(), showProjectPicker = true) } }
    }

    fun dismissProjectPicker() = _state.update { it.copy(showProjectPicker = false) }

    fun selectProject(project: Project, persist: Boolean = true) {
        workspaceEngine = engineFor(project.source)
        _state.update {
            it.copy(
                activeProject = project, showProjectPicker = false,
                selectedFile = null, selectedFileContent = "", highlightedPath = null
            )
        }
        refreshWorkspace()
        if (persist) {
            viewModelScope.launch {
                settingsStore.saveLastActiveProject(project.id)
                projectStore.touch(project.id)
                _state.update { it.copy(projects = projectStore.list()) }
            }
        }
    }

    fun createSandboxProject(name: String, template: ProjectTemplate = ProjectTemplate.EMPTY) {
        viewModelScope.launch {
            val project = projectStore.createSandbox(name)
            val files = template.scaffoldFiles(project.name)
            if (files.isNotEmpty()) {
                val engine = engineFor(project.source)
                for ((path, content) in files) {
                    runCatching { engine.writeFile(path, content) }
                }
            }
            val projects = projectStore.list()
            _state.update { it.copy(projects = projects) }
            selectProject(project)
            if (files.isNotEmpty()) {
                _snackbar.emit("Created \"${project.name}\" with ${files.size} ${template.label} files")
            }
        }
    }

    fun attachFolderAsProject(treeUri: Uri, displayName: String) {
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            val project = projectStore.attachFolder(treeUri.toString(), displayName)
            val projects = projectStore.list()
            _state.update { it.copy(projects = projects) }
            selectProject(project)
            _snackbar.emit("Attached folder: $displayName")
        }
    }

    fun renameProject(project: Project, newName: String) {
        viewModelScope.launch {
            projectStore.rename(project.id, newName)
            val projects = projectStore.list()
            _state.update { it.copy(projects = projects) }
            if (_state.value.activeProject?.id == project.id) {
                _state.update { it.copy(activeProject = projects.find { p -> p.id == project.id }) }
            }
            refreshAllProjectSummaries()
        }
    }

    fun deleteProject(project: Project) {
        viewModelScope.launch {
            projectStore.delete(project.id)
            val projects = projectStore.list()
            _state.update {
                it.copy(
                    projects = projects,
                    inspectedProjectId = if (it.inspectedProjectId == project.id) null else it.inspectedProjectId,
                    inspectedProjectTree = if (it.inspectedProjectId == project.id) null else it.inspectedProjectTree,
                    inspectedFolderPath = if (it.inspectedProjectId == project.id) "" else it.inspectedFolderPath
                )
            }
            if (_state.value.activeProject?.id == project.id) {
                val replacement = projects.firstOrNull() ?: projectStore.createSandbox("My Sandbox")
                selectProject(replacement)
            } else {
                refreshAllProjectSummaries()
            }
            _snackbar.emit("Deleted \"${project.name}\"")
        }
    }

    // ---------- Provider profiles ----------

    fun openProviderPicker() {
        viewModelScope.launch { _state.update { it.copy(providerProfiles = providerProfileStore.list(), showProviderPicker = true) } }
    }

    fun dismissProviderPicker() = _state.update { it.copy(showProviderPicker = false) }

    fun selectProviderProfile(profile: ProviderProfile) {
        _state.update { it.copy(activeProviderProfile = profile, showProviderPicker = false) }
        viewModelScope.launch {
            settingsStore.saveLastActiveProviderProfile(profile.id)
            providerProfileStore.touch(profile.id)
            _state.update { it.copy(providerProfiles = providerProfileStore.list()) }
        }
    }

    fun selectModelForActiveProvider(model: String) {
        val active = _state.value.activeProviderProfile ?: return
        val cleaned = model.trim()
        if (cleaned.isBlank()) return
        viewModelScope.launch {
            val updated = providerProfileStore.setActiveModel(active.id, cleaned) ?: return@launch
            val profiles = providerProfileStore.list()
            _state.update {
                it.copy(
                    providerProfiles = profiles,
                    activeProviderProfile = profiles.find { p -> p.id == updated.id } ?: updated,
                    showProviderPicker = false
                )
            }
            _snackbar.emit("Model switched to $cleaned")
        }
    }

    fun selectProviderAndModel(profile: ProviderProfile, model: String) {
        val cleaned = model.trim().ifBlank { profile.model }
        viewModelScope.launch {
            val updated = providerProfileStore.setActiveModel(profile.id, cleaned) ?: profile
            settingsStore.saveLastActiveProviderProfile(updated.id)
            val profiles = providerProfileStore.list()
            _state.update {
                it.copy(
                    providerProfiles = profiles,
                    activeProviderProfile = profiles.find { p -> p.id == updated.id } ?: updated,
                    showProviderPicker = false
                )
            }
        }
    }

    fun addModelsToProvider(profileId: String, rawModels: String) {
        val parsed = rawModels.split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (parsed.isEmpty()) return
        viewModelScope.launch {
            var updated: ProviderProfile? = null
            for (m in parsed) {
                updated = providerProfileStore.addModel(profileId, m)
            }
            val profiles = providerProfileStore.list()
            _state.update { current ->
                current.copy(
                    providerProfiles = profiles,
                    activeProviderProfile = if (current.activeProviderProfile?.id == profileId) {
                        profiles.find { p -> p.id == profileId } ?: updated
                    } else current.activeProviderProfile
                )
            }
            _snackbar.emit("Added ${parsed.size} ${if (parsed.size == 1) "model" else "models"}")
        }
    }

    fun removeModelFromProvider(profileId: String, model: String) {
        viewModelScope.launch {
            providerProfileStore.removeModel(profileId, model)
            val profiles = providerProfileStore.list()
            _state.update { current ->
                current.copy(
                    providerProfiles = profiles,
                    activeProviderProfile = if (current.activeProviderProfile?.id == profileId) {
                        profiles.find { p -> p.id == profileId }
                    } else current.activeProviderProfile
                )
            }
        }
    }

    suspend fun fetchModelsForEndpoint(baseUrl: String, apiKey: String, existingProfileId: String? = null): Result<Pair<List<String>, Long>> {
        val resolvedKey = if (apiKey.isBlank() && existingProfileId != null) {
            _state.value.providerProfiles.find { it.id == existingProfileId }?.apiKey.orEmpty()
        } else apiKey
        return AiClient.fetchModels(baseUrl, resolvedKey)
    }

    fun requestAddProvider(preset: ProviderPreset? = null) = _state.update {
        it.copy(providerFormEditing = null, providerFormPreset = preset, showProviderForm = true, showProviderPicker = false)
    }
    fun requestEditProvider(profile: ProviderProfile) = _state.update {
        it.copy(providerFormEditing = profile, providerFormPreset = null, showProviderForm = true, showProviderPicker = false)
    }
    fun dismissProviderForm() = _state.update { it.copy(showProviderForm = false, providerFormPreset = null) }

    fun saveProviderProfile(
        name: String,
        baseUrl: String,
        apiKey: String,
        model: String,
        models: List<String> = emptyList()
    ) {
        val normalizedModels = (listOf(model) + models).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val primaryModel = model.trim().ifBlank { normalizedModels.firstOrNull().orEmpty() }
        if (baseUrl.isBlank() || primaryModel.isBlank()) {
            viewModelScope.launch { _snackbar.emit("Base URL and at least one model are required") }
            return
        }
        val editing = _state.value.providerFormEditing
        viewModelScope.launch {
            if (editing != null) {
                providerProfileStore.update(editing.id, name, baseUrl, apiKey, primaryModel, normalizedModels)
            } else {
                val created = providerProfileStore.create(name, baseUrl, apiKey, primaryModel, normalizedModels)
                selectProviderProfile(created)
            }
            val profiles = providerProfileStore.list()
            _state.update {
                it.copy(
                    providerProfiles = profiles, showProviderForm = false,
                    activeProviderProfile = if (editing != null && it.activeProviderProfile?.id == editing.id)
                        profiles.find { p -> p.id == editing.id } else it.activeProviderProfile
                )
            }
            _snackbar.emit(if (editing != null) "Provider updated" else "Provider saved and activated")
        }
    }

    fun deleteProviderProfile(profile: ProviderProfile) {
        viewModelScope.launch {
            providerProfileStore.delete(profile.id)
            val profiles = providerProfileStore.list()
            _state.update {
                it.copy(
                    providerProfiles = profiles,
                    activeProviderProfile = if (it.activeProviderProfile?.id == profile.id) profiles.firstOrNull() else it.activeProviderProfile
                )
            }
            _snackbar.emit("Deleted \"${profile.name}\"")
        }
    }

    // ---------- Chat ----------

    /** Reads any @path mentions that match a real project file and folds their content into the
     *  outgoing prompt, so the model genuinely has the file rather than just seeing its name. */
    private suspend fun expandMentions(rawText: String, engine: WorkspaceEngine): String {
        val knownPaths = _state.value.projectFilePaths.toSet()
        if (knownPaths.isEmpty()) return rawText
        val mentioned = Regex("@([\\w\\-./]+)").findAll(rawText).map { it.groupValues[1] }.distinct()
            .filter { it in knownPaths }.toList()
        if (mentioned.isEmpty()) return rawText
        val attached = StringBuilder()
        for (path in mentioned) {
            val content = runCatching { engine.readFile(path) }.getOrNull() ?: continue
            attached.append("\n\n[Attached: $path]\n```\n$content\n```")
        }
        return if (attached.isEmpty()) rawText else rawText + attached
    }

    fun sendMessage(rawText: String) {
        val prompt = rawText.trim()
        if (prompt.isBlank() || _state.value.isAgentRunning) return
        val engine = workspaceEngine
        val project = _state.value.activeProject
        if (engine == null || project == null) {
            viewModelScope.launch { _snackbar.emit("Pick a project first.") }
            openProjectPicker()
            return
        }
        val providerProfile = _state.value.activeProviderProfile
        if (providerProfile == null) {
            viewModelScope.launch { _snackbar.emit("Add or pick a provider first.") }
            openProviderPicker()
            return
        }

        _state.update { it.copy(messages = it.messages + UiChatMessage(role = "user", text = prompt), error = null) }

        agentJob = viewModelScope.launch {
            val expandedPrompt = expandMentions(prompt, engine)
            if (apiMessages.isEmpty()) {
                val settings = _state.value.settings
                val snapshot = runCatching {
                    engine.listFilesAsText("").lineSequence().take(80).joinToString("\n")
                }.getOrNull()?.takeIf { it.isNotBlank() && it != "(empty)" }
                val baseSystem = ToolRegistry.systemPrompt(
                    flags = settings?.capabilities ?: CapabilityFlags(),
                    projectSource = project.source,
                    projectTreeSnapshot = snapshot
                )
                val fullSystem = if (settings?.deepThinkEnabled == true) {
                    "$baseSystem\n\nWhen tackling non-trivial tasks, reason carefully step by step inside <think>...</think> tags before giving your final answer or writing files."
                } else baseSystem
                apiMessages.add(ChatMessage(role = "system", content = fullSystem))
            }
            val turnContent = if (_state.value.settings?.deepThinkEnabled == true && apiMessages.size > 1) {
                "$expandedPrompt\n\n[Think step-by-step inside <think>...</think> before answering or calling tools.]"
            } else expandedPrompt
            apiMessages.add(ChatMessage(role = "user", content = turnContent))
            runAgentLoop(engine, providerProfile)
        }
    }

    fun stopAgent() {
        agentJob?.cancel()
        agentJob = null
        _state.update { current ->
            current.copy(
                isAgentRunning = false,
                statusLabel = "Stopped",
                messages = current.messages.map { msg ->
                    if (msg.isStreaming || msg.toolChips.any { it.status == ToolStatus.RUNNING }) {
                        msg.copy(
                            isStreaming = false,
                            toolChips = msg.toolChips.map { chip ->
                                if (chip.status == ToolStatus.RUNNING) {
                                    chip.copy(status = ToolStatus.ERROR, detail = "Stopped")
                                } else chip
                            }
                        )
                    } else msg
                }
            )
        }
    }

    fun continueInterruptedTurn(targetMessageId: String? = null) {
        if (_state.value.isAgentRunning) return
        val engine = workspaceEngine
        val project = _state.value.activeProject
        val providerProfile = _state.value.activeProviderProfile
        if (engine == null || project == null || providerProfile == null) {
            retryTurn(targetMessageId)
            return
        }
        val currentMessages = _state.value.messages
        val target = (targetMessageId?.let { id -> currentMessages.find { it.id == id } }
            ?: currentMessages.lastOrNull())
        if (target == null || target.role != "assistant") {
            retryTurn(targetMessageId)
            return
        }

        val partial = target.text.substringBefore("\n\n⚠").trim()
        _state.update { current ->
            current.copy(
                error = null,
                messages = current.messages.map { m ->
                    if (m.id == target.id) m.copy(text = partial, isError = false, isInterrupted = false) else m
                }
            )
        }

        agentJob = viewModelScope.launch {
            if (partial.isNotBlank() && apiMessages.lastOrNull()?.role != "assistant") {
                apiMessages.add(ChatMessage(role = "assistant", content = partial))
            }
            apiMessages.add(
                ChatMessage(
                    role = "user",
                    content = "Continue directly from where you paused — call the required tool or finish your response without repeating prior text."
                )
            )
            runAgentLoop(engine, providerProfile)
        }
    }

    fun retryTurn(targetMessageId: String? = null) {
        if (_state.value.isAgentRunning) return
        val engine = workspaceEngine
        val project = _state.value.activeProject
        if (engine == null || project == null) {
            viewModelScope.launch { _snackbar.emit("Pick a project first.") }
            openProjectPicker()
            return
        }
        val providerProfile = _state.value.activeProviderProfile
        if (providerProfile == null) {
            viewModelScope.launch { _snackbar.emit("Add or pick a provider first.") }
            openProviderPicker()
            return
        }

        val currentMessages = _state.value.messages
        if (currentMessages.isEmpty()) return

        val anchorIndex = if (targetMessageId != null) {
            currentMessages.indexOfFirst { it.id == targetMessageId }.takeIf { it >= 0 } ?: currentMessages.lastIndex
        } else {
            currentMessages.lastIndex
        }

        val userIndex = (anchorIndex downTo 0).firstOrNull { currentMessages[it].role == "user" } ?: return
        val userOrdinal = currentMessages.subList(0, userIndex + 1).count { it.role == "user" }

        val trimmedMessages = currentMessages.subList(0, userIndex + 1)
        _state.update { it.copy(messages = trimmedMessages, error = null) }

        agentJob = viewModelScope.launch {
            var seenUsers = 0
            var apiCutIndex = -1
            for (i in apiMessages.indices) {
                if (apiMessages[i].role == "user") {
                    seenUsers++
                    if (seenUsers == userOrdinal) {
                        apiCutIndex = i
                        break
                    }
                }
            }

            if (apiCutIndex >= 0) {
                apiMessages = apiMessages.subList(0, apiCutIndex + 1).toMutableList()
            } else {
                // Fallback if apiMessages was out of sync (e.g. legacy session)
                val settings = _state.value.settings
                val rebuilt = mutableListOf(
                    ChatMessage(
                        role = "system",
                        content = ToolRegistry.systemPrompt(
                            settings?.capabilities ?: CapabilityFlags(),
                            project.source
                        )
                    )
                )
                for (m in trimmedMessages) {
                    if (m.role == "user") {
                        rebuilt.add(ChatMessage(role = "user", content = expandMentions(m.text, engine)))
                    } else if (m.text.isNotBlank()) {
                        rebuilt.add(ChatMessage(role = "assistant", content = m.text))
                    }
                }
                apiMessages = rebuilt
            }

            runAgentLoop(engine, providerProfile)
        }
    }

    fun newChat() {
        persistCurrentSessionIfNeeded()
        apiMessages = mutableListOf()
        _state.update {
            it.copy(sessionId = UUID.randomUUID().toString(), messages = emptyList(), statusLabel = "Idle", error = null)
        }
    }

    fun loadSession(id: String) {
        viewModelScope.launch {
            val session = historyStore.loadSession(id) ?: run {
                _snackbar.emit("That conversation is no longer available.")
                return@launch
            }
            apiMessages = session.apiMessages.toMutableList()
            val restored = session.renderedMessages.map { pm ->
                val restoredChips = if (pm.toolChips.isNotEmpty()) {
                    pm.toolChips.map { ptc ->
                        val status = runCatching { ToolStatus.valueOf(ptc.status) }.getOrDefault(ToolStatus.DONE)
                        ToolChip(
                            toolName = ptc.toolName,
                            path = ptc.path,
                            status = status,
                            codePreview = ptc.codePreview,
                            lineCount = ptc.lineCount
                        )
                    }
                } else {
                    pm.toolSummaries.map { summary ->
                        val parts = summary.split(" ", limit = 2)
                        ToolChip(
                            toolName = parts.firstOrNull().orEmpty().ifBlank { summary },
                            path = parts.getOrNull(1),
                            status = ToolStatus.DONE
                        )
                    }
                }
                UiChatMessage(
                    role = pm.role,
                    text = pm.text,
                    reasoningText = pm.reasoningText,
                    isError = pm.isError,
                    isInterrupted = pm.isInterrupted,
                    toolChips = restoredChips,
                    modelLabel = pm.modelLabel ?: session.providerLabel.takeIf { it != "—" },
                    timestamp = pm.timestamp ?: session.updatedAt
                )
            }
            val project = session.projectId?.let { projectStore.get(it) }
            if (project != null && project.id != _state.value.activeProject?.id) {
                selectProject(project, persist = false)
            } else if (session.projectId != null && project == null) {
                _snackbar.emit("This conversation's original project is gone — staying on the current one.")
            }
            _state.update {
                it.copy(sessionId = session.id, messages = restored, currentTab = AppTab.CHAT, showHistorySidebar = false)
            }
        }
    }

    fun deleteSession(id: String) {
        viewModelScope.launch {
            historyStore.deleteSession(id)
            refreshSessions()
            if (_state.value.sessionId == id) newChat()
        }
    }

    private fun refreshSessions() {
        viewModelScope.launch {
            _state.update { it.copy(sessionSummaries = historyStore.listSessions()) }
        }
    }

    private fun persistCurrentSessionIfNeeded() {
        val current = _state.value
        val firstUser = current.messages.firstOrNull { it.role == "user" }?.text
        if (firstUser == null) return // nothing to save
        val providerProfile = current.activeProviderProfile
        val project = current.activeProject
        viewModelScope.launch {
            historyStore.saveSession(
                ChatSession(
                    id = current.sessionId,
                    title = ChatHistoryStore.titleFrom(firstUser),
                    providerLabel = providerProfile?.name ?: "—",
                    projectLabel = project?.name ?: "Unknown project",
                    projectId = project?.id,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                    apiMessages = apiMessages.toList(),
                    renderedMessages = current.messages.map { m ->
                        PersistedMessage(
                            role = m.role,
                            text = m.text,
                            toolSummaries = m.toolChips.map { chip -> "${chip.toolName}${chip.path?.let { " $it" } ?: ""}" },
                            isError = m.isError,
                            isInterrupted = m.isInterrupted,
                            reasoningText = m.reasoningText.take(64_000),
                            toolChips = m.toolChips.map { chip ->
                                PersistedToolChip(
                                    toolName = chip.toolName,
                                    path = chip.path,
                                    status = chip.status.name,
                                    codePreview = chip.codePreview?.take(64_000),
                                    lineCount = chip.lineCount
                                )
                            },
                            modelLabel = m.modelLabel,
                            timestamp = m.timestamp
                        )
                    }
                )
            )
            refreshSessions()
        }
    }

    private suspend fun runAgentLoop(engine: WorkspaceEngine, providerProfile: ProviderProfile) {
        val settings = _state.value.settings ?: return
        val client = AiClient(providerProfile.toConfig())
        val runStartedAt = System.currentTimeMillis()
        var filesTouchedCount = 0
        _state.update {
            it.copy(
                isAgentRunning = true,
                agentStep = 1,
                agentMaxSteps = MAX_AGENT_ROUNDS,
                agentFilesTouched = 0,
                agentStartedAtMs = runStartedAt,
                statusLabel = "Thinking…"
            )
        }

        try {
            var round = 0
            var autoContinueCount = 0
            var anyReadToolExecuted = false
            var anyWriteToolExecuted = false
            while (round < MAX_AGENT_ROUNDS) {
                round++
                _state.update { it.copy(agentStep = round) }
                val assistant = UiChatMessage(
                    role = "assistant",
                    isStreaming = true,
                    modelLabel = providerProfile.model
                )
                _state.update { it.copy(messages = it.messages + assistant) }

                val text = StringBuilder()
                val reasoning = StringBuilder()
                val calls = linkedMapOf<Int, MutablePendingCall>()
                var deltaExtraContent: JsonElement? = null
                var finishReason: String? = null
                var streamError: String? = null

                val request = ChatRequest(
                    model = providerProfile.model,
                    messages = apiMessages.toList(),
                    tools = ToolRegistry.activeTools(settings.capabilities),
                    stream = true,
                    temperature = settings.temperature.toDouble(),
                    maxTokens = settings.maxOutputTokens
                )

                var attempt = 0
                while (attempt < MAX_STREAM_ATTEMPTS) {
                    attempt++
                    streamError = null
                    var lastThrowable: Throwable? = null
                    try {
                        client.streamChatCompletion(request).collect { raw ->
                            val chunk = lenientJson.decodeFromString(ChatResponseChunk.serializer(), raw)
                            chunk.error?.let { err ->
                                val msg = err.message ?: err.code ?: "Provider stream error"
                                throw IllegalStateException(msg)
                            }
                            val choice = chunk.choices.firstOrNull() ?: return@collect
                            choice.finishReason?.takeIf { it.isNotBlank() }?.let { finishReason = it }
                            choice.extraContent?.let { deltaExtraContent = it }
                            val delta = choice.delta
                            delta.extraContent?.let { deltaExtraContent = it }
                            val reasoningChunk = delta.reasoningContent ?: delta.reasoning
                            if (!reasoningChunk.isNullOrEmpty()) {
                                reasoning.append(reasoningChunk)
                                updateMessage(assistant.id) { it.copy(reasoningText = reasoning.toString()) }
                                _state.update { it.copy(statusLabel = "Thinking…") }
                            }
                            delta.content?.let { token ->
                                text.append(token)
                                updateMessage(assistant.id) { it.copy(text = text.toString()) }
                            }
                            delta.toolCalls?.forEach { part ->
                                val holder = resolvePendingCallSlot(calls, part)
                                part.id?.takeIf { it.isNotBlank() }?.let { holder.id = it }
                                part.function?.name?.takeIf { it.isNotBlank() }?.let { holder.name = it }
                                part.function?.arguments?.let { holder.arguments.append(it) }
                                part.extraContent?.let { holder.extraContent = it }
                            }
                            if (!delta.toolCalls.isNullOrEmpty()) {
                                updateMessage(assistant.id) { msg ->
                                    val liveChips = calls.entries.sortedBy { it.key }.map { (_, c) ->
                                        val argsStr = c.arguments.toString()
                                        val toolName = c.name.ifBlank { "unknown_tool" }
                                        val path = when (toolName) {
                                            ToolRegistry.MOVE_FILE -> {
                                                val from = extractPartialJsonString(argsStr, "fromPath")
                                                val to = extractPartialJsonString(argsStr, "toPath")
                                                if (!from.isNullOrBlank() && !to.isNullOrBlank()) "$from → $to" else from ?: to
                                            }
                                            ToolRegistry.SEARCH_IN_FILES -> extractPartialJsonString(argsStr, "query")
                                            else -> extractPartialJsonString(argsStr, "path")
                                                ?: extractPartialJsonString(argsStr, "archiveName")
                                        }
                                        val liveCode = when (toolName) {
                                            ToolRegistry.WRITE_FILE -> extractPartialJsonString(argsStr, "content")
                                            ToolRegistry.PATCH_FILE -> extractPartialJsonString(argsStr, "replace")
                                            else -> null
                                        }
                                        val lineCount = liveCode?.let { countLines(it) }
                                        ToolChip(
                                            toolName = toolName,
                                            path = path,
                                            status = ToolStatus.RUNNING,
                                            codePreview = liveCode,
                                            lineCount = lineCount
                                        )
                                    }
                                    msg.copy(toolChips = liveChips)
                                }
                                val activeTool = calls.entries.lastOrNull()?.value
                                val activeArgs = activeTool?.arguments?.toString().orEmpty()
                                val statusText = when (activeTool?.name) {
                                    ToolRegistry.WRITE_FILE -> {
                                        val p = extractPartialJsonString(activeArgs, "path")
                                        if (!p.isNullOrBlank()) "Writing $p…" else "Writing file…"
                                    }
                                    ToolRegistry.PATCH_FILE -> {
                                        val p = extractPartialJsonString(activeArgs, "path")
                                        if (!p.isNullOrBlank()) "Patching $p…" else "Patching file…"
                                    }
                                    ToolRegistry.SEARCH_IN_FILES -> {
                                        val q = extractPartialJsonString(activeArgs, "query")
                                        if (!q.isNullOrBlank()) "Searching \"$q\"…" else "Searching files…"
                                    }
                                    ToolRegistry.MOVE_FILE -> "Moving file…"
                                    ToolRegistry.DELETE_FILE -> "Removing file…"
                                    ToolRegistry.READ_FILE -> {
                                        val p = extractPartialJsonString(activeArgs, "path")
                                        if (!p.isNullOrBlank()) "Reading $p…" else "Reading file…"
                                    }
                                    ToolRegistry.LIST_FILES -> "Scanning workspace…"
                                    ToolRegistry.ZIP_PROJECT -> "Packaging ZIP…"
                                    else -> "Running…"
                                }
                                _state.update { it.copy(statusLabel = statusText) }
                            }
                        }
                        break // completed cleanly
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastThrowable = e
                        val receivedAnyOutput = text.isNotEmpty() || reasoning.isNotEmpty() || calls.isNotEmpty()
                        val shouldRetry = !receivedAnyOutput &&
                            attempt < MAX_STREAM_ATTEMPTS &&
                            AiClient.isRetryableError(e)
                        if (shouldRetry) {
                            _state.update {
                                it.copy(statusLabel = "Reconnecting ($attempt/${MAX_STREAM_ATTEMPTS - 1})…")
                            }
                            delay(attempt * 1500L)
                            continue
                        }
                        streamError = lastThrowable.message ?: "Connection error."
                        break
                    }
                }

                updateMessage(assistant.id) { it.copy(isStreaming = false) }

                if (streamError != null) {
                    val hasPartial = text.isNotBlank() || reasoning.isNotBlank()
                    updateMessage(assistant.id) {
                        it.copy(
                            text = if (hasPartial) {
                                it.text + "\n\n⚠ $streamError"
                            } else {
                                "Connection error.\n\n⚠ $streamError"
                            },
                            isError = true,
                            isInterrupted = hasPartial,
                            toolChips = it.toolChips.map { chip ->
                                if (chip.status == ToolStatus.RUNNING) chip.copy(status = ToolStatus.ERROR) else chip
                            }
                        )
                    }
                    _state.update { it.copy(statusLabel = "Error", error = streamError) }
                    break
                }

                val sortedCalls = calls.entries.sortedBy { it.key }
                val toolCalls = sortedCalls.mapIndexed { position, (index, c) ->
                    val id = c.id.ifBlank { "call_r${round}_${index}_$position" }
                    val name = c.name.ifBlank { "unknown_tool" }
                    val extra = c.extraContent ?: if (position == 0) deltaExtraContent else null
                    ToolCall(id, "function", FunctionCall(name, c.arguments.toString()), extraContent = extra)
                }

                val rawText = text.toString()
                val answerOnly = stripThinkTags(rawText)

                if (toolCalls.isEmpty()) {
                    if (answerOnly.isBlank()) {
                        // Never push an empty assistant message (content = null, tool_calls = null) to apiMessages
                        if (autoContinueCount < 2 && (reasoning.isNotEmpty() || rawText.isNotBlank() || finishReason == "length")) {
                            autoContinueCount++
                            _state.update { it.copy(statusLabel = "Continuing after thinking…") }
                            apiMessages.add(
                                ChatMessage(
                                    role = "user",
                                    content = "You stopped after thinking without calling a tool or answering. Execute the next tool call or output your response now."
                                )
                            )
                            continue
                        }
                        updateMessage(assistant.id) {
                            it.copy(
                                text = it.text.ifBlank { "Paused after thinking without a response." },
                                isInterrupted = true
                            )
                        }
                        _state.update { it.copy(statusLabel = "Paused") }
                        break
                    }

                    apiMessages.add(
                        ChatMessage(
                            role = "assistant",
                            content = rawText,
                            extraContent = deltaExtraContent
                        )
                    )

                    if (finishReason == "length" && autoContinueCount < 2) {
                        autoContinueCount++
                        _state.update { it.copy(statusLabel = "Continuing response…") }
                        apiMessages.add(
                            ChatMessage(
                                role = "user",
                                content = "Continue directly from where you stopped without repeating prior text."
                            )
                        )
                        continue
                    }

                    if (anyReadToolExecuted && !anyWriteToolExecuted && settings.capabilities.fileReadWriteEnabled &&
                        looksLikePreActionStub(answerOnly) && autoContinueCount < 1
                    ) {
                        autoContinueCount++
                        _state.update { it.copy(statusLabel = "Applying changes…") }
                        apiMessages.add(
                            ChatMessage(
                                role = "user",
                                content = "Go ahead and perform those file changes now using the write_file tool."
                            )
                        )
                        continue
                    }

                    if (finishReason == "length") {
                        updateMessage(assistant.id) { it.copy(isInterrupted = true) }
                    }
                    _state.update { it.copy(statusLabel = "Idle") }
                    break
                }

                apiMessages.add(
                    ChatMessage(
                        role = "assistant",
                        content = rawText.ifBlank { null },
                        toolCalls = toolCalls
                    )
                )

                toolCalls.forEachIndexed { position, call ->
                    when (call.function.name) {
                        ToolRegistry.READ_FILE, ToolRegistry.LIST_FILES, ToolRegistry.SEARCH_IN_FILES -> anyReadToolExecuted = true
                        ToolRegistry.WRITE_FILE, ToolRegistry.PATCH_FILE -> anyWriteToolExecuted = true
                    }
                    val exec = executeTool(engine, call, settings.capabilities)
                    if (!exec.result.startsWith("Error") && call.function.name in setOf(
                            ToolRegistry.WRITE_FILE, ToolRegistry.PATCH_FILE, ToolRegistry.MOVE_FILE, ToolRegistry.DELETE_FILE
                        )
                    ) {
                        filesTouchedCount++
                        _state.update { it.copy(agentFilesTouched = filesTouchedCount) }
                    }
                    apiMessages.add(
                        ChatMessage(
                            role = "tool",
                            content = exec.result.ifEmpty { "(empty file)" },
                            toolCallId = call.id
                        )
                    )
                    updateMessage(assistant.id) { msg ->
                        val updatedChips = msg.toolChips.toMutableList()
                        val targetIdx = if (position < updatedChips.size) position else updatedChips.indexOfFirst {
                            it.toolName == call.function.name && it.status == ToolStatus.RUNNING
                        }
                        if (targetIdx >= 0) {
                            val existing = updatedChips[targetIdx]
                            val isErr = exec.result.startsWith("Error")
                            val finalCode = exec.codeContent ?: existing.codePreview
                            val finalLines = finalCode?.let { countLines(it) } ?: existing.lineCount
                            updatedChips[targetIdx] = existing.copy(
                                status = if (isErr) ToolStatus.ERROR else ToolStatus.DONE,
                                detail = if (isErr) exec.result else existing.detail,
                                codePreview = finalCode,
                                lineCount = finalLines
                            )
                        }
                        msg.copy(toolChips = updatedChips)
                    }
                }
                refreshWorkspace()

                if (round == MAX_AGENT_ROUNDS) {
                    updateMessage(assistant.id) { it.copy(text = it.text.ifBlank { "" } + "\n\n_I've hit my step limit for this turn and stopped rather than keep going — tell me what's still missing and I'll continue._") }
                    _state.update { it.copy(statusLabel = "Stopped — step limit reached") }
                }
            }
        } finally {
            client.close()
            _state.update { current ->
                current.copy(
                    isAgentRunning = false,
                    messages = current.messages.map { msg ->
                        if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                    }
                )
            }
            if (_state.value.statusLabel.startsWith("Running") ||
                _state.value.statusLabel == "Thinking…" ||
                _state.value.statusLabel.startsWith("Writing") ||
                _state.value.statusLabel.startsWith("Patching") ||
                _state.value.statusLabel.startsWith("Searching") ||
                _state.value.statusLabel.startsWith("Moving") ||
                _state.value.statusLabel.startsWith("Removing") ||
                _state.value.statusLabel.startsWith("Reading") ||
                _state.value.statusLabel.startsWith("Scanning") ||
                _state.value.statusLabel.startsWith("Packaging")
            ) {
                _state.update { it.copy(statusLabel = "Idle") }
            }
            agentJob = null
            persistCurrentSessionIfNeeded()
        }
    }

    private data class ToolExecOutcome(val result: String, val codeContent: String? = null)

    private suspend fun executeTool(engine: WorkspaceEngine, call: ToolCall, flags: CapabilityFlags): ToolExecOutcome {
        val args = runCatching { JSONObject(call.function.arguments.ifBlank { "{}" }) }.getOrNull()
        return try {
            when (call.function.name) {
                ToolRegistry.READ_FILE -> {
                    if (!flags.fileReadWriteEnabled) return ToolExecOutcome("Error: file access is disabled in Settings capability toggles")
                    val content = engine.readFile(args?.optString("path").orEmpty())
                    val code = if (content.startsWith("Error")) null else content
                    ToolExecOutcome(content, code)
                }
                ToolRegistry.WRITE_FILE -> {
                    if (!flags.fileReadWriteEnabled) return ToolExecOutcome("Error: file access is disabled in Settings capability toggles")
                    val path = args?.optString("path").orEmpty()
                    val content = args?.optString("content").orEmpty()
                    val result = engine.writeFile(path, content)
                    _state.update { it.copy(highlightedPath = path) }
                    ToolExecOutcome(result, content)
                }
                ToolRegistry.PATCH_FILE -> {
                    if (!flags.fileReadWriteEnabled) return ToolExecOutcome("Error: file access is disabled in Settings capability toggles")
                    val path = args?.optString("path").orEmpty()
                    val search = args?.optString("search").orEmpty()
                    val replace = args?.optString("replace").orEmpty()
                    val result = engine.patchFile(path, search, replace)
                    val updated = runCatching { engine.readFile(path) }.getOrNull()
                    _state.update { it.copy(highlightedPath = path) }
                    ToolExecOutcome(result, updated ?: replace)
                }
                ToolRegistry.SEARCH_IN_FILES -> {
                    val query = args?.optString("query").orEmpty()
                    val path = args?.optString("path").orEmpty()
                    val result = engine.searchInFiles(query, path)
                    ToolExecOutcome(result, result)
                }
                ToolRegistry.MOVE_FILE -> {
                    if (!flags.fileReadWriteEnabled) return ToolExecOutcome("Error: file access is disabled in Settings capability toggles")
                    val fromPath = args?.optString("fromPath").orEmpty().trim()
                    val toPath = args?.optString("toPath").orEmpty().trim()
                    val result = engine.moveFile(fromPath, toPath)
                    _state.update { it.copy(highlightedPath = toPath) }
                    ToolExecOutcome(result)
                }
                ToolRegistry.DELETE_FILE -> {
                    if (!flags.fileReadWriteEnabled) return ToolExecOutcome("Error: file access is disabled in Settings capability toggles")
                    val path = args?.optString("path").orEmpty()
                    ToolExecOutcome(engine.deleteFile(path))
                }
                ToolRegistry.LIST_FILES -> ToolExecOutcome(engine.listFilesAsText(args?.optString("path").orEmpty()))
                ToolRegistry.ZIP_PROJECT -> {
                    if (!flags.zipEnabled) return ToolExecOutcome("Error: ZIP export is disabled in Settings capability toggles")
                    val name = args?.optString("archiveName")?.ifBlank { null } ?: "workspace"
                    val zip = engine.zipProject(name)
                    _state.update { it.copy(lastExportedZip = zip.absolutePath) }
                    ToolExecOutcome("Archive created at ${zip.name} (${zip.length()} bytes)")
                }
                else -> ToolExecOutcome("Error: unsupported tool ${call.function.name}")
            }
        } catch (e: Exception) {
            ToolExecOutcome("Error executing ${call.function.name}: ${e.message}")
        }
    }

    private fun updateMessage(id: String, transform: (UiChatMessage) -> UiChatMessage) {
        _state.update { state -> state.copy(messages = state.messages.map { if (it.id == id) transform(it) else it }) }
    }

    private fun countLines(text: String): Int =
        if (text.isEmpty()) 0 else text.count { it == '\n' } + 1

    /**
     * Scans a partially-streamed JSON object string for `"<field>" : "..."` and decodes its
     * string value even before the closing quote arrives, handling split escape sequences safely.
     */
    private fun extractPartialJsonString(partialJson: String, field: String): String? {
        val keyRegex = Regex("\"${Regex.escape(field)}\"\\s*:\\s*\"")
        val match = keyRegex.find(partialJson) ?: return null
        var i = match.range.last + 1
        val out = StringBuilder()
        while (i < partialJson.length) {
            val ch = partialJson[i]
            if (ch == '"') {
                return out.toString()
            }
            if (ch == '\\') {
                if (i + 1 >= partialJson.length) break // trailing incomplete escape at end of chunk
                when (val esc = partialJson[i + 1]) {
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    'b' -> { out.append('\b'); i += 2 }
                    'f' -> { out.append('\u000C'); i += 2 }
                    '"' -> { out.append('"'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    '/' -> { out.append('/'); i += 2 }
                    'u' -> {
                        if (i + 6 <= partialJson.length) {
                            val hex = partialJson.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) out.append(code.toChar())
                            i += 6
                        } else {
                            break // incomplete \uXXXX at end of chunk
                        }
                    }
                    else -> { out.append(esc); i += 2 }
                }
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun resolvePendingCallSlot(
        calls: LinkedHashMap<Int, MutablePendingCall>,
        part: ChunkToolCall
    ): MutablePendingCall {
        val incomingId = part.id?.takeIf { it.isNotBlank() }
        if (incomingId != null) {
            calls.values.find { it.id == incomingId }?.let { return it }
            val idx = part.index
            if (idx != null) {
                val existing = calls[idx]
                if (existing == null || existing.id.isBlank()) {
                    return calls.getOrPut(idx) { MutablePendingCall() }
                }
            }
            val nextKey = (calls.keys.maxOrNull() ?: -1) + 1
            return calls.getOrPut(nextKey) { MutablePendingCall() }
        }

        val idx = part.index
        if (idx != null) {
            val existing = calls[idx]
            val incomingName = part.function?.name?.takeIf { it.isNotBlank() }
            if (existing != null && incomingName != null && existing.name.isNotBlank() &&
                existing.arguments.toString().trim().endsWith("}")
            ) {
                val nextKey = (calls.keys.maxOrNull() ?: -1) + 1
                return calls.getOrPut(nextKey) { MutablePendingCall() }
            }
            return calls.getOrPut(idx) { MutablePendingCall() }
        }

        val lastKey = calls.keys.lastOrNull()
        if (lastKey != null) {
            val last = calls[lastKey]!!
            val incomingName = part.function?.name?.takeIf { it.isNotBlank() }
            if (incomingName != null && last.name.isNotBlank() &&
                last.arguments.toString().trim().endsWith("}")
            ) {
                val nextKey = lastKey + 1
                return calls.getOrPut(nextKey) { MutablePendingCall() }
            }
            return last
        }
        return calls.getOrPut(0) { MutablePendingCall() }
    }

    private fun stripThinkTags(raw: String): String {
        val closedRemoved = raw.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "")
        val openIdx = closedRemoved.indexOf("<think>", ignoreCase = true)
        return (if (openIdx >= 0) closedRemoved.substring(0, openIdx) else closedRemoved).trim()
    }

    private fun looksLikePreActionStub(answer: String): Boolean {
        val trimmed = answer.trim()
        if (trimmed.isEmpty() || trimmed.length > 500) return false
        val lower = trimmed.lowercase()
        val intentPhrases = listOf(
            "let me create", "let me write", "let me update", "let me fix",
            "let me build", "let me combine", "let me unify", "let me implement",
            "i will now create", "i will now write", "i will now update", "i will now fix",
            "i'll now create", "i'll now write", "i'll create", "i'll write",
            "now let me", "next, i'll", "next i'll"
        )
        return intentPhrases.any { lower.contains(it) } || lower.endsWith(":")
    }

    private class MutablePendingCall {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
        var extraContent: JsonElement? = null
    }

    // ---------- Workspace ----------

    fun refreshWorkspace() {
        val engine = workspaceEngine
        viewModelScope.launch {
            if (engine != null) {
                val tree = runCatching { engine.fileTree() }.getOrNull()
                val stats = runCatching { engine.stats() }.getOrNull()
                if (tree != null) {
                    _state.update { it.copy(fileTree = tree, workspaceStats = stats, projectFilePaths = flattenFiles(tree)) }
                    analyzeActiveProjectHealth(tree, engine)
                }
            }
            val inspectedId = _state.value.inspectedProjectId
            if (inspectedId != null) {
                val inspectedProj = _state.value.projects.find { it.id == inspectedId }
                if (inspectedProj != null) {
                    val inspectedTree = runCatching { engineFor(inspectedProj.source).fileTree() }.getOrNull()
                    if (inspectedTree != null) {
                        _state.update { it.copy(inspectedProjectTree = inspectedTree) }
                    }
                }
            }
            refreshAllProjectSummaries()
        }
    }

    fun refreshActiveProjectHealth() {
        val engine = workspaceEngine ?: return
        viewModelScope.launch {
            val tree = runCatching { engine.fileTree() }.getOrNull() ?: return@launch
            analyzeActiveProjectHealth(tree, engine)
        }
    }

    private suspend fun analyzeActiveProjectHealth(tree: FileNode, engine: WorkspaceEngine) {
        _state.update { it.copy(isAnalyzingHealth = true) }
        val summary = runCatching { ProjectHealthAnalyzer.analyzeHealth(tree, engine) }.getOrNull()
        val activeId = _state.value.activeProject?.id
        _state.update { current ->
            val updatedTypes = if (activeId != null && summary != null) {
                current.projectTypes + (activeId to summary.projectType)
            } else {
                current.projectTypes
            }
            current.copy(
                activeProjectHealth = summary,
                isAnalyzingHealth = false,
                projectTypes = updatedTypes
            )
        }
    }

    fun refreshAllProjectSummaries() {
        viewModelScope.launch {
            val list = projectStore.list()
            val summaries = linkedMapOf<String, WorkspaceStats>()
            val types = linkedMapOf<String, ProjectType>()
            for (proj in list) {
                val eng = engineFor(proj.source)
                val st = runCatching { eng.stats() }.getOrNull()
                if (st != null) summaries[proj.id] = st
                val tree = runCatching { eng.fileTree() }.getOrNull()
                if (tree != null) {
                    types[proj.id] = runCatching { ProjectHealthAnalyzer.detectProjectType(tree, eng) }
                        .getOrDefault(ProjectType.GENERAL)
                }
            }
            _state.update { it.copy(projects = list, projectSummaries = summaries, projectTypes = types) }
        }
    }

    fun openWorkspaceProject(projectId: String) {
        val proj = _state.value.projects.find { it.id == projectId } ?: return
        _state.update {
            it.copy(
                inspectedProjectId = projectId,
                inspectedFolderPath = "",
                selectedFile = null,
                selectedFileContent = ""
            )
        }
        viewModelScope.launch {
            val tree = runCatching { engineFor(proj.source).fileTree() }.getOrNull()
            if (tree != null) {
                _state.update { it.copy(inspectedProjectTree = tree) }
            }
            refreshAllProjectSummaries()
        }
    }

    fun navigateWorkspaceFolder(folderPath: String) {
        _state.update { it.copy(inspectedFolderPath = folderPath) }
    }

    fun exitWorkspaceProject() {
        _state.update {
            it.copy(
                inspectedProjectId = null,
                inspectedFolderPath = "",
                inspectedProjectTree = null,
                selectedFile = null,
                selectedFileContent = ""
            )
        }
    }

    fun openFile(path: String) {
        val engine = workspaceEngine ?: return
        viewModelScope.launch {
            val content = runCatching { engine.readFile(path) }.getOrElse { "Error reading file: ${it.message}" }
            _state.update { it.copy(selectedFile = path, selectedFileContent = content) }
        }
    }

    fun closeFilePreview() {
        _state.update { it.copy(selectedFile = null, selectedFileContent = "") }
    }

    suspend fun readProjectFile(projectId: String, path: String): String {
        val proj = _state.value.projects.find { it.id == projectId } ?: return "Project not found."
        return runCatching { engineFor(proj.source).readFile(path) }
            .getOrElse { "Error reading file: ${it.message}" }
    }

    fun createFileInProject(projectId: String, relativePath: String, content: String = "") {
        val proj = _state.value.projects.find { it.id == projectId } ?: return
        val clean = relativePath.trim().trimStart('/')
        if (clean.isBlank()) return
        viewModelScope.launch {
            val result = runCatching { engineFor(proj.source).writeFile(clean, content) }
                .getOrElse { "Error: ${it.message}" }
            _snackbar.emit(result)
            refreshWorkspace()
        }
    }

    fun renameFile(path: String, newName: String) {
        val targetId = _state.value.inspectedProjectId ?: _state.value.activeProject?.id ?: return
        renameInProject(targetId, path, newName)
    }

    fun renameInProject(projectId: String, path: String, newName: String) {
        val proj = _state.value.projects.find { it.id == projectId } ?: return
        viewModelScope.launch {
            val result = runCatching { engineFor(proj.source).renameFile(path, newName) }
                .getOrElse { "Error: ${it.message}" }
            _snackbar.emit(result)
            refreshWorkspace()
        }
    }

    fun deleteFile(path: String) {
        val targetId = _state.value.inspectedProjectId ?: _state.value.activeProject?.id ?: return
        deleteInProject(targetId, path)
    }

    fun deleteInProject(projectId: String, path: String) {
        val proj = _state.value.projects.find { it.id == projectId } ?: return
        viewModelScope.launch {
            val result = runCatching { engineFor(proj.source).deleteFile(path) }
                .getOrElse { "Error: ${it.message}" }
            _snackbar.emit(result)
            refreshWorkspace()
        }
    }

    fun zipWorkspace() {
        val targetId = _state.value.inspectedProjectId ?: _state.value.activeProject?.id ?: return
        zipProjectById(targetId)
    }

    fun zipProjectById(projectId: String) {
        val proj = _state.value.projects.find { it.id == projectId } ?: return
        viewModelScope.launch {
            try {
                val safeProjName = proj.name.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "project" }
                val zip = engineFor(proj.source).zipProject("${safeProjName}_${System.currentTimeMillis()}")
                _state.update { it.copy(lastExportedZip = zip.absolutePath) }
                _snackbar.emit("ZIP ready: ${zip.name}")
            } catch (e: Exception) {
                _snackbar.emit(e.message ?: "Failed to create ZIP archive")
            }
        }
    }

    /** For the file-tree bottom sheet's inline expand-to-view — reads without leaving the sheet. */
    suspend fun readFileContent(path: String): String {
        val engine = workspaceEngine ?: return "No project selected."
        return runCatching { engine.readFile(path) }.getOrElse { "Error reading file: ${it.message}" }
    }

    // ---------- Organizer (Reorganize Project & Import Dump) ----------

    fun setOrganizerMode(mode: OrganizerMode) {
        _state.update { it.copy(organizerMode = mode) }
    }

    fun clearOrganizer() {
        if (_state.value.organizerRunning) return
        _state.update {
            it.copy(
                organizerLog = emptyList(),
                organizerPhase = OrganizerPhase.IDLE,
                organizerThinkingChars = 0,
                organizerResultSummary = null,
                organizerStatusLabel = "Idle",
                organizerMessages = emptyList(),
                organizerDumpChips = emptyList(),
                organizerStats = OrganizerStats()
            )
        }
    }

    fun stopOrganizer() {
        organizerJob?.cancel()
        organizerJob = null
        _state.update { current ->
            current.copy(
                organizerRunning = false,
                organizerPhase = if (current.organizerMessages.isNotEmpty() || current.organizerLog.isNotEmpty()) OrganizerPhase.FAILED else OrganizerPhase.IDLE,
                organizerStatusLabel = "Stopped",
                organizerResultSummary = "Stopped by user.",
                organizerMessages = current.organizerMessages.map { msg ->
                    if (msg.isStreaming || msg.toolChips.any { it.status == ToolStatus.RUNNING }) {
                        msg.copy(
                            isStreaming = false,
                            toolChips = msg.toolChips.map { chip ->
                                if (chip.status == ToolStatus.RUNNING) chip.copy(status = ToolStatus.ERROR, detail = "Stopped") else chip
                            }
                        )
                    } else msg
                }
            )
        }
    }

    fun reorganizeProject(strategyGoal: String) {
        val providerProfile = _state.value.activeProviderProfile
        val project = _state.value.activeProject
        val engine = workspaceEngine
        if (project == null || engine == null) {
            viewModelScope.launch { _snackbar.emit("Pick a project first.") }
            openProjectPicker()
            return
        }
        if (providerProfile == null) {
            viewModelScope.launch { _snackbar.emit("Add or pick a provider first.") }
            openProviderPicker()
            return
        }
        if (_state.value.organizerRunning) return

        val settings = _state.value.settings
        _state.update {
            it.copy(
                organizerMode = OrganizerMode.REORGANIZE,
                organizerRunning = true,
                organizerPhase = OrganizerPhase.THINKING,
                organizerStatusLabel = "Scanning structure…",
                organizerMessages = emptyList(),
                organizerStats = OrganizerStats(),
                organizerResultSummary = null
            )
        }

        organizerJob = viewModelScope.launch {
            try {
                ProjectReorganizerEngine(providerProfile.toConfig())
                    .reorganize(
                        project = project,
                        workspace = engine,
                        strategyGoal = strategyGoal,
                        temperature = (settings?.temperature ?: 0.2f).toDouble(),
                        maxTokens = settings?.maxOutputTokens ?: 8192
                    )
                    .collect { event ->
                        when (event) {
                            is ProjectReorganizerEngine.Event.StepAdded -> {
                                _state.update { it.copy(organizerMessages = it.organizerMessages + event.message) }
                            }
                            is ProjectReorganizerEngine.Event.StepUpdated -> {
                                _state.update { current ->
                                    current.copy(
                                        organizerMessages = current.organizerMessages.map { m ->
                                            if (m.id == event.messageId) event.transform(m) else m
                                        }
                                    )
                                }
                            }
                            is ProjectReorganizerEngine.Event.StatsUpdated -> {
                                val nextPhase = if (event.filesWritten > 0 || event.filesMoved > 0 || event.filesDeleted > 0) {
                                    OrganizerPhase.WRITING
                                } else {
                                    OrganizerPhase.THINKING
                                }
                                _state.update {
                                    it.copy(
                                        organizerPhase = nextPhase,
                                        organizerStatusLabel = event.phaseLabel,
                                        organizerStats = OrganizerStats(
                                            filesRead = event.filesRead,
                                            filesWritten = event.filesWritten,
                                            filesMoved = event.filesMoved,
                                            filesDeleted = event.filesDeleted
                                        )
                                    )
                                }
                            }
                            is ProjectReorganizerEngine.Event.Failed -> {
                                _state.update {
                                    it.copy(
                                        organizerRunning = false,
                                        organizerPhase = OrganizerPhase.FAILED,
                                        organizerStatusLabel = "Failed",
                                        organizerResultSummary = event.message
                                    )
                                }
                            }
                            is ProjectReorganizerEngine.Event.Completed -> {
                                _state.update {
                                    it.copy(
                                        organizerRunning = false,
                                        organizerPhase = OrganizerPhase.DONE,
                                        organizerStatusLabel = "Complete",
                                        organizerResultSummary = event.summary
                                    )
                                }
                                refreshWorkspace()
                            }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _state.update { current ->
                    current.copy(
                        organizerRunning = false,
                        organizerMessages = current.organizerMessages.map { m -> if (m.isStreaming) m.copy(isStreaming = false) else m }
                    )
                }
                organizerJob = null
            }
        }
    }

    fun organizeDump(rawDump: String, createNewProject: Boolean = false, newProjectName: String = "") {
        val providerProfile = _state.value.activeProviderProfile
        if (providerProfile == null) {
            viewModelScope.launch { _snackbar.emit("Add or pick a provider first.") }
            openProviderPicker()
            return
        }
        if (rawDump.isBlank() || _state.value.organizerRunning) return

        _state.update {
            it.copy(
                organizerMode = OrganizerMode.IMPORT_DUMP,
                organizerRunning = true,
                organizerLog = emptyList(),
                organizerDumpChips = emptyList(),
                organizerPhase = OrganizerPhase.THINKING,
                organizerThinkingChars = 0,
                organizerStatusLabel = "Analyzing pasted source…",
                organizerResultSummary = null
            )
        }

        organizerJob = viewModelScope.launch {
            try {
                val targetProject = if (createNewProject) {
                    val created = projectStore.createSandbox(newProjectName.ifBlank { "Imported Project" })
                    selectProject(created)
                    created
                } else {
                    _state.value.activeProject ?: run {
                        val created = projectStore.createSandbox("My Sandbox")
                        selectProject(created)
                        created
                    }
                }
                val targetEngine = engineFor(targetProject.source)

                ProjectDumpEngine(providerProfile.toConfig())
                    .organize(
                        rawDump = rawDump,
                        workspace = targetEngine,
                        nestInProjectSubfolder = !createNewProject
                    )
                    .collect { progress ->
                        when (progress) {
                            is ProjectDumpEngine.Progress.Thinking ->
                                _state.update {
                                    it.copy(
                                        organizerThinkingChars = progress.charsReceived,
                                        organizerStatusLabel = "Structuring files…"
                                    )
                                }
                            is ProjectDumpEngine.Progress.Parsed ->
                                _state.update {
                                    it.copy(
                                        organizerPhase = OrganizerPhase.WRITING,
                                        organizerStatusLabel = "Writing ${progress.fileCount} files…",
                                        organizerLog = listOf(LogLine("Found ${progress.fileCount} files for \"${progress.projectName}\" — writing…"))
                                    )
                                }
                            is ProjectDumpEngine.Progress.Writing ->
                                _state.update { current ->
                                    current.copy(
                                        organizerLog = current.organizerLog + progress.log,
                                        organizerDumpChips = if (progress.chip != null) current.organizerDumpChips + progress.chip else current.organizerDumpChips
                                    )
                                }
                            is ProjectDumpEngine.Progress.Failed -> {
                                _state.update {
                                    it.copy(
                                        organizerLog = it.organizerLog + LogLine(progress.message, isError = true),
                                        organizerRunning = false,
                                        organizerPhase = OrganizerPhase.FAILED,
                                        organizerStatusLabel = "Failed",
                                        organizerResultSummary = progress.message
                                    )
                                }
                            }
                            is ProjectDumpEngine.Progress.Done -> {
                                _state.update {
                                    it.copy(
                                        organizerRunning = false,
                                        organizerPhase = OrganizerPhase.DONE,
                                        organizerStatusLabel = "Complete",
                                        organizerResultSummary = "Organized ${progress.filesWritten} file${if (progress.filesWritten == 1) "" else "s"} into \"${targetProject.name}\"."
                                    )
                                }
                                refreshWorkspace()
                            }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _state.update { it.copy(organizerRunning = false) }
                organizerJob = null
            }
        }
    }

    // ---------- Settings ----------

    fun saveCapabilities(fileReadWrite: Boolean, zip: Boolean) {
        viewModelScope.launch { settingsStore.saveCapabilities(fileReadWrite, zip) }
    }

    fun saveGenerationParams(temperature: Float, maxTokens: Int) {
        viewModelScope.launch { settingsStore.saveGenerationParams(temperature, maxTokens) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.saveThemeMode(mode) }
    }

    fun setDeepThinkEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.saveDeepThinkEnabled(enabled) }
    }

    fun currentZipFile(): File? = _state.value.lastExportedZip?.let { File(it) }
}
