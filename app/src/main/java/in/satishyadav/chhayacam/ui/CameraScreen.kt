package `in`.satishyadav.chhayacam.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.satishyadav.chhayacam.R
import `in`.satishyadav.chhayacam.camera.CameraMode
import `in`.satishyadav.chhayacam.camera.CameraUiState
import `in`.satishyadav.chhayacam.camera.CameraViewModel
import `in`.satishyadav.chhayacam.camera.OrientationHelper
import `in`.satishyadav.chhayacam.ui.components.AboutDialog
import `in`.satishyadav.chhayacam.ui.components.BottomCameraBar
import `in`.satishyadav.chhayacam.ui.components.FilterTray
import `in`.satishyadav.chhayacam.ui.components.ProControlStrip
import `in`.satishyadav.chhayacam.ui.components.RecordingTimerBadge
import `in`.satishyadav.chhayacam.ui.components.TopCameraBar
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    uiState: CameraUiState
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val overlay = ChhayaTheme.overlay

    var hasCameraPermission by remember {
        mutableStateOf(hasPermission(context, Manifest.permission.CAMERA))
    }
    var hasAudioPermission by remember {
        mutableStateOf(hasPermission(context, Manifest.permission.RECORD_AUDIO))
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionRequestedOnce = true
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        viewModel.startRecording(withAudio = granted)
    }

    // Track device orientation (0°, 90°, 180°, 270°) for capture metadata and smooth icon rotation.
    val orientationListener = remember(context) {
        object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                viewModel.onDeviceOrientationChanged(orientation)
            }
        }
    }

    // Re-check permissions & manage orientation listener across lifecycle transitions.
    DisposableEffect(lifecycleOwner, orientationListener) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasCameraPermission = hasPermission(context, Manifest.permission.CAMERA)
                    hasAudioPermission = hasPermission(context, Manifest.permission.RECORD_AUDIO)
                    if (hasCameraPermission) {
                        viewModel.refreshLatestMedia()
                    }
                    if (orientationListener.canDetectOrientation()) {
                        orientationListener.enable()
                    }
                }

                Lifecycle.Event.ON_PAUSE -> {
                    orientationListener.disable()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable()
        }
        onDispose {
            orientationListener.disable()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        PermissionGateScreen(
            showOpenSettings = permissionRequestedOnce,
            onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = { openAppSettings(context) }
        )
        return
    }

    LaunchedEffect(uiState.activeMode, uiState.lensFacing, hasCameraPermission) {
        viewModel.bindCamera(lifecycleOwner)
    }

    val surfaceRequest by viewModel.surfaceRequest.collectAsStateWithLifecycle()
    val coordinateTransformer = remember { MutableCoordinateTransformer() }

    // Smooth shortest-angle rotation for small viewfinder icons (never jumps 270°).
    var targetIconRotation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(uiState.deviceOrientationDegrees) {
        targetIconRotation = OrientationHelper.shortestAngleTarget(
            currentAngle = targetIconRotation,
            deviceDegrees = uiState.deviceOrientationDegrees
        )
    }
    val iconRotation by animateFloatAsState(
        targetValue = targetIconRotation,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "iconOrientationRotation"
    )

    // Soft Coffee-toned transition veil when switching between back and front lenses.
    val flipFade = remember { Animatable(0f) }
    LaunchedEffect(uiState.cameraFlipCount) {
        if (uiState.cameraFlipCount > 0) {
            flipFade.snapTo(0.28f)
            flipFade.animateTo(0f, animationSpec = tween(durationMillis = 260))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overlay.surface)
    ) {
        // Full-bleed distraction-free camera viewfinder
        surfaceRequest?.let { request ->
            CameraXViewfinder(
                surfaceRequest = request,
                coordinateTransformer = coordinateTransformer,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(request) {
                        detectTapGestures { viewOffset ->
                            if (uiState.showFilterTray) {
                                viewModel.dismissFilterTray()
                                return@detectTapGestures
                            }
                            val surfaceOffset = with(coordinateTransformer) {
                                viewOffset.transform()
                            }
                            viewModel.onTapToFocus(viewOffset, surfaceOffset, request)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                viewModel.onPinchZoom(zoom)
                            }
                        }
                    }
            )
        }

        // Optional non-destructive Coffee look tint overlay when a preset is selected
        if (uiState.activePreset.tintAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(uiState.activePreset.tintColor.copy(alpha = uiState.activePreset.tintAlpha))
            )
        }

        // Subtle Coffee transition fade during lens switch
        if (flipFade.value > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(overlay.surface.copy(alpha = flipFade.value))
            )
        }

        // Softly translucent top gradient scrim (keeps icons crisp without darkening scene)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(overlay.topBarScrim, Color.Transparent)
                    )
                )
        )

        // Softly translucent bottom gradient scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, overlay.bottomBarScrim)
                    )
                )
        )

        // Subtle focus reticle shown briefly after tap-to-focus
        uiState.focusPoint?.let { pt ->
            FocusReticle(point = pt, color = overlay.focusReticle)
        }

        // Top Bar: Theme toggle (left), Filters + Settings + small circular "i" (right)
        TopCameraBar(
            themeMode = uiState.themeMode,
            filterActive = uiState.showFilterTray || uiState.activePreset.tintAlpha > 0f,
            settingsExpanded = uiState.showSettingsMenu,
            mirrorFrontCamera = uiState.mirrorFrontCamera,
            shutterSoundEnabled = uiState.shutterSoundEnabled,
            capabilities = uiState.proCapabilities,
            iconRotation = iconRotation,
            onCycleTheme = viewModel::cycleThemeMode,
            onToggleFilters = viewModel::toggleFilterTray,
            onSettingsExpandedChange = viewModel::setSettingsMenuExpanded,
            onToggleMirrorFront = viewModel::toggleMirrorFrontCamera,
            onToggleShutterSound = viewModel::toggleShutterSound,
            onOpenAbout = { viewModel.setAboutDialogVisible(true) },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Recording timer badge ONLY while actively recording video
        AnimatedVisibility(
            visible = uiState.isRecording,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 92.dp)
        ) {
            RecordingTimerBadge(seconds = uiState.recordingSeconds)
        }

        // Transient error / status toast pill (only on errors)
        val bannerMessage = uiState.statusMessage ?: uiState.cameraError
        AnimatedVisibility(
            visible = bannerMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 96.dp, start = 24.dp, end = 24.dp)
        ) {
            Surface(
                color = overlay.sheetSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(
                    width = 1.dp,
                    color = overlay.controlBorder,
                    shape = RoundedCornerShape(16.dp)
                )
            ) {
                Text(
                    text = bannerMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = overlay.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Bottom Stack: optional Filter Tray / Pro Controls + Mode Strip + Shutter Row
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = uiState.showFilterTray,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                FilterTray(
                    activePreset = uiState.activePreset,
                    onSelectPreset = viewModel::selectPreset,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            AnimatedVisibility(
                visible = uiState.activeMode == CameraMode.PRO && !uiState.showFilterTray,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                ProControlStrip(
                    capabilities = uiState.proCapabilities,
                    settings = uiState.proSettings,
                    onUpdateSettings = viewModel::updateProSettings,
                    onReset = viewModel::resetProSettings,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            BottomCameraBar(
                activeMode = uiState.activeMode,
                isCapturing = uiState.isCapturing,
                isRecording = uiState.isRecording,
                lastThumbnail = uiState.lastCaptureThumbnail,
                lastCaptureIsVideo = uiState.lastCaptureIsVideo,
                iconRotation = iconRotation,
                cameraFlipCount = uiState.cameraFlipCount,
                onSelectMode = viewModel::selectMode,
                onShutterClick = {
                    if (uiState.activeMode == CameraMode.VIDEO) {
                        if (uiState.isRecording) {
                            viewModel.stopRecording()
                        } else if (hasAudioPermission) {
                            viewModel.startRecording(withAudio = true)
                        } else {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    } else {
                        viewModel.capturePhoto()
                    }
                },
                onThumbnailClick = {
                    uiState.lastCaptureUri?.let { uri ->
                        openMediaInGallery(context, uri, uiState.lastCaptureIsVideo)
                    }
                },
                onFlipCamera = viewModel::toggleLensFacing
            )
        }

        if (uiState.showAboutDialog) {
            AboutDialog(onDismiss = { viewModel.setAboutDialogVisible(false) })
        }
    }
}

@Composable
private fun FocusReticle(
    point: Offset,
    color: Color
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val boxSize = 68.dp.toPx()
        val half = boxSize / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(point.x - half, point.y - half),
            size = Size(boxSize, boxSize),
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
            style = Stroke(width = 1.6.dp.toPx())
        )
    }
}

@Composable
private fun PermissionGateScreen(
    showOpenSettings: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val overlay = ChhayaTheme.overlay
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overlay.surface)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(overlay.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = overlay.onSurface,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.titleLarge,
                color = overlay.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.permission_body),
                style = MaterialTheme.typography.bodyMedium,
                color = overlay.onSurfaceMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(28.dp))
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = overlay.onSurface,
                    contentColor = overlay.surface
                ),
                shape = RoundedCornerShape(24.dp)
            ) {
                Text(
                    text = stringResource(R.string.permission_button),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            if (showOpenSettings) {
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onOpenSettings) {
                    Text(
                        text = stringResource(R.string.permission_settings_button),
                        color = overlay.onSurfaceMuted
                    )
                }
            }
        }
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

private fun openMediaInGallery(context: Context, uri: Uri, isVideo: Boolean) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, if (isVideo) "video/*" else "image/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
