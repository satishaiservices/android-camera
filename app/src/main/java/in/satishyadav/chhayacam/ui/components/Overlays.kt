package `in`.satishyadav.chhayacam.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.BuildConfig
import `in`.satishyadav.chhayacam.R
import `in`.satishyadav.chhayacam.camera.FilmFilter
import `in`.satishyadav.chhayacam.camera.VideoProfileHelper
import `in`.satishyadav.chhayacam.camera.VideoProfileOption
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.CoffeePalette
import java.util.Locale

/**
 * Sleek horizontal strip of all 15 real-time GPU color grading & film looks.
 */
@Composable
fun FilterTray(
    activeFilter: FilmFilter,
    onSelectFilter: (FilmFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = overlay.sheetSurface
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilmFilter.entries.forEach { filter ->
                val selected = filter == activeFilter
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectFilter(filter) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(filter.swatchColor)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) overlay.onSurface else overlay.controlBorder,
                                shape = CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) overlay.onSurface else overlay.onSurfaceMuted
                    )
                }
            }
        }
    }
}

/**
 * Compact Video mode bar (1080p / 4K · 30fps / 60fps · continuous Torch).
 * Unsupported resolutions or frame rates appear greyed out/blurred and unselectable.
 */
@Composable
fun VideoControlBar(
    profiles: List<VideoProfileOption>,
    activeProfile: VideoProfileOption?,
    selectedFps: Int,
    hasFlashUnit: Boolean,
    torchEnabled: Boolean,
    isRecording: Boolean,
    onSelectPreset: (Int) -> Unit,
    onSelectFps: (Int) -> Unit,
    onToggleTorch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlay = ChhayaTheme.overlay
    val can1080 = VideoProfileHelper.supports1080p(profiles)
    val can4K = VideoProfileHelper.supports4K(profiles)
    val is1080Selected = activeProfile?.size?.shortEdge == 1080
    val is4KSelected = (activeProfile?.size?.shortEdge ?: 0) >= 2160 ||
        (activeProfile?.size?.longEdge ?: 0) >= 3840
    val can30 = activeProfile?.supports30Fps == true
    val can60 = activeProfile?.supports60Fps == true

    Surface(
        modifier = modifier
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = overlay.sheetSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoOptionChip(
                label = "1080p",
                selected = is1080Selected,
                enabled = can1080 && !isRecording,
                onClick = { onSelectPreset(1080) }
            )
            VideoOptionChip(
                label = "4K",
                selected = is4KSelected,
                enabled = can4K && !isRecording,
                onClick = { onSelectPreset(2160) }
            )
            Box(
                modifier = Modifier
                    .size(width = 1.dp, height = 16.dp)
                    .background(overlay.controlBorder)
            )
            VideoOptionChip(
                label = "30fps",
                selected = selectedFps == 30,
                enabled = can30 && !isRecording,
                onClick = { onSelectFps(30) }
            )
            VideoOptionChip(
                label = "60fps",
                selected = selectedFps == 60,
                enabled = can60 && !isRecording,
                onClick = { onSelectFps(60) }
            )
            if (hasFlashUnit) {
                Box(
                    modifier = Modifier
                        .size(width = 1.dp, height = 16.dp)
                        .background(overlay.controlBorder)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (torchEnabled) overlay.activeChipBackground else overlay.controlSurface)
                        .border(1.dp, overlay.controlBorder, RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleTorch)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Highlight,
                        contentDescription = if (torchEnabled) "Turn torch off" else "Turn torch on",
                        tint = if (torchEnabled) overlay.activeChipContent else overlay.onSurfaceMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoOptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val disabledModifier = if (!enabled) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.alpha(0.35f).blur(0.8.dp)
        } else {
            Modifier.alpha(0.32f)
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .then(disabledModifier)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected && enabled) overlay.activeChipBackground else overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected && enabled) overlay.activeChipContent else overlay.onSurfaceMuted
        )
    }
}

@Composable
fun RecordingTimerBadge(seconds: Long, isPaused: Boolean) {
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
                    .background(if (isPaused) overlay.onSurfaceMuted else CoffeePalette.RecordingRed)
            )
            Text(
                text = buildString {
                    append(String.format(Locale.US, "%02d:%02d", mins, secs))
                    if (isPaused) append(" · PAUSED")
                },
                style = MaterialTheme.typography.labelMedium,
                color = overlay.onSurface
            )
        }
    }
}

@Composable
fun BurstCounterBadge(count: Int) {
    val overlay = ChhayaTheme.overlay
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = overlay.sheetSurface,
        modifier = Modifier.border(1.dp, overlay.controlBorder, RoundedCornerShape(16.dp))
    ) {
        Text(
            text = "BURST · $count",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = overlay.onSurface,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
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
