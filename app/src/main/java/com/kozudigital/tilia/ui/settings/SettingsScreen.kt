package com.kozudigital.tilia.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalContext
import com.kozudigital.tilia.ai.AiBackend
import com.kozudigital.tilia.ai.OnDeviceAvailability
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.ui.common.PaionDestination
import com.kozudigital.tilia.ui.common.PaionLoadingIndicator
import com.kozudigital.tilia.ui.common.PaionScaffold
import com.kozudigital.tilia.ui.common.triggerTabSwitchHaptic
import com.kozudigital.tilia.ui.theme.FitbitPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigate: (PaionDestination) -> Unit,
    onRevokeHealthPermission: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    PaionScaffold(
        currentRoute = PaionDestination.Settings.route,
        onNavigate = onNavigate,
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 2.sp,
            )
            Text(
                text = "Your tools,\nyour rules.",
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Black,
                fontSize = 44.sp,
                lineHeight = 46.sp,
            )
            Spacer(Modifier.height(24.dp))

            SectionCard(title = "AI backend") {
                BackendPicker(
                    current = state.config.backend,
                    onSelect = viewModel::setBackend,
                )
                if (state.config.backend == AiBackend.ON_DEVICE) {
                    OnDeviceStatusRow(
                        availability = state.onDeviceAvailability,
                        downloadMessage = state.onDeviceDownloadMessage,
                        onDownload = viewModel::downloadOnDeviceModel,
                        onRefresh = viewModel::refreshOnDeviceAvailability,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionCard(title = "AI model") {
                RowItem(
                    label = "OpenRouter API key",
                    value = maskedKey(state.config.apiKey),
                    trailing = {
                        IconButton(onClick = viewModel::openApiKeyDialog) {
                            Icon(Icons.Rounded.Edit, null)
                        }
                    },
                )
                ModelPickerRow(
                    current = state.config.model,
                    models = state.models,
                    loading = state.loadingModels,
                    onSelect = viewModel::setModel,
                    onRefresh = viewModel::refreshModels,
                )
                RowItem(
                    label = "Base URL",
                    value = state.config.baseUrl,
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionCard(title = "Sync") {
                FrequencyPicker(
                    current = state.syncFrequency,
                    onSelect = viewModel::setFrequency,
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionCard(title = "Feel") {
                FocusMetricPicker(
                    current = state.focusMetric,
                    onSelect = viewModel::setFocusMetric,
                )
                HapticsSlider(
                    intensity = state.hapticsIntensity,
                    onChange = viewModel::setHapticsIntensity,
                )
            }

            Spacer(Modifier.height(16.dp))
            SectionCard(title = "Data") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Export as JSON",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = state.exportStatus ?: "All metrics + generated insights.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = viewModel::export) {
                        Icon(Icons.Rounded.Download, null)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            DangerZone(
                onClearKey = viewModel::requestClear,
                onRevokeHealth = onRevokeHealthPermission,
            )

            Spacer(Modifier.height(120.dp))
        }
    }

    if (state.showApiKeyDialog) {
        ApiKeyDialog(
            initial = state.config.apiKey,
            onCancel = viewModel::closeApiKeyDialog,
            onSave = viewModel::saveApiKey,
        )
    }
    if (state.showClearConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::cancelClear,
            confirmButton = {
                TextButton(onClick = viewModel::confirmClear) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelClear) { Text("Cancel") }
            },
            title = { Text("Clear API key?") },
            text = { Text("Paion won't be able to generate new insights until you add one again.") },
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun RowItem(
    label: String,
    value: String,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
    }
}

/**
 * Two-pill segmented control for picking [AiBackend]. Changes are applied
 * immediately via [onSelect]; the pressed pill is primary-filled so it's
 * unmistakable which backend is active.
 */
@Composable
private fun BackendPicker(
    current: AiBackend,
    onSelect: (AiBackend) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BackendChip(
            label = "On-device",
            subtitle = "Gemini Nano",
            selected = current == AiBackend.ON_DEVICE,
            onClick = { onSelect(AiBackend.ON_DEVICE) },
            modifier = Modifier.weight(1f),
        )
        BackendChip(
            label = "Cloud",
            subtitle = "OpenRouter",
            selected = current == AiBackend.CLOUD,
            onClick = { onSelect(AiBackend.CLOUD) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BackendChip(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary
             else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary
             else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bg,
        onClick = onClick,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.8f),
            )
        }
    }
}

/**
 * Shows current Gemini Nano availability and surfaces the Download button
 * when the weights aren't present yet. Progress text comes from
 * [SettingsUiState.onDeviceDownloadMessage], which the VM updates while the
 * ML Kit download flow streams.
 */
@Composable
private fun OnDeviceStatusRow(
    availability: OnDeviceAvailability?,
    downloadMessage: String?,
    onDownload: () -> Unit,
    onRefresh: () -> Unit,
) {
    val (label, sub) = when (availability) {
        null -> "Checking…" to "Asking AICore about Gemini Nano."
        OnDeviceAvailability.Ready -> "Ready" to "Gemini Nano is installed and usable offline."
        OnDeviceAvailability.Downloadable ->
            "Downloadable" to "Tap Download to fetch the Gemini Nano weights (~2 GB)."
        is OnDeviceAvailability.Downloading ->
            "Downloading" to "Weights are streaming in the background."
        is OnDeviceAvailability.Unavailable ->
            "Unavailable" to availability.reason
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = downloadMessage ?: sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, null) }
    }
    if (availability is OnDeviceAvailability.Downloadable ||
        availability is OnDeviceAvailability.Downloading) {
        Button(
            onClick = onDownload,
            enabled = availability is OnDeviceAvailability.Downloadable,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
            ),
        ) {
            Icon(Icons.Rounded.Download, null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (availability is OnDeviceAvailability.Downloading)
                    "Downloading…" else "Download Gemini Nano",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerRow(
    current: String,
    models: List<com.kozudigital.tilia.domain.contract.OpenRouterModel>,
    loading: Boolean,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RowItem(
            label = "Model",
            value = current,
            trailing = {
                if (loading) {
                    PaionLoadingIndicator(size = 22.dp, strokeWidth = 2.dp)
                } else {
                    Row {
                        IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, null) }
                        IconButton(onClick = { expanded = true }) {
                            Icon(Icons.Rounded.ArrowDropDown, null)
                        }
                    }
                }
            },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            models.forEach { m ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(m.name, fontWeight = FontWeight.SemiBold)
                            Text(m.id, fontSize = 11.sp)
                        }
                    },
                    onClick = { onSelect(m.id); expanded = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrequencyPicker(
    current: SyncFrequency,
    onSelect: (SyncFrequency) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RowItem(
            label = "Sync frequency",
            value = current.label,
            trailing = {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Rounded.ArrowDropDown, null)
                }
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SyncFrequency.values().forEach { f ->
                DropdownMenuItem(
                    text = { Text(f.label) },
                    onClick = { onSelect(f); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun DangerZone(onClearKey: () -> Unit, onRevokeHealth: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Danger zone".uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(12.dp))
            DangerRow(
                title = "Clear API key",
                subtitle = "Removes the encrypted OpenRouter key from this device.",
                onClick = onClearKey,
            )
            DangerRow(
                title = "Revoke Health Connect",
                subtitle = "Opens Health Connect so you can revoke read permissions.",
                onClick = onRevokeHealth,
            )
        }
    }
}

@Composable
private fun DangerRow(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun ApiKeyDialog(
    initial: String,
    onCancel: () -> Unit,
    onSave: (String) -> Unit,
) {
    var key by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onCancel,
        confirmButton = {
            Button(
                onClick = { onSave(key.trim()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
        title = { Text("Edit API key") },
        text = {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(16.dp),
                label = { Text("OpenRouter key") },
            )
        }
    )
}

/**
 * Focus-metric dropdown. Drives which metric takes the hero slot on the
 * dashboard. Labels come from [FitbitPalette.friendlyLabel] so the copy here
 * matches what the user sees on the hero tile itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FocusMetricPicker(
    current: HealthMetric,
    onSelect: (HealthMetric) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RowItem(
            label = "Focus metric",
            value = FitbitPalette.friendlyLabel(current),
            trailing = {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Rounded.ArrowDropDown, null)
                }
            },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 360.dp),
        ) {
            HealthMetric.values().forEach { m ->
                DropdownMenuItem(
                    text = { Text(FitbitPalette.friendlyLabel(m)) },
                    onClick = { onSelect(m); expanded = false },
                )
            }
        }
    }
}

/**
 * Haptics-intensity slider (0–100 %). 0 silences the per-tab tick; higher
 * values tune duration + amplitude linearly (see [triggerTabSwitchHaptic]).
 * Firing a sample buzz on drag-end gives the user immediate feedback without
 * spamming the motor mid-drag.
 */
@Composable
private fun HapticsSlider(
    intensity: Int,
    onChange: (Int) -> Unit,
) {
    val context = LocalContext.current
    var local by remember(intensity) { mutableStateOf(intensity.toFloat()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Haptics",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (local <= 0f) "Silent" else "${local.toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = {
                val rounded = local.toInt().coerceIn(0, 100)
                onChange(rounded)
                triggerTabSwitchHaptic(context, rounded) // sample buzz
            },
            valueRange = 0f..100f,
            steps = 0,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

private fun maskedKey(key: String): String {
    if (key.isBlank()) return "Not set"
    val tail = key.takeLast(4)
    return "••••••••••••${tail.padStart(4, '•')}"
}

