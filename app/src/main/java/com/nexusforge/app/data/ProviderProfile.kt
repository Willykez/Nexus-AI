package com.nexusforge.app.data

/**
 * A saved provider credential that can hold multiple configured models alongside one active
 * default [model], allowing seamless model switching in Chat without re-entering API keys.
 */
data class ProviderProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val models: List<String> = emptyList(),
    val createdAt: Long,
    val lastUsedAt: Long
) {
    val effectiveModels: List<String>
        get() = (listOf(model) + models)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

    fun toConfig(modelOverride: String? = null): ProviderConfig = ProviderConfig(
        baseUrl = baseUrl,
        apiKey = apiKey,
        model = modelOverride?.takeIf { it.isNotBlank() } ?: model
    )
}
