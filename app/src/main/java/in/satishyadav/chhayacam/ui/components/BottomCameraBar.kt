package `in`.satishyadav.chhayacam.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.satishyadav.chhayacam.camera.CameraMode
import `in`.satishyadav.chhayacam.camera.VideoRecordingPhase
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import `in`.satishyadav.chhayacam.ui.theme.CoffeePalette

@Composable
fun BottomCameraBar(
    activeMode: CameraMode,
    isCapturing: Boolean,
    isBursting: Boolean,
    isRecording: Boolean,
    isRecordingPaused: Boolean,
    recordingPhase: VideoRecordingPhase,
    isMicMuted: Boolean,
    lastThumbnail: Bitmap?,
    lastCaptureIsVideo: Boolean,
    iconRotation: Float,
    cameraFlipCount: Int,
    onSelectMode: (CameraMode) -> Unit,
    onShutterClick: () -> Unit,
    onBurstStart: () -> Unit,
    onBurstStop: () -> Unit,
    onPauseResumeClick: () -> Unit,
    onToggleMicMute: () -> Unit,
    onThumbnailClick: () -> Unit,
    onFlipCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ModeStrip(
            activeMode = activeMode,
            onSelectMode = onSelectMode
        )

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Thumbnail when idle, Pause/Resume while actively recording video
            if (isRecording) {
                RecordingActionButton(
                    icon = if (isRecordingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (isRecordingPaused) "Resume recording" else "Pause recording",
                    active = isRecordingPaused,
                    iconRotation = iconRotation,
                    onClick = onPauseResumeClick
                )
            } else {
                ThumbnailButton(
                    thumbnail = lastThumbnail,
                    isVideo = lastCaptureIsVideo,
                    iconRotation = iconRotation,
                    onClick = onThumbnailClick
                )
            }

            // Center: Circular Shutter button (long-press triggers continuous Burst Shot)
            ShutterButton(
                isVideoMode = activeMode == CameraMode.VIDEO,
                isCapturing = isCapturing,
                isBursting = isBursting,
                isRecording = isRecording,
                isStopping = recordingPhase == VideoRecordingPhase.STOPPING,
                onClick = onShutterClick,
                onBurstStart = onBurstStart,
                onBurstStop = onBurstStop
            )

            // Right: Camera Flip when idle, dynamic Mic Mute while actively recording video
            if (isRecording) {
                RecordingActionButton(
                    icon = if (isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (isMicMuted) "Unmute microphone" else "Mute microphone",
                    active = isMicMuted,
                    iconRotation = iconRotation,
                    onClick = onToggleMicMute
                )
            } else {
                FlipCameraButton(
                    iconRotation = iconRotation,
                    cameraFlipCount = cameraFlipCount,
                    onClick = onFlipCamera
                )
            }
        }
    }
}

@Composable
private fun ModeStrip(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .horizontalScroll(scrollState)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMode.entries.forEach { mode ->
            val selected = mode == activeMode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (selected) overlay.activeChipBackground else overlay.controlSurface.copy(alpha = 0.0f)
                    )
                    .clickable(role = Role.Tab) { onSelectMode(mode) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) overlay.activeChipContent else overlay.onSurface.copy(alpha = 0.80f)
                )
            }
        }
    }
}

@Composable
private fun ThumbnailButton(
    thumbnail: Bitmap?,
    isVideo: Boolean,
    iconRotation: Float,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val imageBitmap = remember(thumbnail) { thumbnail?.asImageBitmap() }

    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(overlay.controlSurface)
            .border(1.5.dp, overlay.controlBorder, CircleShape)
            .clickable(enabled = thumbnail != null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Open last capture" },
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = iconRotation }
            )
            if (isVideo) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(overlay.controlSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = overlay.onSurface,
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationZ = iconRotation }
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = overlay.onSurfaceMuted,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer { rotationZ = iconRotation }
            )
        }
    }
}

@Composable
private fun ShutterButton(
    isVideoMode: Boolean,
    isCapturing: Boolean,
    isBursting: Boolean,
    isRecording: Boolean,
    isStopping: Boolean,
    onClick: () -> Unit,
    onBurstStart: () -> Unit,
    onBurstStop: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            isBursting -> 0.88f
            pressed -> 0.92f
            isCapturing -> 0.95f
            else -> 1f
        },
        animationSpec = tween(durationMillis = 120),
        label = "shutterScale"
    )
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 28.dp else 60.dp,
        animationSpec = tween(durationMillis = 180),
        label = "shutterInnerSize"
    )
    val innerRadius by animateDpAsState(
        targetValue = if (isRecording) 8.dp else 30.dp,
        animationSpec = tween(durationMillis = 180),
        label = "shutterInnerRadius"
    )

    val innerColor = if (isVideoMode || isRecording) {
        CoffeePalette.RecordingRed
    } else if (isBursting) {
        overlay.accent
    } else {
        overlay.shutterInnerFill
    }

    // In Video mode, use a simple instant clickable modifier (no burst/long-press interception)
    // so Start/Stop always responds immediately on tap.
    val shutterGestureModifier = if (isVideoMode) {
        Modifier.clickable(enabled = !isStopping, role = Role.Button, onClick = onClick)
    } else {
        Modifier.pointerInput(Unit) {
            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                val upBeforeTimeout = withTimeoutOrNull(longPressTimeout) {
                    waitForUpOrCancellation()
                }
                if (upBeforeTimeout != null) {
                    pressed = false
                    onClick()
                } else {
                    try {
                        onBurstStart()
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        onBurstStop()
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .size(76.dp)
            .alpha(if (isStopping) 0.5f else 1f)
            .scale(scale)
            .clip(CircleShape)
            .border(3.dp, overlay.shutterOuterRing, CircleShape)
            .then(shutterGestureModifier)
            .semantics {
                contentDescription = when {
                    isStopping -> "Finalizing recording"
                    isRecording -> "Stop recording"
                    isVideoMode -> "Start recording"
                    else -> "Capture photo. Hold for burst shot."
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerRadius))
                .background(innerColor)
                .border(
                    width = if (!isVideoMode && !isRecording) 1.dp else 0.dp,
                    color = overlay.controlBorder,
                    shape = RoundedCornerShape(innerRadius)
                )
        )
    }
}

@Composable
private fun RecordingActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    iconRotation: Float,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (active) overlay.activeChipBackground else overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) overlay.activeChipContent else overlay.onSurface,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { rotationZ = iconRotation }
        )
    }
}

@Composable
private fun FlipCameraButton(
    iconRotation: Float,
    cameraFlipCount: Int,
    onClick: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    val flipSpin by animateFloatAsState(
        targetValue = cameraFlipCount * 180f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "cameraFlipSpin"
    )
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(overlay.controlSurface)
            .border(1.dp, overlay.controlBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Switch camera" },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Cameraswitch,
            contentDescription = null,
            tint = overlay.onSurface,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { rotationZ = iconRotation + flipSpin }
        )
    }
}
