package `in`.satishyadav.chhayacam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.camera.CaptureFormat
import `in`.satishyadav.chhayacam.camera.EdgeModeOption
import `in`.satishyadav.chhayacam.camera.HistogramData
import `in`.satishyadav.chhayacam.camera.KelvinToRggb
import `in`.satishyadav.chhayacam.camera.NoiseReductionOption
import `in`.satishyadav.chhayacam.camera.ProCapabilities
import `in`.satishyadav.chhayacam.camera.ProControlTab
import `in`.satishyadav.chhayacam.camera.ProSettings
import `in`.satishyadav.chhayacam.camera.WhiteBalancePreset
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Sleek translucent Pro manual control deck shown ONLY when Pro mode is active.
 * Unsupported hardware controls are gracefully greyed out/disabled so older Android 10–12
 * devices never crash.
 */
@Composable
fun ProControlPanel(
    capabilities: ProCapabilities,
    settings: ProSettings,
    activeTab: ProControlTab,
    captureFormat: CaptureFormat,
    rawToggleAvailable: Boolean,
    histogramEnabled: Boolean,
    focusPeakingEnabled: Boolean,
    onSelectTab: (ProControlTab) -> Unit,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit,
    onSelectFormat: (CaptureFormat) -> Unit,
    onToggleHistogram: () -> Unit,
    onToggleFocusPeaking: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay

    val visibleTabs = if (rawToggleAvailable) {
        ProControlTab.entries
    } else {
        ProControlTab.entries.filter { it != ProControlTab.RAW }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = overlay.sheetSurface
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            // Compact Pro utility header: Hardware level, Histogram toggle, Peaking toggle, Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(overlay.controlSurface)
                            .border(1.dp, overlay.controlBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = capabilities.hardwareLevelLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = overlay.onSurfaceMuted
                        )
                    }
                    CompactProChip(
                        label = "Hist",
                        selected = histogramEnabled,
                        enabled = true,
                        onClick = onToggleHistogram
                    )
                    CompactProChip(
                        label = "Peak",
                        selected = focusPeakingEnabled,
                        enabled = capabilities.minFocusDistance > 0f,
                        onClick = onToggleFocusPeaking
                    )
                }
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall,
                    color = overlay.onSurfaceMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onReset)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Horizontal tab strip (unsupported hardware controls greyed out safely)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                visibleTabs.forEach { tab ->
                    val supported = isTabSupported(tab, capabilities, rawToggleAvailable)
                    val selected = tab == activeTab
                    CompactProChip(
                        label = if (supported) tab.label else "${tab.label}·N/A",
                        selected = selected && supported,
                        enabled = supported,
                        onClick = { if (supported) onSelectTab(tab) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Active horizontal control row
            when (activeTab) {
                ProControlTab.ISO -> IsoControlRow(
                    capabilities = capabilities,
                    settings = settings,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.SHUTTER -> ShutterControlRow(
                    capabilities = capabilities,
                    settings = settings,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.FOCUS -> FocusControlRow(
                    capabilities = capabilities,
                    settings = settings,
                    focusPeakingEnabled = focusPeakingEnabled,
                    onToggleFocusPeaking = onToggleFocusPeaking,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.WB -> WhiteBalanceControlRow(
                    capabilities = capabilities,
                    settings = settings,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.EV -> EvControlRow(
                    capabilities = capabilities,
                    settings = settings,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.EDGE -> EdgeModeRow(
                    capabilities = capabilities,
                    settings = settings,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.NR -> NoiseReductionRow(
                    capabilities = capabilities,
                    settings = settings,
                    onUpdateSettings = onUpdateSettings
                )

                ProControlTab.RAW -> if (rawToggleAvailable) {
                    RawFormatRow(
                        capabilities = capabilities,
                        captureFormat = captureFormat,
                        onSelectFormat = onSelectFormat
                    )
                }
            }
        }
    }
}

private fun isTabSupported(
    tab: ProControlTab,
    caps: ProCapabilities,
    rawToggleAvailable: Boolean
): Boolean = when (tab) {
    ProControlTab.ISO, ProControlTab.SHUTTER -> caps.supportsManualSensor
    ProControlTab.FOCUS -> caps.minFocusDistance > 0f
    ProControlTab.WB -> caps.availableWbPresets.size > 1 || caps.supportsManualAwbKelvin
    ProControlTab.EV -> caps.evMax > caps.evMin || caps.supportsAeLock
    ProControlTab.EDGE -> caps.availableEdgeModes.isNotEmpty()
    ProControlTab.NR -> caps.availableNoiseReductionModes.isNotEmpty()
    ProControlTab.RAW -> rawToggleAvailable
}

@Composable
private fun IsoControlRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    if (!capabilities.supportsManualSensor) {
        DisabledControlNotice("Manual ISO not supported on this lens")
        return
    }
    val span = (capabilities.isoMax - capabilities.isoMin).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactProChip(
                label = "Auto",
                selected = !settings.manualExposureEnabled,
                enabled = true,
                onClick = { onUpdateSettings { it.copy(manualExposureEnabled = false) } }
            )
            CompactProChip(
                label = "Manual",
                selected = settings.manualExposureEnabled,
                enabled = true,
                onClick = { onUpdateSettings { it.copy(manualExposureEnabled = true) } }
            )
        }
        ProSliderRow(
            label = "ISO",
            valueText = if (settings.manualExposureEnabled) settings.iso.toString() else "Auto",
            value = (settings.iso - capabilities.isoMin).toFloat() / span.toFloat(),
            enabled = true,
            onValueChange = { fraction ->
                val iso = capabilities.isoMin + (fraction * span).roundToInt()
                onUpdateSettings { it.copy(manualExposureEnabled = true, iso = iso) }
            }
        )
    }
}

@Composable
private fun ShutterControlRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    if (!capabilities.supportsManualSensor) {
        DisabledControlNotice("Manual shutter not supported on this lens")
        return
    }
    val minLog = ln(capabilities.exposureTimeMinNs.coerceAtLeast(1L).toDouble())
    val maxLog = ln(capabilities.exposureTimeMaxNs.coerceAtLeast(capabilities.exposureTimeMinNs + 1L).toDouble())
    val curLog = ln(settings.exposureTimeNs.coerceIn(capabilities.exposureTimeMinNs, capabilities.exposureTimeMaxNs).toDouble())
    val normalized = ((curLog - minLog) / (maxLog - minLog).coerceAtLeast(0.001)).toFloat()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactProChip(
                label = "Auto",
                selected = !settings.manualExposureEnabled,
                enabled = true,
                onClick = { onUpdateSettings { it.copy(manualExposureEnabled = false) } }
            )
            CompactProChip(
                label = "Manual",
                selected = settings.manualExposureEnabled,
                enabled = true,
                onClick = { onUpdateSettings { it.copy(manualExposureEnabled = true) } }
            )
        }
        ProSliderRow(
            label = "S",
            valueText = if (settings.manualExposureEnabled) formatShutter(settings.exposureTimeNs) else "Auto",
            value = normalized,
            enabled = true,
            onValueChange = { fraction ->
                val expNs = exp(minLog + fraction * (maxLog - minLog)).toLong()
                    .coerceIn(capabilities.exposureTimeMinNs, capabilities.exposureTimeMaxNs)
                onUpdateSettings { it.copy(manualExposureEnabled = true, exposureTimeNs = expNs) }
            }
        )
    }
}

@Composable
private fun FocusControlRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    focusPeakingEnabled: Boolean,
    onToggleFocusPeaking: () -> Unit,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    if (capabilities.minFocusDistance <= 0f) {
        DisabledControlNotice("Fixed-focus lens")
        return
    }
    val mfFraction = ((settings.focusDistance ?: 0f) / capabilities.minFocusDistance).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactProChip(
                label = "AF",
                selected = settings.focusDistance == null,
                enabled = true,
                onClick = { onUpdateSettings { it.copy(focusDistance = null) } }
            )
            CompactProChip(
                label = "Peaking",
                selected = focusPeakingEnabled,
                enabled = true,
                onClick = onToggleFocusPeaking
            )
        }
        ProSliderRow(
            label = "∞ → Macro",
            valueText = if (settings.focusDistance == null) "AF" else String.format(
                Locale.US,
                "%.1fD",
                settings.focusDistance
            ),
            value = mfFraction,
            enabled = true,
            onValueChange = { fraction ->
                onUpdateSettings { it.copy(focusDistance = fraction * capabilities.minFocusDistance) }
            }
        )
    }
}

@Composable
private fun WhiteBalanceControlRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WhiteBalancePreset.entries.forEach { preset ->
                val available = preset in capabilities.availableWbPresets
                CompactProChip(
                    label = preset.label,
                    selected = !settings.manualWbKelvinEnabled && settings.wbPreset == preset,
                    enabled = available,
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                manualWbKelvinEnabled = false,
                                wbPreset = preset,
                                wbKelvin = preset.kelvin ?: it.wbKelvin
                            )
                        }
                    }
                )
            }
        }
        if (capabilities.supportsManualAwbKelvin) {
            val kSpan = (KelvinToRggb.MAX_KELVIN - KelvinToRggb.MIN_KELVIN).toFloat()
            ProSliderRow(
                label = "Kelvin",
                valueText = "${settings.wbKelvin}K",
                value = (settings.wbKelvin - KelvinToRggb.MIN_KELVIN) / kSpan,
                enabled = true,
                onValueChange = { fraction ->
                    val k = KelvinToRggb.MIN_KELVIN + ((fraction * kSpan) / 100f).roundToInt() * 100
                    onUpdateSettings {
                        it.copy(
                            manualWbKelvinEnabled = true,
                            wbKelvin = k.coerceIn(KelvinToRggb.MIN_KELVIN, KelvinToRggb.MAX_KELVIN)
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun EvControlRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    val evSpan = (capabilities.evMax - capabilities.evMin).coerceAtLeast(1)
    val evValue = settings.evIndex * capabilities.evStep
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactProChip(
                label = if (settings.aeLocked) "EV Locked" else "EV Lock",
                selected = settings.aeLocked,
                enabled = capabilities.supportsAeLock,
                onClick = { onUpdateSettings { it.copy(aeLocked = !it.aeLocked) } }
            )
        }
        ProSliderRow(
            label = "EV",
            valueText = String.format(Locale.US, "%+.1f", evValue),
            value = (settings.evIndex - capabilities.evMin).toFloat() / evSpan.toFloat(),
            enabled = capabilities.evMax > capabilities.evMin && !settings.manualExposureEnabled,
            onValueChange = { fraction ->
                val idx = capabilities.evMin + (fraction * evSpan).roundToInt()
                onUpdateSettings { it.copy(manualExposureEnabled = false, evIndex = idx) }
            }
        )
    }
}

@Composable
private fun EdgeModeRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EdgeModeOption.entries.forEach { option ->
            val supported = option in capabilities.availableEdgeModes
            CompactProChip(
                label = option.label,
                selected = settings.edgeMode == option,
                enabled = supported,
                onClick = { onUpdateSettings { it.copy(edgeMode = option) } }
            )
        }
    }
}

@Composable
private fun NoiseReductionRow(
    capabilities: ProCapabilities,
    settings: ProSettings,
    onUpdateSettings: ((ProSettings) -> ProSettings) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NoiseReductionOption.entries.forEach { option ->
            val supported = option in capabilities.availableNoiseReductionModes
            CompactProChip(
                label = option.label,
                selected = settings.noiseReductionMode == option,
                enabled = supported,
                onClick = { onUpdateSettings { it.copy(noiseReductionMode = option) } }
            )
        }
    }
}

@Composable
private fun RawFormatRow(
    capabilities: ProCapabilities,
    captureFormat: CaptureFormat,
    onSelectFormat: (CaptureFormat) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactProChip(
            label = "JPEG",
            selected = captureFormat == CaptureFormat.JPEG,
            enabled = true,
            onClick = { onSelectFormat(CaptureFormat.JPEG) }
        )
        CompactProChip(
            label = "RAW",
            selected = captureFormat == CaptureFormat.RAW,
            enabled = capabilities.supportsRawOutputFormat,
            onClick = { onSelectFormat(CaptureFormat.RAW) }
        )
        CompactProChip(
            label = "RAW+JPEG",
            selected = captureFormat == CaptureFormat.RAW_JPEG,
            enabled = capabilities.supportsRawJpegOutputFormat,
            onClick = { onSelectFormat(CaptureFormat.RAW_JPEG) }
        )
    }
}

@Composable
private fun DisabledControlNotice(message: String) {
    val overlay = ChhayaTheme.overlay
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = overlay.onSurfaceMuted.copy(alpha = 0.7f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun CompactProChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) overlay.activeChipBackground else overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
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
private fun ProSliderRow(
    label: String,
    valueText: String,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = overlay.onSurfaceMuted,
            modifier = Modifier.width(62.dp)
        )
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            enabled = enabled,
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
            modifier = Modifier.width(52.dp)
        )
    }
}

/**
 * Compact translucent live RGB + Luminance histogram overlay shown in the corner
 * ONLY when toggled on in Pro mode.
 */
@Composable
fun HistogramOverlay(
    data: HistogramData,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay
    Surface(
        modifier = modifier
            .width(126.dp)
            .height(68.dp)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = overlay.controlSurface.copy(alpha = 0.72f)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            fun drawCurve(values: FloatArray, color: Color, strokeWidth: Float) {
                if (values.isEmpty()) return
                val path = Path()
                val stepX = size.width / (values.size - 1).coerceAtLeast(1)
                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - (v.coerceIn(0f, 1f) * size.height)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path = path, color = color, style = Stroke(width = strokeWidth))
            }

            drawCurve(data.red, Color(0xFFD96B5C).copy(alpha = 0.75f), 1.4.dp.toPx())
            drawCurve(data.green, Color(0xFF7CB882).copy(alpha = 0.75f), 1.4.dp.toPx())
            drawCurve(data.blue, Color(0xFF6B9FD9).copy(alpha = 0.75f), 1.4.dp.toPx())
            drawCurve(data.luminance, overlay.onSurface.copy(alpha = 0.92f), 1.8.dp.toPx())
        }
    }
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
