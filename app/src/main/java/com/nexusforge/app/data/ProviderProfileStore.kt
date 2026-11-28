package com.nexusforge.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** On-disk shape — the key is encrypted, never written in plaintext. */
@Serializable
private data class PersistedProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val encryptedApiKey: String,
    val model: String,
    val models: List<String> = emptyList(),
    val createdAt: Long,
    val lastUsedAt: Long
)

class ProviderProfileStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val file = File(context.filesDir, "provider_profiles.json")
    private val listSerializer = ListSerializer(PersistedProfile.serializer())
    private val lock = Any()

    suspend fun list(): List<ProviderProfile> = withContext(Dispatchers.IO) {
        synchronized(lock) { readAll() }.map { it.toRuntime() }.sortedByDescending { it.lastUsedAt }
    }

    suspend fun get(id: String): ProviderProfile? = withContext(Dispatchers.IO) {
        synchronized(lock) { readAll() }.find { it.id == id }?.toRuntime()
    }

    suspend fun create(
        name: String,
        baseUrl: String,
        apiKey: String,
        model: String,
        models: List<String> = emptyList()
    ): ProviderProfile = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val normalizedModels = normalizeModels(model, models)
        val activeModel = model.trim().ifBlank { normalizedModels.firstOrNull().orEmpty() }
        val persisted = PersistedProfile(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { SettingsStore.providerLabel(baseUrl) },
            baseUrl = baseUrl.trim().trimEnd('/'),
            encryptedApiKey = SecureCrypto.encrypt(apiKey.trim()),
            model = activeModel,
            models = normalizedModels,
            createdAt = now,
            lastUsedAt = now
        )
        synchronized(lock) { writeAll(readAll() + persisted) }
        persisted.toRuntime()
    }

    /** Blank [apiKey] keeps the previously saved key rather than wiping it. */
    suspend fun update(
        id: String,
        name: String,
        baseUrl: String,
        apiKey: String,
        model: String,
        models: List<String> = emptyList()
    ) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            writeAll(readAll().map {
                if (it.id != id) it else {
                    val normalizedModels = normalizeModels(model, models.ifEmpty { it.models })
                    val activeModel = model.trim().ifBlank { normalizedModels.firstOrNull() ?: it.model }
                    it.copy(
                        name = name.trim().ifBlank { it.name },
                        baseUrl = baseUrl.trim().trimEnd('/'),
                        encryptedApiKey = if (apiKey.isBlank()) it.encryptedApiKey else SecureCrypto.encrypt(apiKey.trim()),
                        model = activeModel,
                        models = normalizeModels(activeModel, normalizedModels)
                    )
                }
            })
        }
    }

    suspend fun setActiveModel(id: String, model: String): ProviderProfile? = withContext(Dispatchers.IO) {
        val cleaned = model.trim()
        if (cleaned.isBlank()) return@withContext null
        synchronized(lock) {
            val updated = readAll().map { profile ->
                if (profile.id != id) profile else {
                    profile.copy(
                        model = cleaned,
                        models = normalizeModels(cleaned, profile.models),
                        lastUsedAt = System.currentTimeMillis()
                    )
                }
            }
            writeAll(updated)
            updated.find { it.id == id }?.toRuntime()
        }
    }

    suspend fun addModel(id: String, model: String): ProviderProfile? = withContext(Dispatchers.IO) {
        val cleaned = model.trim()
        if (cleaned.isBlank()) return@withContext null
        synchronized(lock) {
            val updated = readAll().map { profile ->
                if (profile.id != id) profile else {
                    val nextList = (profile.models + profile.model + cleaned)
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                    profile.copy(
                        model = profile.model.ifBlank { cleaned },
                        models = nextList
                    )
                }
            }
            writeAll(updated)
            updated.find { it.id == id }?.toRuntime()
        }
    }

    suspend fun removeModel(id: String, model: String): ProviderProfile? = withContext(Dispatchers.IO) {
        val target = model.trim()
        synchronized(lock) {
            val updated = readAll().map { profile ->
                if (profile.id != id) profile else {
                    val remaining = (listOf(profile.model) + profile.models)
                        .map { it.trim() }
                        .filter { it.isNotBlank() && it != target }
                        .distinct()
                    if (remaining.isEmpty()) {
                        profile // Always keep at least one model
                    } else {
                        profile.copy(
                            model = if (profile.model == target) remaining.first() else profile.model,
                            models = remaining
                        )
                    }
                }
            }
            writeAll(updated)
            updated.find { it.id == id }?.toRuntime()
        }
    }

    suspend fun touch(id: String): ProviderProfile? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val updated = readAll().map { if (it.id == id) it.copy(lastUsedAt = System.currentTimeMillis()) else it }
            writeAll(updated)
            updated.find { it.id == id }?.toRuntime()
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        synchronized(lock) { writeAll(readAll().filterNot { it.id == id }) }
    }

    private fun normalizeModels(primary: String, extras: List<String>): List<String> =
        (listOf(primary) + extras)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

    private fun PersistedProfile.toRuntime(): ProviderProfile {
        val allModels = normalizeModels(model, models)
        val activeModel = model.trim().ifBlank { allModels.firstOrNull().orEmpty() }
        return ProviderProfile(
            id = id,
            name = name,
            baseUrl = baseUrl,
            apiKey = SecureCrypto.decrypt(encryptedApiKey),
            model = activeModel,
            models = allModels,
            createdAt = createdAt,
            lastUsedAt = lastUsedAt
        )
    }

    private fun readAll(): List<PersistedProfile> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString(listSerializer, file.readText()) }.getOrDefault(emptyList())
    }

    private fun writeAll(profiles: List<PersistedProfile>) {
        file.writeText(json.encodeToString(listSerializer, profiles))
    }
}
