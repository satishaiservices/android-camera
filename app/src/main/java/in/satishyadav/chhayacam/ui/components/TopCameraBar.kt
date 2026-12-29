package `in`.satishyadav.chhayacam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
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
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode

@Composable
fun TopCameraBar(
    themeMode: ThemeMode,
    flashSetting: FlashSetting,
    hasFlashUnit: Boolean,
    filterActive: Boolean,
    iconRotation: Float,
    onCycleTheme: () -> Unit,
    onCycleFlash: () -> Unit,
    onToggleFilters: () -> Unit,
    onOpenSettings: () -> Unit,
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

        // Right: Flash (when hardware present), Filters, Settings (⋮), and small circular "i"
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasFlashUnit) {
                FlashToggleButton(
                    flashSetting = flashSetting,
                    iconRotation = iconRotation,
                    onClick = onCycleFlash
                )
            }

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

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(overlay.controlSurface)
                    .border(1.dp, overlay.controlBorder, CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .semantics { contentDescription = "Open settings" },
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
