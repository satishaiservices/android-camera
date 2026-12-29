package `in`.satishyadav.chhayacam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.satishyadav.chhayacam.camera.FlashSetting
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.camera.SensorSize
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode

@Composable
fun TopCameraBar(
    themeMode: ThemeMode,
    flashSetting: FlashSetting,
    filterActive: Boolean,
    settingsExpanded: Boolean,
    mirrorFrontCamera: Boolean,
    shutterSoundEnabled: Boolean,
    volumeKeyShutterEnabled: Boolean,
    selectedPhotoResolution: SensorSize?,
    selectedVideoResolution: SensorSize?,
    rawToggleAvailable: Boolean,
    capabilities: ProCapabilities,
    iconRotation: Float,
    onCycleTheme: () -> Unit,
    onCycleFlash: () -> Unit,
    onToggleFilters: () -> Unit,
    onSettingsExpandedChange: (Boolean) -> Unit,
    onToggleMirrorFront: () -> Unit,
    onToggleShutterSound: () -> Unit,
    onToggleVolumeKeyShutter: () -> Unit,
    onSelectPhotoResolution: (SensorSize) -> Unit,
    onSelectVideoResolution: (SensorSize) -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Compact 3-state Theme Toggle (Auto "A" / Day Sun / Night Moon)
        ThemeTogglePill(
            themeMode = themeMode,
            iconRotation = iconRotation,
            onClick = onCycleTheme
        )

        // Right: Flash (when hardware present), Color Filters, Settings (⋮), and small circular "i"
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (capabilities.hasFlashUnit) {
                FlashToggleButton(
                    flashSetting = flashSetting,
                    iconRotation = iconRotation,
                    onClick = onCycleFlash
                )
            }

            // Color Grading / Film Filters button
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (filterActive) overlay.activeChipBackground else overlay.controlSurface
                    )
                    .border(1.dp, overlay.controlBorder, CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleFilters)
                    .semantics { contentDescription = "Color grading and film filters" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = if (filterActive) overlay.activeChipContent else overlay.onSurface,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = iconRotation }
                )
            }

            // Three-dot Settings menu with full Photo & Video resolution pickers (smallest -> highest)
            Box {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(overlay.controlSurface)
                        .border(1.dp, overlay.controlBorder, CircleShape)
                        .clickable(role = Role.Button) {
                            onSettingsExpandedChange(!settingsExpanded)
                        }
                        .semantics { contentDescription = "Settings menu" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = overlay.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = iconRotation }
                    )
                }

                DropdownMenu(
                    expanded = settingsExpanded,
                    onDismissRequest = { onSettingsExpandedChange(false) },
                    containerColor = overlay.sheetSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    SettingsSwitchRow(
                        label = "Volume key shutter",
                        checked = volumeKeyShutterEnabled,
                        onClick = onToggleVolumeKeyShutter
                    )
                    SettingsSwitchRow(
                        label = "Mirror front photo",
                        checked = mirrorFrontCamera,
                        onClick = onToggleMirrorFront
                    )
                    SettingsSwitchRow(
                        label = "Shutter sound",
                        checked = shutterSoundEnabled,
                        onClick = onToggleShutterSound
                    )

                    if (capabilities.availablePhotoResolutions.isNotEmpty()) {
                        HorizontalDivider(color = overlay.controlBorder)
                        SettingsHeaderRow("Photo resolution (smallest → highest)")
                        capabilities.availablePhotoResolutions.forEach { size ->
                            val isSelected = size == selectedPhotoResolution
                            val isMax = size == capabilities.maxJpegResolution
                            SettingsChoiceRow(
                                label = buildString {
                                    append(size.megaPixelsLabel())
                                    append(" · ${size.formatLabel()}")
                                    if (isMax) append(" (Max)")
                                },
                                selected = isSelected,
                                onClick = {
                                    onSelectPhotoResolution(size)
                                    onSettingsExpandedChange(false)
                                }
                            )
                        }
                    }

                    if (capabilities.availableVideoProfiles.isNotEmpty()) {
                        HorizontalDivider(color = overlay.controlBorder)
                        SettingsHeaderRow("Video resolution (smallest → highest)")
                        capabilities.availableVideoProfiles.forEach { profile ->
                            val isSelected = profile.size == selectedVideoResolution
                            val fpsLabel = buildString {
                                if (profile.supports30Fps) append("30")
                                if (profile.supports30Fps && profile.supports60Fps) append("/")
                                if (profile.supports60Fps) append("60")
                                if (isNotEmpty()) append("fps")
                            }
                            SettingsChoiceRow(
                                label = buildString {
                                    append(profile.size.videoShortLabel())
                                    append(" · ${profile.size.formatLabel()}")
                                    if (fpsLabel.isNotEmpty()) append(" ($fpsLabel)")
                                },
                                selected = isSelected,
                                onClick = {
                                    onSelectVideoResolution(profile.size)
                                    onSettingsExpandedChange(false)
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = overlay.controlBorder)
                    DropdownMenuItem(
                        text = {
                            val rawSummary = if (rawToggleAvailable) {
                                "RAW ready"
                            } else if (capabilities.hasRawCapability) {
                                "RAW needs max >720p"
                            } else {
                                "No RAW on lens"
                            }
                            Text(
                                text = "Sensor: ${capabilities.hardwareLevelLabel} · $rawSummary",
                                color = overlay.onSurfaceMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        onClick = { onSettingsExpandedChange(false) }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Saved locally in DCIM/ChhayaCam",
                                color = overlay.onSurfaceMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        onClick = { onSettingsExpandedChange(false) }
                    )
                }
            }

            // Small semi-transparent circular "i" (About) icon in the top-right corner
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(overlay.controlSurface.copy(alpha = 0.56f))
                    .border(1.dp, overlay.controlBorder, CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenAbout)
                    .semantics { contentDescription = "About ChhayaCam" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "i",
                    color = overlay.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 14.sp,
                    modifier = Modifier.graphicsLayer { rotationZ = iconRotation }
                )
            }
        }
    }
}

@Composable
private fun SettingsHeaderRow(title: String) {
    val overlay = ChhayaTheme.overlay
    DropdownMenuItem(
        text = {
            Text(
                text = title,
                color = overlay.onSurfaceMuted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        },
        onClick = {},
        enabled = false
    )
}

@Composable
private fun SettingsChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    DropdownMenuItem(
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    color = overlay.onSurface,
                    style = MaterialTheme.typography.bodySmall
                )
                if (selected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = overlay.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        onClick = onClick
    )
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = label,
                    color = overlay.onSurface,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = overlay.surface,
                        checkedTrackColor = overlay.onSurface
                    )
                )
            }
        },
        onClick = onClick
    )
}

@Composable
private fun FlashToggleButton(
    flashSetting: FlashSetting,
    iconRotation: Float,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val isActive = flashSetting == FlashSetting.ON || flashSetting == FlashSetting.TORCH
    val icon = when (flashSetting) {
        FlashSetting.AUTO -> Icons.Rounded.FlashAuto
        FlashSetting.ON -> Icons.Rounded.FlashOn
        FlashSetting.OFF -> Icons.Rounded.FlashOff
        FlashSetting.TORCH -> Icons.Rounded.Highlight
    }

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (isActive) overlay.activeChipBackground else overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Flash: ${flashSetting.label}" },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isActive) overlay.activeChipContent else overlay.onSurface,
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer { rotationZ = iconRotation }
        )
    }
}

@Composable
private fun ThemeTogglePill(
    themeMode: ThemeMode,
    iconRotation: Float,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val description = when (themeMode) {
        ThemeMode.AUTO -> "Theme: Auto. Tap for Light Coffee."
        ThemeMode.DAY -> "Theme: Light Coffee. Tap for Dark Coffee."
        ThemeMode.NIGHT -> "Theme: Dark Coffee. Tap for Auto."
    }

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        when (themeMode) {
            ThemeMode.AUTO -> Text(
                text = "A",
                color = overlay.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 15.sp,
                modifier = Modifier.graphicsLayer { rotationZ = iconRotation }
            )

            ThemeMode.DAY -> Icon(
                imageVector = Icons.Rounded.LightMode,
                contentDescription = null,
                tint = overlay.onSurface,
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer { rotationZ = iconRotation }
            )

            ThemeMode.NIGHT -> Icon(
                imageVector = Icons.Rounded.DarkMode,
                contentDescription = null,
                tint = overlay.onSurface,
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer { rotationZ = iconRotation }
            )
        }
    }
}
