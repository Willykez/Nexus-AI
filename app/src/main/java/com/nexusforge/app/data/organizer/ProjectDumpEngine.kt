package com.nexusforge.app.data.organizer

import com.nexusforge.app.data.AiClient
import com.nexusforge.app.data.ChatMessage
import com.nexusforge.app.data.ChatRequest
import com.nexusforge.app.data.ChatResponseChunk
import com.nexusforge.app.data.ProviderConfig
import com.nexusforge.app.data.ToolChip
import com.nexusforge.app.data.ToolRegistry
import com.nexusforge.app.data.ToolStatus
import com.nexusforge.app.data.workspace.WorkspaceEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json

/**
 * The "dump a whole project in" mode: paste one giant blob of source, the model restructures
 * it into a real file tree, and this engine writes that tree through whichever WorkspaceEngine
 * is currently active (Sandbox or an AttachedFolder).
 */
class ProjectDumpEngine(private val providerConfig: ProviderConfig) {

    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    sealed class Progress {
        data class Thinking(val charsReceived: Int) : Progress()
        data class Parsed(val projectName: String, val fileCount: Int) : Progress()
        data class Writing(val log: LogLine, val chip: ToolChip? = null) : Progress()
        data class Failed(val message: String) : Progress()
        data class Done(val filesWritten: Int) : Progress()
    }

    fun organize(rawDump: String, workspace: WorkspaceEngine, nestInProjectSubfolder: Boolean = true): Flow<Progress> = flow {
        val client = AiClient(providerConfig)
        val prompt = """
            The user pasted an entire project's source below as one blob — multiple files
            concatenated together, possibly with filename markers, possibly without. Reconstruct
            it into a clean, modular, readable file tree.

            Respond with ONLY a JSON object of this exact shape, no prose, no markdown fences:
            {"projectName": "kebab-or-snake-case-name", "files": [{"path": "relative/path.ext", "content": "full file content"}]}

            Rules:
            - Every path is relative, forward-slash separated, no leading slash, no "..".
            - Organize files into logical folders (e.g. src/, ui/, data/, tests/) rather than dumping everything flat.
            - Preserve every file's full content accurately — do not summarize or truncate.
            - Infer sensible filenames/paths from context (package declarations, imports, comments)
              if the dump didn't label them itself.
            - projectName is a single clean folder name for the whole thing.
        """.trimIndent()

        val messages = listOf(
            ChatMessage(role = "system", content = prompt),
            ChatMessage(role = "user", content = rawDump)
        )
        val request = ChatRequest(
            model = providerConfig.model,
            messages = messages,
            tools = null,
            stream = true,
            maxTokens = 16384
        )

        val text = StringBuilder()
        try {
            client.streamChatCompletion(request).collect { raw ->
                val chunk = lenientJson.decodeFromString(ChatResponseChunk.serializer(), raw)
                chunk.choices.firstOrNull()?.delta?.content?.let {
                    text.append(it)
                    emit(Progress.Thinking(text.length))
                }
            }
        } catch (e: CancellationException) {
            client.close()
            throw e
        } catch (e: Exception) {
            emit(Progress.Failed(e.message ?: "Connection failed while organizing the project."))
            client.close()
            return@flow
        }
        client.close()

        val jsonObjectText = extractOutermostJsonObject(text.toString())
        val parsed = try {
            lenientJson.decodeFromString(ParsedProject.serializer(), jsonObjectText)
        } catch (_: Exception) {
            emit(Progress.Failed("The model's response wasn't valid JSON — try again, or split the paste into a smaller chunk."))
            return@flow
        }

        if (parsed.files.isEmpty()) {
            emit(Progress.Failed("No files were recognized in that paste."))
            return@flow
        }

        val cleanProjectName = parsed.projectName.ifBlank { "project" }
        emit(Progress.Parsed(cleanProjectName, parsed.files.size))

        val root = cleanProjectName.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        var writtenCount = 0

        for (file in parsed.files) {
            val cleanPath = file.path.trim().trimStart('/').replace('\\', '/')
            if (cleanPath.isBlank() || cleanPath.contains("..")) {
                emit(Progress.Writing(LogLine("Skipped unsafe path: '${file.path}'", isError = true)))
                continue
            }
            val fullPath = if (nestInProjectSubfolder) "$root/$cleanPath" else cleanPath
            val lines = if (file.content.isEmpty()) 0 else file.content.count { it == '\n' } + 1
            try {
                workspace.writeFile(fullPath, file.content)
                writtenCount++
                emit(
                    Progress.Writing(
                        log = LogLine("Wrote $fullPath"),
                        chip = ToolChip(
                            toolName = ToolRegistry.WRITE_FILE,
                            path = fullPath,
                            status = ToolStatus.DONE,
                            codePreview = file.content,
                            lineCount = lines
                        )
                    )
                )
            } catch (e: Exception) {
                emit(
                    Progress.Writing(
                        log = LogLine("Error writing $fullPath: ${e.message}", isError = true),
                        chip = ToolChip(
                            toolName = ToolRegistry.WRITE_FILE,
                            path = fullPath,
                            status = ToolStatus.ERROR,
                            detail = e.message
                        )
                    )
                )
            }
        }
        emit(Progress.Done(writtenCount))
    }

    private fun extractOutermostJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }
}
