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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.CoffeePalette
import java.util.Locale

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
