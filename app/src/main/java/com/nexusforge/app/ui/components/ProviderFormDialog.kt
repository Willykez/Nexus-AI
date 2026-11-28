package com.nexusforge.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.app.data.ProviderPreset
import com.nexusforge.app.data.ProviderProfile
import com.nexusforge.app.data.SettingsStore
import com.nexusforge.app.ui.theme.ErrorRed
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import kotlinx.coroutines.launch

/**
 * Streamlined multi-model provider editor:
 * - Pick any built-in provider preset (OpenAI, Gemini, DeepSeek, OpenRouter, Groq, Mistral, etc.)
 *   or enter a Custom Name + Base URL.
 * - Once Name & Link are set (or when editing an existing provider), they collapse into a neat
 *   summary header so only API Key and Multiple Models need attention.
 * - Supports adding multiple models (chips or comma-separated), selecting the default model,
 *   and testing/fetching live models from the endpoint's `/models` API.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderFormDialog(
    editing: ProviderProfile?,
    initialPreset: ProviderPreset? = null,
    onFetchModels: suspend (baseUrl: String, apiKey: String, existingProfileId: String?) -> Result<Pair<List<String>, Long>> = { _, _, _ ->
        Result.failure(IllegalStateException("Unavailable"))
    },
    onDismiss: () -> Unit,
    onSave: (name: String, baseUrl: String, apiKey: String, model: String, models: List<String>) -> Unit
) {
    val scope = rememberCoroutineScope()

    var name by remember(editing, initialPreset) {
        mutableStateOf(editing?.name ?: initialPreset?.name.orEmpty())
    }
    var baseUrl by remember(editing, initialPreset) {
        mutableStateOf(editing?.baseUrl ?: initialPreset?.baseUrl.orEmpty())
    }
    var editingIdentity by remember(editing, initialPreset) {
        mutableStateOf(editing == null && initialPreset == null)
    }

    var apiKey by remember(editing) { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }

    val startingModels = remember(editing, initialPreset) {
        when {
            editing != null -> editing.effectiveModels
            initialPreset != null -> initialPreset.models
            else -> emptyList()
        }
    }
    var modelsList by remember(editing, initialPreset) { mutableStateOf(startingModels) }
    var defaultModel by remember(editing, initialPreset) {
        mutableStateOf(editing?.model ?: initialPreset?.models?.firstOrNull().orEmpty())
    }
    var modelDraft by remember { mutableStateOf("") }

    var isFetching by remember { mutableStateOf(false) }
    var fetchMessage by remember { mutableStateOf<String?>(null) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var discoveredModels by remember { mutableStateOf<List<String>>(emptyList()) }

    fun addDraftModels() {
        val parsed = modelDraft.split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (parsed.isEmpty()) return
        val merged = (modelsList + parsed).distinct()
        modelsList = merged
        if (defaultModel.isBlank()) defaultModel = merged.first()
        modelDraft = ""
    }

    val effectiveCandidateModels = remember(modelsList, modelDraft) {
        val extras = modelDraft.split(',', '\n', ';').map { it.trim() }.filter { it.isNotBlank() }
        (modelsList + extras).distinct()
    }
    val resolvedDefault = defaultModel.trim().ifBlank { effectiveCandidateModels.firstOrNull().orEmpty() }
    val resolvedName = name.trim().ifBlank {
        if (baseUrl.isNotBlank()) SettingsStore.providerLabel(baseUrl) else ""
    }
    val canSave = baseUrl.isNotBlank() &&
        resolvedDefault.isNotBlank() &&
        (editing != null || apiKey.isNotBlank() || SettingsStore.isKeylessLocal(baseUrl))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (editing == null) "Add AI Provider" else "Edit Provider",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (editingIdentity) {
                        "Pick a provider or enter Name & Base URL, then configure API key & models."
                    } else {
                        "Update API key or manage models for this provider."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (editing == null) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SettingsStore.PROVIDER_CATALOG) { preset ->
                            val selected = baseUrl.equals(preset.baseUrl, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    name = preset.name
                                    baseUrl = preset.baseUrl
                                    modelsList = preset.models
                                    defaultModel = preset.models.firstOrNull().orEmpty()
                                    editingIdentity = false
                                    discoveredModels = emptyList()
                                    fetchMessage = null
                                    fetchError = null
                                },
                                label = { Text(preset.name, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                        item {
                            val isCustomSelected = editingIdentity && SettingsStore.PROVIDER_CATALOG.none {
                                it.baseUrl.equals(baseUrl, ignoreCase = true)
                            }
                            FilterChip(
                                selected = isCustomSelected,
                                onClick = {
                                    editingIdentity = true
                                    if (SettingsStore.PROVIDER_CATALOG.any { it.baseUrl.equals(baseUrl, ignoreCase = true) }) {
                                        name = ""
                                        baseUrl = ""
                                        modelsList = emptyList()
                                        defaultModel = ""
                                    }
                                },
                                label = { Text("Custom…", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                // Step 1: Name & Base URL (collapses into compact banner once set)
                if (editingIdentity || baseUrl.isBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Provider Name") },
                                placeholder = { Text("e.g. My Gateway, Work OpenAI") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("provider_name_input")
                            )
                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text("Base URL (OpenAI-compatible)") },
                                placeholder = { Text("https://api.example.com/v1") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFamily),
                                modifier = Modifier.fillMaxWidth().testTag("provider_url_input")
                            )
                            if (baseUrl.isNotBlank() && name.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { editingIdentity = false },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Lock Name & URL · Edit API & Models", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = resolvedName.ifBlank { "Custom Provider" },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = baseUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFamily,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { editingIdentity = true }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Name and URL", modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Step 2: API Key
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(
                            when {
                                editing != null -> "API Key (saved — blank keeps current)"
                                SettingsStore.isKeylessLocal(baseUrl) -> "API Key (optional for local host)"
                                else -> "API Key"
                            }
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("provider_apikey_input")
                )

                // Test Connection & Fetch Live Models from Endpoint
                if (baseUrl.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isFetching) return@OutlinedButton
                                isFetching = true
                                fetchMessage = null
                                fetchError = null
                                scope.launch {
                                    val result = onFetchModels(baseUrl, apiKey, editing?.id)
                                    isFetching = false
                                    result.onSuccess { (found, latencyMs) ->
                                        discoveredModels = found
                                        fetchMessage = "Connected (${latencyMs}ms) · ${found.size} models found"
                                        if (modelsList.isEmpty() && found.isNotEmpty()) {
                                            val starter = found.take(5)
                                            modelsList = starter
                                            if (defaultModel.isBlank()) defaultModel = starter.first()
                                        }
                                    }.onFailure { err ->
                                        fetchError = err.message ?: "Could not reach /models endpoint"
                                    }
                                }
                            },
                            enabled = !isFetching,
                            modifier = Modifier.fillMaxWidth().testTag("provider_fetch_models_button")
                        ) {
                            if (isFetching) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Checking endpoint & models…", style = MaterialTheme.typography.labelMedium)
                            } else {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Test Connection & Fetch Models", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    fetchMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                    }
                    fetchError?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = ErrorRed)
                    }
                }

                // Discovered models quick-pick chips
                if (discoveredModels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Discovered from server (tap to add):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(discoveredModels.take(30)) { modelId ->
                                val added = modelId in modelsList
                                FilterChip(
                                    selected = added,
                                    onClick = {
                                        if (added) {
                                            if (modelsList.size > 1) {
                                                modelsList = modelsList - modelId
                                                if (defaultModel == modelId) defaultModel = modelsList.firstOrNull().orEmpty()
                                            }
                                        } else {
                                            modelsList = (modelsList + modelId).distinct()
                                            if (defaultModel.isBlank()) defaultModel = modelId
                                        }
                                    },
                                    label = {
                                        Text(
                                            modelId,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonoFamily,
                                            fontSize = 10.5.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (added) Icons.Default.Check else Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                // Step 3: Multiple Models Input + Chips
                Text(
                    text = "Configured Models (${modelsList.size})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        placeholder = { Text("Add model ID (or comma-separated)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFamily),
                        modifier = Modifier.weight(1f).testTag("provider_model_input")
                    )
                    Button(
                        onClick = { addDraftModels() },
                        enabled = modelDraft.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("provider_add_model_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add model", modifier = Modifier.size(18.dp))
                    }
                }

                if (modelsList.isNotEmpty()) {
                    Text(
                        text = "Tap a model to set it as default · tap × to remove",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        modelsList.forEach { m ->
                            val isDefault = m == resolvedDefault
                            Surface(
                                color = if (isDefault) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isDefault) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.clickable { defaultModel = m }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isDefault) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = "Default model",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    Text(
                                        text = m,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFamily,
                                        fontSize = 11.sp,
                                        color = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (modelsList.size > 1) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove $m",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .clickable {
                                                    val next = modelsList - m
                                                    modelsList = next
                                                    if (defaultModel == m) defaultModel = next.firstOrNull().orEmpty()
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    "Keys are encrypted on-device with Android Keystore.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalModels = effectiveCandidateModels
                    val finalDefault = resolvedDefault
                    onSave(resolvedName, baseUrl, apiKey, finalDefault, finalModels)
                },
                enabled = canSave,
                modifier = Modifier.testTag("provider_save_button")
            ) {
                Text(if (editing == null) "Save Provider" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
