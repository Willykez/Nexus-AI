package com.nexusforge.app.data.history

import com.nexusforge.app.data.ChatMessage
import kotlinx.serialization.Serializable

@Serializable
data class PersistedToolChip(
    val toolName: String,
    val path: String? = null,
    val status: String = "DONE",
    val codePreview: String? = null,
    val lineCount: Int? = null
)

/** One rendered turn, kept simple enough to redraw a session instantly on resume. */
@Serializable
data class PersistedMessage(
    val role: String, // "user" | "assistant"
    val text: String,
    val toolSummaries: List<String> = emptyList(), // e.g. "write_file Task.kt — done"
    val isError: Boolean = false,
    val isInterrupted: Boolean = false,
    val reasoningText: String = "",
    val toolChips: List<PersistedToolChip> = emptyList(),
    val modelLabel: String? = null,
    val timestamp: Long? = null
)

/**
 * A full, resumable conversation: the raw OpenAI-wire history (so the model keeps its context
 * on resume) plus a lightweight rendered form (so the UI doesn't need to replay tool-call
 * reconstruction just to show past bubbles).
 */
@Serializable
data class ChatSession(
    val id: String,
    val title: String,
    val providerLabel: String,
    val projectLabel: String,
    val projectId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val apiMessages: List<ChatMessage>,
    val renderedMessages: List<PersistedMessage>
)

@Serializable
data class ChatSessionSummary(
    val id: String,
    val title: String,
    val providerLabel: String,
    val projectLabel: String,
    val updatedAt: Long
)
