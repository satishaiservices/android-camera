package `in`.satishyadav.chhayacam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.BuildConfig
import `in`.satishyadav.chhayacam.R
import `in`.satishyadav.chhayacam.camera.ColorPreset
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.camera.ProSettings
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.CoffeePalette
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FilterTray(
    activePreset: ColorPreset,
    onSelectPreset: (ColorPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay
    Surface(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = overlay.sheetSurface
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ColorPreset.entries.forEach { preset ->
                val selected = preset == activePreset
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectPreset(preset) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(preset.swatchColor)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) overlay.onSurface else overlay.controlBorder,
                                shape = CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) overlay.onSurface else overlay.onSurfaceMuted
                    )
                }
            }
        }
    }
}

@Composable
fun ProControlStrip(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = overlay.sheetSurface
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactToggleChip(
                        label = "Auto",
                        selected = !settings.manualExposureEnabled,
                        onClick = { onUpdateSettings { it.copy(manualExposureEnabled = false) } }
                    )
                    if (capabilities.supportsManualSensor) {
                        CompactToggleChip(
                            label = "Manual",
                            selected = settings.manualExposureEnabled,
                            onClick = { onUpdateSettings { it.copy(manualExposureEnabled = true) } }
                        )
                    }
                }
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall,
                    color = overlay.onSurfaceMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onReset)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (settings.manualExposureEnabled && capabilities.supportsManualSensor) {
                val isoSpan = (capabilities.isoMax - capabilities.isoMin).coerceAtLeast(1)
                LabeledSliderRow(
                    label = "ISO",
                    valueText = settings.iso.toString(),
                    value = (settings.iso - capabilities.isoMin).toFloat() / isoSpan.toFloat(),
                    onValueChange = { fraction ->
                        val iso = capabilities.isoMin + (fraction * isoSpan).roundToInt()
                        onUpdateSettings { it.copy(iso = iso) }
                    }
                )

                val expSpan = (capabilities.exposureTimeMaxNs - capabilities.exposureTimeMinNs)
                    .coerceAtLeast(1L)
                LabeledSliderRow(
                    label = "Shutter",
                    valueText = formatShutter(settings.exposureTimeNs),
                    value = (settings.exposureTimeNs - capabilities.exposureTimeMinNs).toFloat() / expSpan.toFloat(),
                    onValueChange = { fraction ->
                        val exp = capabilities.exposureTimeMinNs + (fraction * expSpan).toLong()
                        onUpdateSettings { it.copy(exposureTimeNs = exp) }
                    }
                )
            } else {
                val evSpan = (capabilities.evMax - capabilities.evMin).coerceAtLeast(1)
                val evValue = settings.evIndex * capabilities.evStep
                LabeledSliderRow(
                    label = "EV",
                    valueText = String.format(Locale.US, "%+.1f", evValue),
                    value = (settings.evIndex - capabilities.evMin).toFloat() / evSpan.toFloat(),
                    onValueChange = { fraction ->
                        val idx = capabilities.evMin + (fraction * evSpan).roundToInt()
                        onUpdateSettings { it.copy(evIndex = idx) }
                    }
                )
            }

            if (capabilities.minFocusDistance > 0f) {
                val mfFraction = ((settings.focusDistance ?: 0f) / capabilities.minFocusDistance)
                    .coerceIn(0f, 1f)
                LabeledSliderRow(
                    label = "Focus",
                    valueText = if (settings.focusDistance == null) "AF" else String.format(
                        Locale.US,
                        "%.1fD",
                        settings.focusDistance
                    ),
                    value = mfFraction,
                    onValueChange = { fraction ->
                        val dist = fraction * capabilities.minFocusDistance
                        onUpdateSettings { it.copy(focusDistance = dist) }
                    }
                )
            }
        }
    }
}

@Composable
private fun CompactToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) overlay.activeChipBackground else overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) overlay.activeChipContent else overlay.onSurfaceMuted
        )
    }
}

@Composable
private fun LabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = overlay.onSurfaceMuted,
            modifier = Modifier.width(50.dp)
        )
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = overlay.onSurface,
                activeTrackColor = overlay.onSurface,
                inactiveTrackColor = overlay.controlBorder
            )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            color = overlay.onSurface,
            modifier = Modifier.width(50.dp)
        )
    }
}

@Composable
fun RecordingTimerBadge(seconds: Long) {
    val overlay = ChhayaTheme.overlay
    val mins = seconds / 60
    val secs = seconds % 60
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = overlay.sheetSurface,
        modifier = Modifier.border(1.dp, overlay.controlBorder, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(CoffeePalette.RecordingRed)
            )
            Text(
                text = String.format(Locale.US, "%02d:%02d", mins, secs),
                style = MaterialTheme.typography.labelMedium,
                color = overlay.onSurface
            )
        }
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val overlay = ChhayaTheme.overlay
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = overlay.surface,
        titleContentColor = overlay.onSurface,
        textContentColor = overlay.onSurfaceMuted,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.titleLarge,
                color = overlay.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.about_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = overlay.onSurface
                )
                Text(
                    text = stringResource(R.string.about_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = overlay.onSurfaceMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = overlay.onSurfaceMuted
                )
                Text(
                    text = "Package: ${BuildConfig.APPLICATION_ID}",
                    style = MaterialTheme.typography.labelSmall,
                    color = overlay.onSurfaceMuted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Close", color = overlay.onSurface)
            }
        }
    )
}

private fun formatShutter(ns: Long): String {
    if (ns <= 0L) return "Auto"
    return if (ns >= 1_000_000_000L) {
        String.format(Locale.US, "%.1fs", ns / 1_000_000_000.0)
    } else {
        val denom = (1_000_000_000.0 / ns).roundToInt().coerceAtLeast(1)
        "1/${denom}s"
    }
}
