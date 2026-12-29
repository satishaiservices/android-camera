package `in`.satishyadav.chhayacam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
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
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode

@Composable
fun TopCameraBar(
    themeMode: ThemeMode,
    filterActive: Boolean,
    settingsExpanded: Boolean,
    mirrorFrontCamera: Boolean,
    shutterSoundEnabled: Boolean,
    capabilities: ProCapabilities,
    iconRotation: Float,
    onCycleTheme: () -> Unit,
    onToggleFilters: () -> Unit,
    onSettingsExpandedChange: (Boolean) -> Unit,
    onToggleMirrorFront: () -> Unit,
    onToggleShutterSound: () -> Unit,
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

        // Right: Color Grading/Filters, Three-dot Settings (⋮), and small circular "i" About icon
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Color Grading / Filters button
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (filterActive) overlay.activeChipBackground else overlay.controlSurface
                    )
                    .border(1.dp, overlay.controlBorder, CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleFilters)
                    .semantics { contentDescription = "Color filters" },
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

            // Three-dot Settings menu (no multi-theme picker)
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
                    shape = RoundedCornerShape(18.dp)
                ) {
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Mirror front photo",
                                    color = overlay.onSurface,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = mirrorFrontCamera,
                                    onCheckedChange = null,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = overlay.surface,
                                        checkedTrackColor = overlay.onSurface
                                    )
                                )
                            }
                        },
                        onClick = onToggleMirrorFront
                    )
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Shutter sound",
                                    color = overlay.onSurface,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = shutterSoundEnabled,
                                    onCheckedChange = null,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = overlay.surface,
                                        checkedTrackColor = overlay.onSurface
                                    )
                                )
                            }
                        },
                        onClick = onToggleShutterSound
                    )
                    HorizontalDivider(color = overlay.controlBorder)
                    DropdownMenuItem(
                        text = {
                            val rawSummary = if (capabilities.supportsRawAbove720p) {
                                "RAW: ${capabilities.maxRawResolution?.formatLabel() ?: "Yes"}"
                            } else {
                                "RAW >720p: Unavailable"
                            }
                            Text(
                                text = "Sensor: ${capabilities.hardwareLevelLabel} · $rawSummary",
                                color = overlay.onSurfaceMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        onClick = { onSettingsExpandedChange(false) }
                    )
                    capabilities.maxJpegResolution?.let { jpeg ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Max resolution: ${jpeg.formatLabel()}",
                                    color = overlay.onSurfaceMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            onClick = { onSettingsExpandedChange(false) }
                        )
                    }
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
