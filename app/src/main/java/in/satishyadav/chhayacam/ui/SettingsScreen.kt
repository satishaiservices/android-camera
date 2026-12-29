package `in`.satishyadav.chhayacam.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PanoramaHorizontal
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.camera.CameraUiState
import `in`.satishyadav.chhayacam.camera.CaptureFormat
import `in`.satishyadav.chhayacam.camera.ExtraMode
import `in`.satishyadav.chhayacam.camera.HardwareCapabilityGate
import `in`.satishyadav.chhayacam.camera.SensorSize
import `in`.satishyadav.chhayacam.camera.VideoProfileOption
import `in`.satishyadav.chhayacam.camera.WatermarkSettings
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme

@Composable
fun SettingsScreen(
    uiState: CameraUiState,
    onClose: () -> Unit,
    onSelectExtraMode: (ExtraMode) -> Unit,
    onSelectPhotoResolution: (SensorSize) -> Unit,
    onSelectVideoResolution: (SensorSize) -> Unit,
    onToggleRaw: (Boolean) -> Unit,
    onToggleRuleOfThirds: () -> Unit,
    onToggleGoldenRatio: () -> Unit,
    onToggleHorizonLeveler: () -> Unit,
    onToggleVolumeShutter: () -> Unit,
    onToggleMirrorFront: () -> Unit,
    onToggleShutterSound: () -> Unit,
    onRequestGpsToggle: (Boolean) -> Unit,
    onChangeSaveFolder: () -> Unit,
    onResetSaveFolder: () -> Unit,
    onUpdateWatermark: ((WatermarkSettings) -> WatermarkSettings) -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val caps = uiState.proCapabilities
    var showPhotoResPicker by remember { mutableStateOf(false) }
    var showVideoResPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(overlay.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to camera",
                    tint = overlay.onSurface
                )
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                color = overlay.onSurface
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Extra Modes
            SettingsCard(title = "Extra Modes") {
                ExtraMode.entries.forEachIndexed { idx, mode ->
                    val supported = HardwareCapabilityGate.isExtraModeSupported(mode, caps)
                    val icon = when (mode) {
                        ExtraMode.QR_SCANNER -> Icons.Rounded.QrCodeScanner
                        ExtraMode.DOCUMENT_SCANNER -> Icons.Rounded.DocumentScanner
                        ExtraMode.PANORAMA -> Icons.Rounded.PanoramaHorizontal
                        ExtraMode.TIME_LAPSE -> Icons.Rounded.Timelapse
                        ExtraMode.SLOW_MOTION -> Icons.Rounded.SlowMotionVideo
                    }
                    val subtitle = if (!supported && mode == ExtraMode.SLOW_MOTION) {
                        "Not supported on active lens (requires 120fps+)"
                    } else if (mode == ExtraMode.SLOW_MOTION && caps.slowMotionFpsLabel != null) {
                        "Up to ${caps.slowMotionFpsLabel}"
                    } else {
                        mode.subtitle
                    }
                    val disabledMod = if (!supported) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.alpha(0.38f).blur(0.7.dp)
                        } else {
                            Modifier.alpha(0.36f)
                        }
                    } else {
                        Modifier
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(disabledMod)
                            .clickable(enabled = supported) { onSelectExtraMode(mode) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = overlay.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = overlay.onSurface
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = overlay.onSurfaceMuted
                            )
                        }
                        if (!supported) {
                            Text(
                                text = "N/A",
                                style = MaterialTheme.typography.labelSmall,
                                color = overlay.onSurfaceMuted
                            )
                        }
                    }
                    if (idx < ExtraMode.entries.lastIndex) {
                        HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                    }
                }
            }

            // 2. Capture & Optics
            SettingsCard(title = "Capture & Optics") {
                val photoLabel = uiState.selectedPhotoResolution?.let {
                    "${it.megaPixelsLabel()} · ${it.formatLabel()}" +
                        if (it == caps.maxJpegResolution) " (Max)" else ""
                } ?: "Default"
                SettingsValueRow(
                    title = "Photo Resolution",
                    subtitle = "Smallest → Highest supported",
                    value = photoLabel,
                    onClick = { if (caps.availablePhotoResolutions.isNotEmpty()) showPhotoResPicker = true }
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))

                val videoLabel = uiState.selectedVideoResolution?.let {
                    "${it.videoShortLabel()} · ${it.formatLabel()}"
                } ?: "Default"
                SettingsValueRow(
                    title = "Video Resolution",
                    subtitle = "Smallest → Highest supported",
                    value = videoLabel,
                    onClick = { if (caps.availableVideoProfiles.isNotEmpty()) showVideoResPicker = true }
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))

                SettingsSwitchItem(
                    title = "RAW / DNG Capture",
                    subtitle = if (uiState.isRawToggleAvailable) {
                        "Available at max resolution > 720p (RAW+JPEG ready)"
                    } else {
                        "Available at max resolution > 720p"
                    },
                    checked = uiState.captureFormat != CaptureFormat.JPEG && uiState.isRawToggleAvailable,
                    enabled = uiState.isRawToggleAvailable,
                    onCheckedChange = onToggleRaw
                )
            }

            // 3. Framing Aids (ALL OFF by default)
            SettingsCard(title = "Framing Aids") {
                SettingsSwitchItem(
                    title = "3×3 Rule of Thirds",
                    subtitle = "Subtle composition grid on viewfinder",
                    checked = uiState.gridRuleOfThirdsEnabled,
                    onCheckedChange = { onToggleRuleOfThirds() }
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                SettingsSwitchItem(
                    title = "Golden Ratio",
                    subtitle = "Phi (1:1.618) framing guides",
                    checked = uiState.gridGoldenRatioEnabled,
                    onCheckedChange = { onToggleGoldenRatio() }
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                SettingsSwitchItem(
                    title = "Horizon Leveler",
                    subtitle = "Live sensor tilt indicator line",
                    checked = uiState.horizonLevelerEnabled,
                    onCheckedChange = { onToggleHorizonLeveler() }
                )
            }

            // 4. Controls
            SettingsCard(title = "Controls") {
                SettingsSwitchItem(
                    title = "Volume Buttons as Shutter",
                    subtitle = "Press Volume Up/Down to capture",
                    checked = uiState.volumeKeyShutterEnabled,
                    onCheckedChange = { onToggleVolumeShutter() }
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                SettingsSwitchItem(
                    title = "Mirror Front Photo",
                    subtitle = "Flip selfies horizontally as previewed",
                    checked = uiState.mirrorFrontCamera,
                    onCheckedChange = { onToggleMirrorFront() }
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                SettingsSwitchItem(
                    title = "Shutter Sound",
                    subtitle = "Play subtle capture sound",
                    checked = uiState.shutterSoundEnabled,
                    onCheckedChange = { onToggleShutterSound() }
                )
            }

            // 5. Storage & Privacy
            SettingsCard(title = "Storage & Privacy") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onChangeSaveFolder)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Save Folder",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = overlay.onSurface
                        )
                        Text(
                            text = uiState.saveFolderDisplayPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = overlay.onSurfaceMuted
                        )
                    }
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = overlay.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, overlay.controlBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (uiState.isCustomSaveFolder) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                    ) {
                        CompactSettingChip(
                            label = "Reset to DCIM/ChhayaCam/",
                            selected = false,
                            onClick = onResetSaveFolder
                        )
                    }
                }
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                SettingsSwitchItem(
                    title = "GPS Location Tag",
                    subtitle = "Permission requested only when turned ON",
                    checked = uiState.gpsLocationTagEnabled,
                    onCheckedChange = onRequestGpsToggle
                )
                HorizontalDivider(color = overlay.controlBorder, modifier = Modifier.padding(horizontal = 14.dp))
                SettingsSwitchItem(
                    title = "Custom Watermark",
                    subtitle = "Stamped cleanly in the bottom-left corner of photos",
                    checked = uiState.watermarkSettings.enabled,
                    onCheckedChange = { enabled -> onUpdateWatermark { it.copy(enabled = enabled) } }
                )
                if (uiState.watermarkSettings.enabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.watermarkSettings.customText,
                            onValueChange = { txt -> onUpdateWatermark { it.copy(customText = txt.take(40)) } },
                            label = { Text("Watermark text") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = overlay.onSurface,
                                unfocusedTextColor = overlay.onSurface,
                                focusedBorderColor = overlay.onSurface,
                                unfocusedBorderColor = overlay.controlBorder,
                                focusedLabelColor = overlay.onSurfaceMuted,
                                unfocusedLabelColor = overlay.onSurfaceMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CompactSettingChip(
                                label = "Date / Time",
                                selected = uiState.watermarkSettings.includeDateTime,
                                onClick = {
                                    onUpdateWatermark { it.copy(includeDateTime = !it.includeDateTime) }
                                }
                            )
                            CompactSettingChip(
                                label = "Device Name",
                                selected = uiState.watermarkSettings.includeDeviceName,
                                onClick = {
                                    onUpdateWatermark { it.copy(includeDeviceName = !it.includeDeviceName) }
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showPhotoResPicker) {
        ResolutionPickerDialog(
            title = "Photo Resolution (Smallest → Highest)",
            options = caps.availablePhotoResolutions.map { size ->
                val label = "${size.megaPixelsLabel()} · ${size.formatLabel()}" +
                    if (size == caps.maxJpegResolution) " (Max)" else ""
                size to label
            },
            selected = uiState.selectedPhotoResolution,
            onSelect = {
                onSelectPhotoResolution(it)
                showPhotoResPicker = false
            },
            onDismiss = { showPhotoResPicker = false }
        )
    }

    if (showVideoResPicker) {
        ResolutionPickerDialog(
            title = "Video Resolution (Smallest → Highest)",
            options = caps.availableVideoProfiles.map { profile: VideoProfileOption ->
                val fpsTag = buildString {
                    if (profile.supports30Fps) append("30")
                    if (profile.supports30Fps && profile.supports60Fps) append("/")
                    if (profile.supports60Fps) append("60")
                    if (isNotEmpty()) append("fps")
                }
                val label = "${profile.size.videoShortLabel()} · ${profile.size.formatLabel()}" +
                    if (fpsTag.isNotEmpty()) " ($fpsTag)" else ""
                profile.size to label
            },
            selected = uiState.selectedVideoResolution,
            onSelect = {
                onSelectVideoResolution(it)
                showVideoResPicker = false
            },
            onDismiss = { showVideoResPicker = false }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = overlay.onSurfaceMuted,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, overlay.controlBorder, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = overlay.accent.copy(alpha = if (overlay.isDark) 0.55f else 0.45f)
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = overlay.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = overlay.onSurfaceMuted
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = overlay.surface,
                checkedTrackColor = overlay.onSurface
            )
        )
    }
}

@Composable
private fun SettingsValueRow(
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = overlay.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = overlay.onSurfaceMuted
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = overlay.onSurface
        )
    }
}

@Composable
private fun CompactSettingChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) overlay.onSurface else overlay.surface)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) overlay.surface else overlay.onSurface
        )
    }
}

@Composable
private fun ResolutionPickerDialog(
    title: String,
    options: List<Pair<SensorSize, String>>,
    selected: SensorSize?,
    onSelect: (SensorSize) -> Unit,
    onDismiss: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = overlay.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = overlay.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                options.forEach { (size, label) ->
                    val isSelected = size == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(size) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = overlay.onSurface
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = overlay.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = overlay.onSurface)
            }
        }
    )
}
