package com.nexusforge.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusforge.app.data.AppSettings
import com.nexusforge.app.data.Project
import com.nexusforge.app.data.ProjectSource
import com.nexusforge.app.data.ProviderPreset
import com.nexusforge.app.data.ProviderProfile
import com.nexusforge.app.data.SettingsStore
import com.nexusforge.app.data.ThemeMode
import com.nexusforge.app.ui.theme.ErrorRed
import com.nexusforge.app.ui.theme.MonoFamily
import com.nexusforge.app.ui.theme.SuccessGreen
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings?,
    activeProject: Project?,
    providerProfiles: List<ProviderProfile>,
    activeProviderProfileId: String?,
    onSaveCapabilities: (Boolean, Boolean) -> Unit,
    onToggleDeepThink: (Boolean) -> Unit = {},
    onSaveGeneration: (Float, Int) -> Unit,
    onOpenProjectPicker: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSelectProvider: (ProviderProfile) -> Unit,
    onSelectProviderAndModel: (ProviderProfile, String) -> Unit = { p, _ -> onSelectProvider(p) },
    onAddModelsToProvider: (String, String) -> Unit = { _, _ -> },
    onRemoveModelFromProvider: (String, String) -> Unit = { _, _ -> },
    onQuickAddPreset: (ProviderPreset) -> Unit = { _ -> },
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderProfile) -> Unit,
    onDeleteProvider: (ProviderProfile) -> Unit
) {
    if (settings == null) return

    var filesEnabled by remember(settings.capabilities) { mutableStateOf(settings.capabilities.fileReadWriteEnabled) }
    var zipEnabled by remember(settings.capabilities) { mutableStateOf(settings.capabilities.zipEnabled) }
    var temperature by remember(settings.temperature) { mutableStateOf(settings.temperature) }
    var maxTokens by remember(settings.maxOutputTokens) { mutableStateOf(settings.maxOutputTokens.toString()) }
    var addModelsForProfile by remember { mutableStateOf<ProviderProfile?>(null) }
    var addModelsInput by remember { mutableStateOf("") }

    val activeProfile = remember(providerProfiles, activeProviderProfileId) {
        providerProfiles.find { it.id == activeProviderProfileId }
    }
    val isProviderReady = activeProfile != null &&
        (activeProfile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(activeProfile.baseUrl))

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Quick Environment Overview Header
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth().testTag("settings_overview_card")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OverviewStatusTile(
                        title = "Project",
                        value = activeProject?.name ?: "None",
                        dotColor = if (activeProject != null) MaterialTheme.colorScheme.primary else ErrorRed,
                        modifier = Modifier.weight(1f).clickable(onClick = onOpenProjectPicker)
                    )
                    OverviewStatusTile(
                        title = "AI Engine",
                        value = activeProfile?.model ?: "Not configured",
                        dotColor = if (isProviderReady) SuccessGreen else ErrorRed,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Appearance segmented pill selector
        item {
            SettingsSectionCard(
                icon = Icons.Default.Palette,
                title = "Appearance",
                subtitle = "Theme preference across Chat, Workspace, and Organizer"
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThemeSegmentButton(
                            label = "System",
                            icon = Icons.Default.BrightnessAuto,
                            selected = settings.themeMode == ThemeMode.SYSTEM,
                            onClick = { onSetThemeMode(ThemeMode.SYSTEM) },
                            modifier = Modifier.weight(1f).testTag("theme_system")
                        )
                        ThemeSegmentButton(
                            label = "Light",
                            icon = Icons.Default.LightMode,
                            selected = settings.themeMode == ThemeMode.LIGHT,
                            onClick = { onSetThemeMode(ThemeMode.LIGHT) },
                            modifier = Modifier.weight(1f).testTag("theme_light")
                        )
                        ThemeSegmentButton(
                            label = "Dark",
                            icon = Icons.Default.DarkMode,
                            selected = settings.themeMode == ThemeMode.DARK,
                            onClick = { onSetThemeMode(ThemeMode.DARK) },
                            modifier = Modifier.weight(1f).testTag("theme_dark")
                        )
                    }
                }
            }
        }

        // Active Project
        item {
            SettingsSectionCard(
                icon = Icons.Default.FolderOpen,
                title = "Active Project",
                subtitle = "Target workspace for Chat and Organizer"
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenProjectPicker)
                        .testTag("settings_project_card")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                imageVector = if (activeProject?.source is ProjectSource.AttachedFolder) Icons.Default.FolderOpen else Icons.Default.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(7.dp).size(18.dp)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = activeProject?.name ?: "No project selected",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when (activeProject?.source) {
                                    is ProjectSource.AttachedFolder -> "Attached device folder"
                                    is ProjectSource.Sandbox -> "Private app sandbox"
                                    else -> "Tap to choose or create a project"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Switch project",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // AI Providers
        item {
            SettingsSectionCard(
                icon = Icons.Default.Bolt,
                title = "AI Providers & Models",
                subtitle = "Configure providers with multiple models — tap any model to switch"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    providerProfiles.forEach { profile ->
                        ProviderSettingsRow(
                            profile = profile,
                            isActive = profile.id == activeProviderProfileId,
                            onClick = { onSelectProvider(profile) },
                            onSelectModel = { model -> onSelectProviderAndModel(profile, model) },
                            onRemoveModel = { model -> onRemoveModelFromProvider(profile.id, model) },
                            onRequestAddModel = {
                                addModelsForProfile = profile
                                addModelsInput = ""
                            },
                            onEdit = { onEditProvider(profile) },
                            onDelete = { onDeleteProvider(profile) }
                        )
                    }

                    Text(
                        text = "Quick-add provider (preset link & starter models)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(SettingsStore.PROVIDER_CATALOG) { preset ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .clickable { onQuickAddPreset(preset) }
                                    .testTag("settings_preset_${preset.name.lowercase().replace(" ", "_")}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onAddProvider)
                            .testTag("settings_add_provider")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Add custom provider",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Agent Capabilities
        item {
            SettingsSectionCard(
                icon = Icons.Default.Security,
                title = "Agent Capabilities",
                subtitle = "Control reasoning depth and tools the coding agent can invoke"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CapabilityToggleTile(
                        title = "Deep Think reasoning",
                        description = "Show collapsible step-by-step thought process and enable extended reasoning streams.",
                        checked = settings.deepThinkEnabled,
                        onCheckedChange = onToggleDeepThink
                    )
                    CapabilityToggleTile(
                        title = "File read / write",
                        description = "Turn off to make the agent chat-only without modifying files.",
                        checked = filesEnabled,
                        onCheckedChange = { filesEnabled = it; onSaveCapabilities(it, zipEnabled) }
                    )
                    CapabilityToggleTile(
                        title = "ZIP archive export",
                        description = "Allow the agent to package and export project archives.",
                        checked = zipEnabled,
                        onCheckedChange = { zipEnabled = it; onSaveCapabilities(filesEnabled, it) }
                    )
                }
            }
        }

        // Generation Tuning
        item {
            SettingsSectionCard(
                icon = Icons.Default.Tune,
                title = "Generation Tuning",
                subtitle = "Sampling presets and token output limits"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Temperature", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "%.2f".format(temperature),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFamily,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TempPresetChip("Precise", 0.0f, temperature) {
                            temperature = 0.0f
                            onSaveGeneration(0.0f, maxTokens.toIntOrNull() ?: 8192)
                        }
                        TempPresetChip("Balanced", 0.2f, temperature) {
                            temperature = 0.2f
                            onSaveGeneration(0.2f, maxTokens.toIntOrNull() ?: 8192)
                        }
                        TempPresetChip("Creative", 0.7f, temperature) {
                            temperature = 0.7f
                            onSaveGeneration(0.7f, maxTokens.toIntOrNull() ?: 8192)
                        }
                    }

                    Slider(
                        value = temperature,
                        onValueChange = { temperature = it },
                        valueRange = 0f..1f,
                        onValueChangeFinished = { onSaveGeneration(temperature, maxTokens.toIntOrNull() ?: 8192) }
                    )

                    OutlinedTextField(
                        value = maxTokens,
                        onValueChange = { maxTokens = it.filter(Char::isDigit) },
                        label = { Text("Max output tokens") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onSaveGeneration(temperature, maxTokens.toIntOrNull() ?: 8192) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save generation settings")
                    }
                }
            }
        }
    }

    addModelsForProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { addModelsForProfile = null },
            title = { Text("Add models to ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter one or more model IDs separated by commas so you can switch between them in Chat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = addModelsInput,
                        onValueChange = { addModelsInput = it },
                        label = { Text("Model IDs") },
                        placeholder = { Text("gemini-4-hydrogen, gemini-3.8-flash") },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("settings_add_models_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddModelsToProvider(target.id, addModelsInput)
                        addModelsForProfile = null
                    },
                    enabled = addModelsInput.isNotBlank()
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { addModelsForProfile = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun OverviewStatusTile(
    title: String,
    value: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(color = dotColor, shape = CircleShape, modifier = Modifier.size(7.dp)) {}
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ThemeSegmentButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CapabilityToggleTile(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun TempPresetChip(
    label: String,
    preset: Float,
    current: Float,
    onClick: () -> Unit
) {
    val selected = abs(current - preset) < 0.04f
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text("$label (${"%.1f".format(preset)})", style = MaterialTheme.typography.labelSmall) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            selectedLabelColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(9.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(7.dp).size(17.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderSettingsRow(
    profile: ProviderProfile,
    isActive: Boolean,
    onClick: () -> Unit,
    onSelectModel: (String) -> Unit,
    onRemoveModel: (String) -> Unit,
    onRequestAddModel: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isReady = profile.apiKey.isNotBlank() || SettingsStore.isKeylessLocal(profile.baseUrl)
    val models = profile.effectiveModels

    Surface(
        color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = if (isReady) SuccessGreen else ErrorRed,
                    shape = CircleShape,
                    modifier = Modifier.size(8.dp)
                ) {}
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isActive) {
                            Text(
                                text = "Active",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(
                        text = "${SettingsStore.providerLabel(profile.baseUrl)} · ${models.size} ${if (models.size == 1) "model" else "models"}" +
                            if (!isReady) " · needs API key" else "",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFamily,
                        fontSize = 10.5.sp,
                        color = if (isReady) MaterialTheme.colorScheme.onSurfaceVariant else ErrorRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Provider actions", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Add models") },
                            leadingIcon = { Icon(Icons.Default.Add, null) },
                            onClick = { menuOpen = false; onRequestAddModel() }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit key / URL / models") },
                            leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                            onClick = { menuOpen = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }

            // Multi-model chips row: tap any model to switch active model, or + Model to append more
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(end = 8.dp)
            ) {
                models.forEach { modelId ->
                    val isSelectedModel = isActive && modelId == profile.model
                    Surface(
                        color = if (isSelectedModel) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        },
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSelectedModel) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.clickable { onSelectModel(modelId) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isSelectedModel) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = modelId,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFamily,
                                fontSize = 10.sp,
                                color = if (isSelectedModel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (models.size > 1) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove $modelId",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clickable { onRemoveModel(modelId) }
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.clickable(onClick = onRequestAddModel)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Model",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
