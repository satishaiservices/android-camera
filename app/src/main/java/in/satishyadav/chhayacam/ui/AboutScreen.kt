package `in`.satishyadav.chhayacam.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.BuildConfig
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme

@Composable
fun AboutScreen(onClose: () -> Unit) {
    val overlay = ChhayaTheme.overlay
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(overlay.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = overlay.onSurface
                )
            }
            Text(
                text = "About ChhayaCam",
                style = MaterialTheme.typography.titleLarge,
                color = overlay.onSurface
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(overlay.accent)
                    .border(1.dp, overlay.controlBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = overlay.onSurface,
                    modifier = Modifier.size(32.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "ChhayaCam",
                    style = MaterialTheme.typography.titleLarge,
                    color = overlay.onSurface
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}",
                    style = MaterialTheme.typography.bodySmall,
                    color = overlay.onSurfaceMuted
                )
            }

            // Offline-first philosophy card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, overlay.controlBorder, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = overlay.accent.copy(alpha = if (overlay.isDark) 0.55f else 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = overlay.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "100% Offline-First · Zero Data Collection",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = overlay.onSurface
                        )
                        Text(
                            text = "No ads, no analytics, no telemetry, and no INTERNET permission declared. Your photos and videos stay privately on your device inside DCIM/ChhayaCam/.",
                            style = MaterialTheme.typography.bodySmall,
                            color = overlay.onSurfaceMuted
                        )
                    }
                }
            }

            // Developer card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, overlay.controlBorder, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = overlay.accent.copy(alpha = if (overlay.isDark) 0.55f else 0.45f)
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text = "Satish Yadav",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = overlay.onSurface
                        )
                        Text(
                            text = "Senior Software Development Engineer · 14+ years experience",
                            style = MaterialTheme.typography.bodySmall,
                            color = overlay.onSurfaceMuted
                        )
                    }
                    HorizontalDivider(
                        color = overlay.controlBorder,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    ContactLinkRow(
                        icon = Icons.Rounded.Language,
                        label = "Website",
                        value = "www.satishyadav.in",
                        onClick = { openExternal(context, Intent.ACTION_VIEW, "https://www.satishyadav.in") }
                    )
                    HorizontalDivider(
                        color = overlay.controlBorder,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    ContactLinkRow(
                        icon = Icons.Rounded.Email,
                        label = "Email",
                        value = "hello@satishyadav.in",
                        onClick = { openExternal(context, Intent.ACTION_SENDTO, "mailto:hello@satishyadav.in") }
                    )
                    HorizontalDivider(
                        color = overlay.controlBorder,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    ContactLinkRow(
                        icon = Icons.Rounded.Phone,
                        label = "Phone / WhatsApp",
                        value = "+91-973-833-0729",
                        onClick = { openExternal(context, Intent.ACTION_DIAL, "tel:+919738330729") }
                    )
                    Row(
                        modifier = Modifier.padding(start = 52.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(overlay.surface)
                                .border(1.dp, overlay.controlBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    openExternal(context, Intent.ACTION_VIEW, "https://wa.me/919738330729")
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Open in WhatsApp",
                                style = MaterialTheme.typography.labelSmall,
                                color = overlay.onSurface
                            )
                        }
                    }
                    HorizontalDivider(
                        color = overlay.controlBorder,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    ContactLinkRow(
                        icon = Icons.Rounded.Person,
                        label = "LinkedIn",
                        value = "linkedin.com/in/satish-yadav-69133317a",
                        onClick = {
                            openExternal(
                                context,
                                Intent.ACTION_VIEW,
                                "https://www.linkedin.com/in/satish-yadav-69133317a/"
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ContactLinkRow(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = overlay.onSurface,
            modifier = Modifier.size(20.dp)
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = overlay.onSurfaceMuted
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = overlay.onSurface
            )
        }
    }
}

private fun openExternal(context: Context, action: String, uriString: String) {
    try {
        context.startActivity(Intent(action, Uri.parse(uriString)))
    } catch (_: Exception) {
    }
}
