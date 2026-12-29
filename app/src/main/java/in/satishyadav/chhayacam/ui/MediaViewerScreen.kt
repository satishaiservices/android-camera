package `in`.satishyadav.chhayacam.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.camera.MediaExifMetadata
import `in`.satishyadav.chhayacam.camera.MediaItem
import `in`.satishyadav.chhayacam.data.MediaRepository
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    items: List<MediaItem>,
    mediaRepository: MediaRepository,
    onClose: () -> Unit,
    onDelete: (MediaItem) -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val context = LocalContext.current

    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val pagerState = rememberPagerState(pageCount = { items.size })
    val currentItem = items[pagerState.currentPage.coerceIn(0, items.lastIndex)]

    var showInfoSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var exifMetadata by remember { mutableStateOf<MediaExifMetadata?>(null) }

    LaunchedEffect(currentItem.uri, showInfoSheet) {
        if (showInfoSheet) {
            exifMetadata = mediaRepository.readExifMetadata(currentItem)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overlay.surface)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            MediaPagerPage(
                item = item,
                mediaRepository = mediaRepository,
                onPlayVideo = { openVideoExternal(context, item) }
            )
        }

        // Top action bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(overlay.topBarScrim)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = overlay.onSurface
                    )
                }
                Text(
                    text = "${pagerState.currentPage + 1} / ${items.size}",
                    style = MaterialTheme.typography.titleMedium,
                    color = overlay.onSurface
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showInfoSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "EXIF info",
                        tint = overlay.onSurface
                    )
                }
                IconButton(onClick = { shareMedia(context, currentItem) }) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share",
                        tint = overlay.onSurface
                    )
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete",
                        tint = overlay.onSurface
                    )
                }
            }
        }
    }

    if (showInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            containerColor = overlay.surface,
            contentColor = overlay.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Photo Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = overlay.onSurface
                )
                val meta = exifMetadata
                if (meta != null) {
                    ExifRow("File", meta.fileName)
                    ExifRow("Date", meta.dateTime)
                    ExifRow("Resolution", meta.resolution)
                    ExifRow("File Size", meta.fileSizeLabel)
                    if (!currentItem.isVideo) {
                        ExifRow("ISO", meta.iso)
                        ExifRow("Shutter Speed", meta.shutterSpeed)
                        ExifRow("Aperture", meta.aperture)
                        ExifRow("Lens", meta.lens)
                    }
                    meta.location?.let { ExifRow("Location", it) }
                } else {
                    Text(
                        text = "Reading metadata…",
                        style = MaterialTheme.typography.bodySmall,
                        color = overlay.onSurfaceMuted
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = overlay.surface,
            title = { Text("Delete this item?", color = overlay.onSurface) },
            text = {
                Text(
                    text = "This removes ${currentItem.displayName} from your device.",
                    color = overlay.onSurfaceMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(currentItem)
                    }
                ) {
                    Text("Delete", color = overlay.onSurface)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = overlay.onSurfaceMuted)
                }
            }
        )
    }
}

@Composable
private fun MediaPagerPage(
    item: MediaItem,
    mediaRepository: MediaRepository,
    onPlayVideo: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    var bitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(item.uri) {
        bitmap = if (item.isVideo) {
            mediaRepository.loadThumbnail(item.uri)
        } else {
            mediaRepository.loadFullBitmap(item.uri)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.uri) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(item.uri) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (!item.isVideo) {
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        offset = if (nextScale > 1f) offset + pan else Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let { bmp ->
            val img = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = item.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        }

        if (item.isVideo) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(overlay.controlSurface)
                    .border(1.5.dp, overlay.onSurface, CircleShape)
                    .clickable(onClick = onPlayVideo),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play video",
                    tint = overlay.onSurface,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}

@Composable
private fun ExifRow(label: String, value: String) {
    val overlay = ChhayaTheme.overlay
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = overlay.onSurfaceMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = overlay.onSurface
        )
    }
}

private fun shareMedia(context: Context, item: MediaItem) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = if (item.isVideo) "video/mp4" else "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share capture"))
    } catch (_: Exception) {
    }
}

private fun openVideoExternal(context: Context, item: MediaItem) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(item.uri, "video/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
