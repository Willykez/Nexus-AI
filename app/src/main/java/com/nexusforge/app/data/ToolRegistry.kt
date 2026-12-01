package com.nexusforge.app.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Names + JSON-schema definitions for the four native tools every project source (Sandbox or
 * an AttachedFolder) understands. A disabled capability is left out of the list returned here
 * AND is re-checked at execution time by WorkspaceEngine callers — belt and suspenders, per the
 * "capability toggles are authoritative" invariant.
 */
object ToolRegistry {
    const val READ_FILE = "read_file"
    const val WRITE_FILE = "write_file"
    const val PATCH_FILE = "patch_file"
    const val SEARCH_IN_FILES = "search_in_files"
    const val LIST_FILES = "list_files"
    const val ZIP_PROJECT = "zip_project"
    const val MOVE_FILE = "move_file"
    const val DELETE_FILE = "delete_file"

    private fun schema(properties: Map<String, String>, required: List<String>): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            properties.forEach { (name, description) ->
                put(name, buildJsonObject {
                    put("type", "string")
                    put("description", description)
                })
            }
        })
        put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
    }

    private val readFileTool = Tool(function = FunctionDescription(
        READ_FILE, "Read a UTF-8 text file from the active project.",
        schema(mapOf("path" to "Relative path of the file, from the project root."), listOf("path"))
    ))

    private val writeFileTool = Tool(function = FunctionDescription(
        WRITE_FILE, "Create or completely replace a UTF-8 text file. Parent directories are created automatically. Always pass the FULL file content, never a partial diff.",
        schema(mapOf(
            "path" to "Relative path of the file, from the project root.",
            "content" to "Complete UTF-8 file content."
        ), listOf("path", "content"))
    ))

    private val patchFileTool = Tool(function = FunctionDescription(
        PATCH_FILE, "Surgically replace an exact existing code block in a file with new code. Faster and safer than rewriting long files.",
        schema(mapOf(
            "path" to "Relative path of the existing file.",
            "search" to "Exact multi-line text snippet currently in the file (must match uniquely).",
            "replace" to "Replacement text."
        ), listOf("path", "search", "replace"))
    ))

    private val searchInFilesTool = Tool(function = FunctionDescription(
        SEARCH_IN_FILES, "Search for a symbol, text, or pattern across project files and return matching file paths and line numbers.",
        schema(mapOf(
            "query" to "Text or symbol name to search for (case-insensitive).",
            "path" to "Optional relative directory or file path to narrow search."
        ), listOf("query"))
    ))

    private val listFilesTool = Tool(function = FunctionDescription(
        LIST_FILES, "List files and directories recursively in the active project.",
        schema(mapOf("path" to "Optional relative directory path. Empty or omitted means project root."), emptyList())
    ))

    private val zipProjectTool = Tool(function = FunctionDescription(
        ZIP_PROJECT, "Package the complete active project into a downloadable ZIP archive.",
        schema(mapOf("archiveName" to "Optional archive base name, without extension."), emptyList())
    ))

    private val moveFileTool = Tool(function = FunctionDescription(
        MOVE_FILE, "Move or rename a file within the project without changing its content. Creates parent directories automatically.",
        schema(mapOf(
            "fromPath" to "Current relative path of the file.",
            "toPath" to "New relative path of the file."
        ), listOf("fromPath", "toPath"))
    ))

    private val deleteFileTool = Tool(function = FunctionDescription(
        DELETE_FILE, "Delete an obsolete or relocated file from the project.",
        schema(mapOf("path" to "Relative path of the file to delete."), listOf("path"))
    ))

    /** Tools actually offered to the model this turn, respecting the user's capability toggles. */
    fun activeTools(flags: CapabilityFlags): List<Tool> = buildList {
        add(listFilesTool)
        add(searchInFilesTool)
        if (flags.fileReadWriteEnabled) {
            add(readFileTool)
            add(patchFileTool)
            add(writeFileTool)
            add(moveFileTool)
            add(deleteFileTool)
        }
        if (flags.zipEnabled) add(zipProjectTool)
    }

    /** Tools offered to the Organizer agent when restructuring an existing project. */
    fun organizerTools(): List<Tool> = listOf(
        listFilesTool,
        searchInFilesTool,
        readFileTool,
        patchFileTool,
        writeFileTool,
        moveFileTool,
        deleteFileTool
    )

    fun systemPrompt(
        flags: CapabilityFlags,
        projectSource: ProjectSource,
        projectTreeSnapshot: String? = null
    ): String {
        val toolNames = activeTools(flags).joinToString(", ") { it.function.name }
        val sourceNote = when (projectSource) {
            is ProjectSource.Sandbox ->
                "The project lives in a private sandbox. Nothing you do here can affect any real file outside it."
            is ProjectSource.AttachedFolder ->
                "The project is a REAL folder the user picked on their device (\"${projectSource.displayName}\"). " +
                    "Every write is a real, permanent change to their files — read before you overwrite, and don't " +
                    "touch files you weren't asked about."
        }
        val snapshotSection = if (!projectTreeSnapshot.isNullOrBlank()) {
            "\n\nCurrent project layout snapshot:\n$projectTreeSnapshot"
        } else ""
        return """
            You are Nexus, an expert autonomous AI coding agent embedded in an Android app. $sourceNote
            You have native tools to search code, inspect files, apply surgical patches (`patch_file`) or write full files (`write_file`), move/delete files, list the project tree, and export ZIP archives.
            All paths are relative to the project root — never use absolute paths or ".." segments.
            Workflow best practices:
            - Use `search_in_files` to quickly locate symbols or imports instead of guessing file paths.
            - Read a file before modifying it; prefer `patch_file` for targeted edits on existing files and `write_file` for new files or major rewrites.
            - Execute multi-step plans completely in one turn without pausing to ask or narrate future steps ("Let me create..." without calling the tool).
            - After tool calls finish, give a concise plain-language summary of what changed — no raw JSON or internal tool names in prose.
            Available tools: $toolNames.$snapshotSection
        """.trimIndent()
    }

    fun organizerSystemPrompt(projectName: String, projectSource: ProjectSource): String {
        val sourceNote = when (projectSource) {
            is ProjectSource.Sandbox -> "This is a private sandbox project named \"$projectName\"."
            is ProjectSource.AttachedFolder -> "This is a REAL attached folder named \"${projectSource.displayName}\" — be careful to preserve all working code."
        }
        return """
            You are Nexus Organizer, an expert software architect and coding agent. $sourceNote
            Your mission is to inspect, understand, and cleanly reorganize the project's directory and file structure so the codebase is modular, readable, and easy to navigate.

            Follow this strict workflow:
            1. First, call `list_files` to see the complete current project layout.
            2. Call `read_file` on the files in the project to understand their language, packages, imports, responsibilities, and coupling before moving or editing anything.
            3. Briefly state the structural issues you found and your reorganization plan in 2-4 concise bullet points.
            4. Reorganize the files carefully:
               - Use `move_file` when relocating a file cleanly without needing content edits.
               - Use `write_file` (with FULL file content, updating package names, imports, or splitting oversized files cleanly) followed by `delete_file` on the old obsolete path when files are moved/split.
               - Never delete a file before its replacement is written.
               - Never leave duplicate stale copies behind after moving files.
            5. At the end, summarize the improved structure clearly in plain prose.

            All paths are relative to the project root (no leading "/" or "..").
        """.trimIndent()
    }
}
