package `in`.satishyadav.chhayacam.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.viewinterop.AndroidView
import `in`.satishyadav.chhayacam.camera.MediaExifMetadata
import `in`.satishyadav.chhayacam.camera.MediaItem
import `in`.satishyadav.chhayacam.camera.MediaPagerHelper
import `in`.satishyadav.chhayacam.data.MediaRepository
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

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
    val scope = rememberCoroutineScope()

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
            val isCurrentPage = page == pagerState.currentPage
            if (MediaPagerHelper.isVideoItem(item)) {
                InAppVideoPlayerPage(
                    item = item,
                    isActivePage = isCurrentPage
                )
            } else {
                PhotoPagerPage(
                    item = item,
                    mediaRepository = mediaRepository
                )
            }
        }

        // Subtle Previous (<) chevron button
        if (pagerState.currentPage > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(overlay.controlSurface)
                    .border(1.dp, overlay.controlBorder, CircleShape)
                    .clickable {
                        scope.launch {
                            pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous",
                    tint = overlay.onSurface
                )
            }
        }

        // Subtle Next (>) chevron button
        if (pagerState.currentPage < items.lastIndex) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(overlay.controlSurface)
                    .border(1.dp, overlay.controlBorder, CircleShape)
                    .clickable {
                        scope.launch {
                            pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(items.lastIndex))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Next",
                    tint = overlay.onSurface
                )
            }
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
                    text = if (MediaPagerHelper.isVideoItem(currentItem)) "Video Details" else "Photo Details",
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
                    if (!MediaPagerHelper.isVideoItem(currentItem)) {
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
private fun PhotoPagerPage(
    item: MediaItem,
    mediaRepository: MediaRepository
) {
    var bitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(item.uri) {
        bitmap = mediaRepository.loadFullBitmap(item.uri)
    }

    // Only intercept pan/zoom gestures when zoomed in, so single-finger horizontal swipes
    // flow cleanly to HorizontalPager for Previous/Next photo browsing.
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1.05f) offset + panChange else Offset.Zero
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
            .then(
                if (scale > 1.05f) Modifier.transformable(state = transformState)
                else Modifier
            ),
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
    }
}

@Composable
private fun InAppVideoPlayerPage(
    item: MediaItem,
    isActivePage: Boolean
) {
    val overlay = ChhayaTheme.overlay
    var videoViewRef by remember(item.uri) { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember(item.uri) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(item.uri) { mutableStateOf(false) }
    var isMuted by remember(item.uri) { mutableStateOf(false) }
    var durationMs by remember(item.uri) { mutableIntStateOf(0) }
    var positionMs by remember(item.uri) { mutableIntStateOf(0) }

    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            videoViewRef?.pause()
            isPlaying = false
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            videoViewRef?.let { vv ->
                positionMs = vv.currentPosition.coerceAtLeast(0)
            }
            delay(200L)
        }
    }

    DisposableEffect(item.uri) {
        onDispose {
            try {
                videoViewRef?.stopPlayback()
            } catch (_: Exception) {
            }
            mediaPlayerRef = null
            videoViewRef = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    videoViewRef = this
                    setVideoURI(item.uri)
                    setOnPreparedListener { mp ->
                        mediaPlayerRef = mp
                        durationMs = mp.duration.coerceAtLeast(0)
                        mp.isLooping = true
                        mp.setVolume(if (isMuted) 0f else 1f, if (isMuted) 0f else 1f)
                        seekTo(1)
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = 0
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.Center)
                .clickable {
                    val vv = videoViewRef ?: return@clickable
                    if (isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                }
        )

        // Bottom video transport controls (Play/Pause, SeekBar, Time, Mute toggle)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .border(1.dp, overlay.controlBorder, RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = overlay.sheetSurface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        val vv = videoViewRef ?: return@IconButton
                        if (isPlaying) {
                            vv.pause()
                            isPlaying = false
                        } else {
                            vv.start()
                            isPlaying = true
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause video" else "Play video",
                        tint = overlay.onSurface
                    )
                }

                Text(
                    text = formatDuration(positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = overlay.onSurfaceMuted
                )

                Slider(
                    value = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
                    onValueChange = { fraction ->
                        val target = (fraction * durationMs).toInt()
                        positionMs = target
                        videoViewRef?.seekTo(target)
                    },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = overlay.onSurface,
                        activeTrackColor = overlay.onSurface,
                        inactiveTrackColor = overlay.controlBorder
                    )
                )

                Text(
                    text = formatDuration(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = overlay.onSurfaceMuted
                )

                IconButton(
                    onClick = {
                        val next = !isMuted
                        isMuted = next
                        mediaPlayerRef?.setVolume(if (next) 0f else 1f, if (next) 0f else 1f)
                    }
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = if (isMuted) "Unmute" else "Mute",
                        tint = overlay.onSurface
                    )
                }
            }
        }
    }
}

private fun formatDuration(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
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
        type = if (MediaPagerHelper.isVideoItem(item)) "video/mp4" else "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share capture"))
    } catch (_: Exception) {
    }
}
