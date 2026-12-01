package com.nexusforge.app.data.organizer

import com.nexusforge.app.data.AiClient
import com.nexusforge.app.data.ChatMessage
import com.nexusforge.app.data.ChatRequest
import com.nexusforge.app.data.ChatResponseChunk
import com.nexusforge.app.data.ChunkToolCall
import com.nexusforge.app.data.FunctionCall
import com.nexusforge.app.data.Project
import com.nexusforge.app.data.ProviderConfig
import com.nexusforge.app.data.ToolCall
import com.nexusforge.app.data.ToolChip
import com.nexusforge.app.data.ToolRegistry
import com.nexusforge.app.data.ToolStatus
import com.nexusforge.app.data.UiChatMessage
import com.nexusforge.app.data.workspace.WorkspaceEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.json.JSONObject

private const val MAX_ORGANIZER_ROUNDS = 20
private const val MAX_ORGANIZER_STREAM_ATTEMPTS = 3

/**
 * Coding-agent-grade project reorganizer:
 * 1. Inspects the project tree and reads the actual source files to understand structure, imports, and responsibilities.
 * 2. Plans a cleaner layout and executes `move_file`, `write_file`, and `delete_file` calls with live streaming previews.
 */
class ProjectReorganizerEngine(private val providerConfig: ProviderConfig) {

    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    sealed class Event {
        data class StepAdded(val message: UiChatMessage) : Event()
        data class StepUpdated(val messageId: String, val transform: (UiChatMessage) -> UiChatMessage) : Event()
        data class StatsUpdated(
            val phaseLabel: String,
            val filesRead: Int,
            val filesWritten: Int,
            val filesMoved: Int,
            val filesDeleted: Int
        ) : Event()
        data class Failed(val message: String) : Event()
        data class Completed(val summary: String) : Event()
    }

    fun reorganize(
        project: Project,
        workspace: WorkspaceEngine,
        strategyGoal: String,
        temperature: Double = 0.2,
        maxTokens: Int = 8192
    ): Flow<Event> = flow {
        val initialTree = runCatching { workspace.listFilesAsText("") }.getOrElse { "(unable to list files)" }
        val stats = runCatching { workspace.stats() }.getOrNull()
        if (stats == null || stats.fileCount == 0) {
            emit(Event.Failed("This project has no files yet. Create or import files first before reorganizing."))
            return@flow
        }

        var filesRead = 0
        var filesWritten = 0
        var filesMoved = 0
        var filesDeleted = 0

        val goalText = strategyGoal.trim().ifBlank {
            "Analyze the entire codebase, group files cleanly by responsibility/feature into logical folders, " +
                "split any overly monolithic files if helpful, fix any affected imports or package paths, and remove obsolete paths."
        }

        val apiMessages = mutableListOf(
            ChatMessage(
                role = "system",
                content = ToolRegistry.organizerSystemPrompt(project.name, project.source)
            ),
            ChatMessage(
                role = "user",
                content = """
                    Please reorganize project "${project.name}" (${stats.fileCount} files across ${stats.directoryCount} folders).

                    Goal:
                    $goalText

                    Current project tree:
                    $initialTree

                    Start by reading the source files with `read_file` to understand what each file does and how they connect, then plan and execute the reorganization cleanly.
                """.trimIndent()
            )
        )

        val client = AiClient(providerConfig)
        emit(Event.StatsUpdated("Scanning structure…", filesRead, filesWritten, filesMoved, filesDeleted))

        try {
            var round = 0
            while (round < MAX_ORGANIZER_ROUNDS) {
                round++
                val stepMessage = UiChatMessage(
                    role = "assistant",
                    isStreaming = true,
                    modelLabel = providerConfig.model
                )
                emit(Event.StepAdded(stepMessage))

                val text = StringBuilder()
                val reasoning = StringBuilder()
                val calls = linkedMapOf<Int, PendingCall>()
                var deltaExtraContent: JsonElement? = null
                var streamError: String? = null

                val request = ChatRequest(
                    model = providerConfig.model,
                    messages = apiMessages.toList(),
                    tools = ToolRegistry.organizerTools(),
                    stream = true,
                    temperature = temperature,
                    maxTokens = maxTokens
                )

                var attempt = 0
                while (attempt < MAX_ORGANIZER_STREAM_ATTEMPTS) {
                    attempt++
                    streamError = null
                    try {
                        client.streamChatCompletion(request).collect { raw ->
                            val chunk = lenientJson.decodeFromString(ChatResponseChunk.serializer(), raw)
                            chunk.error?.let { err ->
                                throw IllegalStateException(err.message ?: err.code ?: "Provider stream error")
                            }
                            val choice = chunk.choices.firstOrNull() ?: return@collect
                            choice.extraContent?.let { deltaExtraContent = it }
                            val delta = choice.delta
                            delta.extraContent?.let { deltaExtraContent = it }
                            val reasoningChunk = delta.reasoningContent ?: delta.reasoning
                            if (!reasoningChunk.isNullOrEmpty()) {
                                reasoning.append(reasoningChunk)
                                emit(Event.StepUpdated(stepMessage.id) { it.copy(reasoningText = reasoning.toString()) })
                            }
                            delta.content?.let { token ->
                                text.append(token)
                                emit(Event.StepUpdated(stepMessage.id) { it.copy(text = text.toString()) })
                            }
                            delta.toolCalls?.forEach { part ->
                                val holder = resolvePendingCallSlot(calls, part)
                                part.id?.takeIf { it.isNotBlank() }?.let { holder.id = it }
                                part.function?.name?.takeIf { it.isNotBlank() }?.let { holder.name = it }
                                part.function?.arguments?.let { holder.arguments.append(it) }
                                part.extraContent?.let { holder.extraContent = it }
                            }
                            if (!delta.toolCalls.isNullOrEmpty()) {
                                emit(Event.StepUpdated(stepMessage.id) { msg ->
                                    val liveChips = calls.entries.sortedBy { it.key }.map { (_, c) ->
                                        val argsStr = c.arguments.toString()
                                        val toolName = c.name.ifBlank { "unknown_tool" }
                                        val path = when (toolName) {
                                            ToolRegistry.MOVE_FILE -> {
                                                val from = extractPartialJsonString(argsStr, "fromPath")
                                                val to = extractPartialJsonString(argsStr, "toPath")
                                                if (!from.isNullOrBlank() && !to.isNullOrBlank()) "$from → $to"
                                                else from ?: to
                                            }
                                            ToolRegistry.SEARCH_IN_FILES -> extractPartialJsonString(argsStr, "query")
                                            else -> extractPartialJsonString(argsStr, "path")
                                        }
                                        val liveCode = when (toolName) {
                                            ToolRegistry.WRITE_FILE -> extractPartialJsonString(argsStr, "content")
                                            ToolRegistry.PATCH_FILE -> extractPartialJsonString(argsStr, "replace")
                                            else -> null
                                        }
                                        ToolChip(
                                            toolName = toolName,
                                            path = path,
                                            status = ToolStatus.RUNNING,
                                            codePreview = liveCode,
                                            lineCount = liveCode?.let(::countLines)
                                        )
                                    }
                                    msg.copy(toolChips = liveChips)
                                })

                                val active = calls.entries.lastOrNull()?.value?.name
                                val phaseLabel = when (active) {
                                    ToolRegistry.READ_FILE, ToolRegistry.LIST_FILES, ToolRegistry.SEARCH_IN_FILES -> "Reading & understanding project…"
                                    ToolRegistry.WRITE_FILE, ToolRegistry.PATCH_FILE, ToolRegistry.MOVE_FILE, ToolRegistry.DELETE_FILE -> "Reorganizing files…"
                                    else -> "Analyzing…"
                                }
                                emit(Event.StatsUpdated(phaseLabel, filesRead, filesWritten, filesMoved, filesDeleted))
                            }
                        }
                        break
                    } catch (e: CancellationException) {
                        emit(Event.StepUpdated(stepMessage.id) {
                            it.copy(
                                isStreaming = false,
                                toolChips = it.toolChips.map { chip ->
                                    if (chip.status == ToolStatus.RUNNING) chip.copy(status = ToolStatus.ERROR, detail = "Stopped") else chip
                                }
                            )
                        })
                        throw e
                    } catch (e: Exception) {
                        val receivedAny = text.isNotEmpty() || reasoning.isNotEmpty() || calls.isNotEmpty()
                        if (!receivedAny && attempt < MAX_ORGANIZER_STREAM_ATTEMPTS && AiClient.isRetryableError(e)) {
                            emit(Event.StatsUpdated("Reconnecting ($attempt/${MAX_ORGANIZER_STREAM_ATTEMPTS - 1})…", filesRead, filesWritten, filesMoved, filesDeleted))
                            delay(attempt * 1500L)
                            continue
                        }
                        streamError = e.message ?: "Connection failed while organizing."
                        break
                    }
                }

                emit(Event.StepUpdated(stepMessage.id) { it.copy(isStreaming = false) })

                if (streamError != null) {
                    emit(Event.StepUpdated(stepMessage.id) {
                        it.copy(
                            text = it.text.ifBlank { "Connection error." } + "\n\n⚠ $streamError",
                            isError = true,
                            toolChips = it.toolChips.map { chip ->
                                if (chip.status == ToolStatus.RUNNING) chip.copy(status = ToolStatus.ERROR) else chip
                            }
                        )
                    })
                    emit(Event.Failed(streamError))
                    return@flow
                }

                val sortedCalls = calls.entries.sortedBy { it.key }
                val toolCalls = sortedCalls.mapIndexed { position, (index, c) ->
                    val id = c.id.ifBlank { "org_r${round}_${index}_$position" }
                    val name = c.name.ifBlank { "unknown_tool" }
                    val extra = c.extraContent ?: if (position == 0) deltaExtraContent else null
                    ToolCall(id, "function", FunctionCall(name, c.arguments.toString()), extraContent = extra)
                }

                if (toolCalls.isEmpty() && text.isBlank()) {
                    val summary = buildSummary(filesRead, filesWritten, filesMoved, filesDeleted)
                    emit(Event.Completed(summary))
                    return@flow
                }

                apiMessages.add(
                    ChatMessage(
                        role = "assistant",
                        content = text.toString().ifBlank { null },
                        toolCalls = toolCalls.ifEmpty { null },
                        extraContent = if (toolCalls.isEmpty()) deltaExtraContent else null
                    )
                )

                if (toolCalls.isEmpty()) {
                    val summary = buildSummary(filesRead, filesWritten, filesMoved, filesDeleted)
                    emit(Event.Completed(summary))
                    return@flow
                }

                toolCalls.forEachIndexed { position, call ->
                    val outcome = executeOrganizerTool(workspace, call)
                    if (!outcome.result.startsWith("Error")) {
                        when (call.function.name) {
                            ToolRegistry.READ_FILE, ToolRegistry.SEARCH_IN_FILES -> filesRead++
                            ToolRegistry.WRITE_FILE, ToolRegistry.PATCH_FILE -> filesWritten++
                            ToolRegistry.MOVE_FILE -> filesMoved++
                            ToolRegistry.DELETE_FILE -> filesDeleted++
                        }
                    }
                    apiMessages.add(ChatMessage(role = "tool", content = outcome.result.ifEmpty { "(empty)" }, toolCallId = call.id))

                    emit(Event.StepUpdated(stepMessage.id) { msg ->
                        val updated = msg.toolChips.toMutableList()
                        val targetIdx = if (position < updated.size) position else updated.indexOfFirst {
                            it.toolName == call.function.name && it.status == ToolStatus.RUNNING
                        }
                        if (targetIdx >= 0) {
                            val existing = updated[targetIdx]
                            val isErr = outcome.result.startsWith("Error")
                            val code = outcome.codeContent ?: existing.codePreview
                            updated[targetIdx] = existing.copy(
                                status = if (isErr) ToolStatus.ERROR else ToolStatus.DONE,
                                detail = if (isErr) outcome.result else existing.detail,
                                codePreview = code,
                                lineCount = code?.let(::countLines) ?: existing.lineCount
                            )
                        }
                        msg.copy(toolChips = updated)
                    })

                    val phaseLabel = when {
                        filesWritten > 0 || filesMoved > 0 || filesDeleted > 0 -> "Reorganizing files…"
                        filesRead > 0 -> "Reading & understanding project…"
                        else -> "Scanning structure…"
                    }
                    emit(Event.StatsUpdated(phaseLabel, filesRead, filesWritten, filesMoved, filesDeleted))
                }
            }

            emit(Event.Completed(buildSummary(filesRead, filesWritten, filesMoved, filesDeleted)))
        } finally {
            client.close()
        }
    }

    private data class ToolOutcome(val result: String, val codeContent: String? = null)

    private suspend fun executeOrganizerTool(workspace: WorkspaceEngine, call: ToolCall): ToolOutcome {
        val args = runCatching { JSONObject(call.function.arguments.ifBlank { "{}" }) }.getOrNull()
        return try {
            when (call.function.name) {
                ToolRegistry.LIST_FILES -> {
                    ToolOutcome(workspace.listFilesAsText(args?.optString("path").orEmpty()))
                }
                ToolRegistry.SEARCH_IN_FILES -> {
                    val query = args?.optString("query").orEmpty()
                    val path = args?.optString("path").orEmpty()
                    ToolOutcome(workspace.searchInFiles(query, path))
                }
                ToolRegistry.READ_FILE -> {
                    val path = args?.optString("path").orEmpty()
                    val content = workspace.readFile(path)
                    ToolOutcome(content, if (content.startsWith("Error")) null else content)
                }
                ToolRegistry.PATCH_FILE -> {
                    val path = args?.optString("path").orEmpty()
                    val search = args?.optString("search").orEmpty()
                    val replace = args?.optString("replace").orEmpty()
                    val result = workspace.patchFile(path, search, replace)
                    val updated = runCatching { workspace.readFile(path) }.getOrNull()
                    ToolOutcome(result, updated ?: replace)
                }
                ToolRegistry.WRITE_FILE -> {
                    val path = args?.optString("path").orEmpty()
                    val content = args?.optString("content").orEmpty()
                    val result = workspace.writeFile(path, content)
                    ToolOutcome(result, content)
                }
                ToolRegistry.MOVE_FILE -> {
                    val fromPath = args?.optString("fromPath").orEmpty().trim()
                    val toPath = args?.optString("toPath").orEmpty().trim()
                    if (fromPath.isBlank() || toPath.isBlank()) {
                        return ToolOutcome("Error: fromPath and toPath are required")
                    }
                    if (fromPath == toPath) {
                        return ToolOutcome("No-op: source and destination are identical ($toPath)")
                    }
                    val content = workspace.readFile(fromPath)
                    workspace.writeFile(toPath, content)
                    workspace.deleteFile(fromPath)
                    ToolOutcome("Moved $fromPath -> $toPath", content)
                }
                ToolRegistry.DELETE_FILE -> {
                    val path = args?.optString("path").orEmpty()
                    ToolOutcome(workspace.deleteFile(path))
                }
                else -> ToolOutcome("Error: unsupported tool ${call.function.name}")
            }
        } catch (e: Exception) {
            ToolOutcome("Error executing ${call.function.name}: ${e.message}")
        }
    }

    private fun buildSummary(read: Int, written: Int, moved: Int, deleted: Int): String {
        val parts = buildList {
            if (read > 0) add("read $read")
            if (moved > 0) add("moved $moved")
            if (written > 0) add("updated $written")
            if (deleted > 0) add("removed $deleted")
        }
        return if (parts.isEmpty()) "Analysis complete — project structure looks clean."
        else "Reorganization complete (${parts.joinToString(" · ")})."
    }

    private fun countLines(text: String): Int =
        if (text.isEmpty()) 0 else text.count { it == '\n' } + 1

    private fun extractPartialJsonString(partialJson: String, field: String): String? {
        val keyRegex = Regex("\"${Regex.escape(field)}\"\\s*:\\s*\"")
        val match = keyRegex.find(partialJson) ?: return null
        var i = match.range.last + 1
        val out = StringBuilder()
        while (i < partialJson.length) {
            val ch = partialJson[i]
            if (ch == '"') return out.toString()
            if (ch == '\\') {
                if (i + 1 >= partialJson.length) break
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
                            hex.toIntOrNull(16)?.let { out.append(it.toChar()) }
                            i += 6
                        } else break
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
        calls: LinkedHashMap<Int, PendingCall>,
        part: ChunkToolCall
    ): PendingCall {
        val incomingId = part.id?.takeIf { it.isNotBlank() }
        if (incomingId != null) {
            calls.values.find { it.id == incomingId }?.let { return it }
            val idx = part.index
            if (idx != null) {
                val existing = calls[idx]
                if (existing == null || existing.id.isBlank()) {
                    return calls.getOrPut(idx) { PendingCall() }
                }
            }
            val nextKey = (calls.keys.maxOrNull() ?: -1) + 1
            return calls.getOrPut(nextKey) { PendingCall() }
        }

        val idx = part.index
        if (idx != null) {
            val existing = calls[idx]
            val incomingName = part.function?.name?.takeIf { it.isNotBlank() }
            if (existing != null && incomingName != null && existing.name.isNotBlank() &&
                existing.arguments.toString().trim().endsWith("}")
            ) {
                val nextKey = (calls.keys.maxOrNull() ?: -1) + 1
                return calls.getOrPut(nextKey) { PendingCall() }
            }
            return calls.getOrPut(idx) { PendingCall() }
        }

        val lastKey = calls.keys.lastOrNull()
        if (lastKey != null) {
            val last = calls[lastKey]!!
            val incomingName = part.function?.name?.takeIf { it.isNotBlank() }
            if (incomingName != null && last.name.isNotBlank() &&
                last.arguments.toString().trim().endsWith("}")
            ) {
                return calls.getOrPut(lastKey + 1) { PendingCall() }
            }
            return last
        }
        return calls.getOrPut(0) { PendingCall() }
    }

    private class PendingCall {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
        var extraContent: JsonElement? = null
    }
}
