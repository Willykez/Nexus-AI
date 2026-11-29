package com.nexusforge.app.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "nexus_forge_settings")

data class ProviderPreset(
    val name: String,
    val baseUrl: String,
    val models: List<String>,
    val requiresKey: Boolean = true
)

data class AppSettings(
    val capabilities: CapabilityFlags,
    val temperature: Float,
    val maxOutputTokens: Int,
    val themeMode: ThemeMode,
    val deepThinkEnabled: Boolean = true,
    /** Which Project (see ProjectStore) to reopen on cold start — not a workspace itself. */
    val lastActiveProjectId: String?,
    /** Which saved ProviderProfile to reopen on cold start. */
    val lastActiveProviderProfileId: String?
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val filesEnabled = booleanPreferencesKey("files_enabled")
        val zipEnabled = booleanPreferencesKey("zip_enabled")
        val temperature = stringPreferencesKey("temperature")
        val maxTokens = stringPreferencesKey("max_tokens")
        val themeMode = stringPreferencesKey("theme_mode") // "system" | "light" | "dark"
        val deepThinkEnabled = booleanPreferencesKey("deep_think_enabled")
        val lastActiveProjectId = stringPreferencesKey("last_active_project_id")
        val lastActiveProviderProfileId = stringPreferencesKey("last_active_provider_profile_id")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            capabilities = CapabilityFlags(
                fileReadWriteEnabled = prefs[Keys.filesEnabled] ?: true,
                zipEnabled = prefs[Keys.zipEnabled] ?: true
            ),
            temperature = prefs[Keys.temperature]?.toFloatOrNull() ?: 0.2f,
            maxOutputTokens = prefs[Keys.maxTokens]?.toIntOrNull() ?: 16384,
            themeMode = when (prefs[Keys.themeMode]) {
                "light" -> ThemeMode.LIGHT
                "dark" -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            },
            deepThinkEnabled = prefs[Keys.deepThinkEnabled] ?: true,
            lastActiveProjectId = prefs[Keys.lastActiveProjectId],
            lastActiveProviderProfileId = prefs[Keys.lastActiveProviderProfileId]
        )
    }

    suspend fun saveThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.themeMode] = when (mode) {
                ThemeMode.LIGHT -> "light"
                ThemeMode.DARK -> "dark"
                ThemeMode.SYSTEM -> "system"
            }
        }
    }

    suspend fun saveDeepThinkEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.deepThinkEnabled] = enabled
        }
    }

    suspend fun saveCapabilities(fileReadWrite: Boolean, zip: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.filesEnabled] = fileReadWrite
            prefs[Keys.zipEnabled] = zip
        }
    }

    suspend fun saveGenerationParams(temperature: Float, maxTokens: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.temperature] = temperature.toString()
            prefs[Keys.maxTokens] = maxTokens.toString()
        }
    }

    suspend fun saveLastActiveProject(id: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.lastActiveProjectId] = id }
    }

    suspend fun saveLastActiveProviderProfile(id: String) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.lastActiveProviderProfileId] = id }
    }

    companion object {
        val PROVIDER_CATALOG = listOf(
            ProviderPreset(
                name = "OpenAI",
                baseUrl = "https://api.openai.com/v1",
                models = listOf("gpt-4.1", "gpt-4o", "gpt-4o-mini", "o3-mini")
            ),
            ProviderPreset(
                name = "Gemini",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
                models = listOf(
                    "gemini-4-hydrogen",
                    "gemini-4-neon",
                    "gemini-4-carbon",
                    "gemini-3.8-flash",
                    "gemini-3.5-flash-lite"
                )
            ),
            ProviderPreset(
                name = "DeepSeek",
                baseUrl = "https://api.deepseek.com/v1",
                models = listOf("deepseek-chat", "deepseek-reasoner")
            ),
            ProviderPreset(
                name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                models = listOf(
                    "google/gemini-4-hydrogen",
                    "google/gemini-3.8-flash",
                    "anthropic/claude-sonnet-4",
                    "openai/gpt-4.1",
                    "deepseek/deepseek-r1"
                )
            ),
            ProviderPreset(
                name = "Groq",
                baseUrl = "https://api.groq.com/openai/v1",
                models = listOf(
                    "llama-3.3-70b-versatile",
                    "deepseek-r1-distill-llama-70b",
                    "qwen-qwq-32b"
                )
            ),
            ProviderPreset(
                name = "Mistral",
                baseUrl = "https://api.mistral.ai/v1",
                models = listOf("codestral-latest", "mistral-large-latest", "mistral-small-latest")
            ),
            ProviderPreset(
                name = "Together AI",
                baseUrl = "https://api.together.xyz/v1",
                models = listOf(
                    "Qwen/Qwen2.5-Coder-32B-Instruct",
                    "deepseek-ai/DeepSeek-R1",
                    "meta-llama/Llama-3.3-70B-Instruct-Turbo"
                )
            ),
            ProviderPreset(
                name = "xAI Grok",
                baseUrl = "https://api.x.ai/v1",
                models = listOf("grok-3", "grok-3-mini", "grok-2-latest")
            ),
            ProviderPreset(
                name = "Perplexity",
                baseUrl = "https://api.perplexity.ai",
                models = listOf("sonar-pro", "sonar-reasoning-pro", "sonar")
            ),
            ProviderPreset(
                name = "Fireworks",
                baseUrl = "https://api.fireworks.ai/inference/v1",
                models = listOf(
                    "accounts/fireworks/models/deepseek-r1",
                    "accounts/fireworks/models/qwen2p5-coder-32b-instruct"
                )
            ),
            ProviderPreset(
                name = "Ollama (local)",
                baseUrl = "http://10.0.2.2:11434/v1",
                models = listOf("llama3.1", "qwen2.5-coder", "deepseek-r1"),
                requiresKey = false
            ),
            ProviderPreset(
                name = "LM Studio",
                baseUrl = "http://127.0.0.1:1234/v1",
                models = listOf("local-model"),
                requiresKey = false
            )
        )

        val PRESETS = PROVIDER_CATALOG.map { Triple(it.name, it.baseUrl, it.models.first()) }

        fun providerLabel(url: String): String = when {
            url.contains("openrouter", true) -> "OpenRouter"
            url.contains("groq", true) -> "Groq"
            url.contains("mistral", true) -> "Mistral"
            url.contains("together", true) -> "Together"
            url.contains("x.ai", true) -> "xAI"
            url.contains("perplexity", true) -> "Perplexity"
            url.contains("fireworks", true) -> "Fireworks"
            url.contains("deepseek", true) -> "DeepSeek"
            url.contains("generativelanguage", true) || url.contains("gemini", true) -> "Gemini"
            url.contains("ollama", true) || url.contains("11434") -> "Ollama"
            url.contains("1234") -> "LM Studio"
            url.contains("openai", true) -> "OpenAI"
            else -> runCatching { Uri.parse(url).host?.removePrefix("api.") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: "Custom"
        }

        /** Ollama, LM Studio, and other local hosts don't need a key to be considered "ready". */
        fun isKeylessLocal(url: String): Boolean =
            url.contains("10.0.2.2") || url.contains("127.0.0.1") || url.contains("localhost") ||
                url.contains("11434") || url.contains(":1234")
    }
}
