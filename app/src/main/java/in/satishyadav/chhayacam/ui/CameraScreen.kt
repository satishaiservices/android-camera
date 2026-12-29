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
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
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
import `in`.satishyadav.chhayacam.camera.FilmFilter
import `in`.satishyadav.chhayacam.camera.OrientationHelper
import `in`.satishyadav.chhayacam.ui.components.AboutDialog
import `in`.satishyadav.chhayacam.ui.components.BottomCameraBar
import `in`.satishyadav.chhayacam.ui.components.BurstCounterBadge
import `in`.satishyadav.chhayacam.ui.components.FilterTray
import `in`.satishyadav.chhayacam.ui.components.HistogramOverlay
import `in`.satishyadav.chhayacam.ui.components.ProControlPanel
import `in`.satishyadav.chhayacam.ui.components.RecordingTimerBadge
import `in`.satishyadav.chhayacam.ui.components.TopCameraBar
import `in`.satishyadav.chhayacam.ui.components.VideoControlBar
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    uiState: CameraUiState,
    volumeShutterTrigger: Int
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

    val orientationListener = remember(context) {
        object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                viewModel.onDeviceOrientationChanged(orientation)
            }
        }
    }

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
                    viewModel.stopBurstShot()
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

    val handleShutterAction = {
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
    }

    LaunchedEffect(volumeShutterTrigger) {
        if (volumeShutterTrigger > 0 && hasCameraPermission && !uiState.showAboutDialog) {
            handleShutterAction()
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

    val analysisActive = uiState.activeMode == CameraMode.PRO &&
        (uiState.histogramEnabled || uiState.focusPeakingEnabled)
    // Rebind only when transitioning between Original (no GPU effect) and any graded film filter;
    // switching among the 14 graded filters updates the live GLSL uniform instantly with zero rebind.
    val gpuEffectActive = uiState.activeFilter != FilmFilter.ORIGINAL

    LaunchedEffect(
        uiState.activeMode,
        uiState.lensFacing,
        uiState.captureFormat,
        uiState.selectedPhotoResolution,
        uiState.selectedVideoResolution,
        uiState.selectedVideoFps,
        gpuEffectActive,
        analysisActive,
        hasCameraPermission
    ) {
        viewModel.bindCamera(lifecycleOwner)
    }

    val surfaceRequest by viewModel.surfaceRequest.collectAsStateWithLifecycle()
    val histogramData by viewModel.histogramData.collectAsStateWithLifecycle()
    val focusPeakingBitmap by viewModel.focusPeakingBitmap.collectAsStateWithLifecycle()
    val coordinateTransformer = remember { MutableCoordinateTransformer() }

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
        // Full-bleed distraction-free camera viewfinder (filters rendered via GPU CameraEffect)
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

        // Optional real-time Focus Peaking overlay (Pro mode only)
        if (uiState.activeMode == CameraMode.PRO && uiState.focusPeakingEnabled) {
            focusPeakingBitmap?.let { bmp ->
                val peakingImage = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = peakingImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Subtle Coffee transition fade during lens switch
        if (flipFade.value > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(overlay.surface.copy(alpha = flipFade.value))
            )
        }

        // Softly translucent top gradient scrim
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
                .height(240.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, overlay.bottomBarScrim)
                    )
                )
        )

        uiState.focusPoint?.let { pt ->
            FocusReticle(point = pt, color = overlay.focusReticle)
        }

        TopCameraBar(
            themeMode = uiState.themeMode,
            flashSetting = uiState.flashSetting,
            filterActive = uiState.showFilterTray || gpuEffectActive,
            settingsExpanded = uiState.showSettingsMenu,
            mirrorFrontCamera = uiState.mirrorFrontCamera,
            shutterSoundEnabled = uiState.shutterSoundEnabled,
            volumeKeyShutterEnabled = uiState.volumeKeyShutterEnabled,
            selectedPhotoResolution = uiState.selectedPhotoResolution,
            selectedVideoResolution = uiState.selectedVideoResolution,
            rawToggleAvailable = uiState.isRawToggleAvailable,
            capabilities = uiState.proCapabilities,
            iconRotation = iconRotation,
            onCycleTheme = viewModel::cycleThemeMode,
            onCycleFlash = viewModel::cycleFlashSetting,
            onToggleFilters = viewModel::toggleFilterTray,
            onSettingsExpandedChange = viewModel::setSettingsMenuExpanded,
            onToggleMirrorFront = viewModel::toggleMirrorFrontCamera,
            onToggleShutterSound = viewModel::toggleShutterSound,
            onToggleVolumeKeyShutter = viewModel::toggleVolumeKeyShutter,
            onSelectPhotoResolution = viewModel::selectPhotoResolution,
            onSelectVideoResolution = viewModel::selectVideoResolution,
            onOpenAbout = { viewModel.setAboutDialogVisible(true) },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Live RGB / Luminance Histogram overlay in top-left below bar (Pro mode only)
        AnimatedVisibility(
            visible = uiState.activeMode == CameraMode.PRO &&
                uiState.histogramEnabled &&
                histogramData != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 92.dp, start = 16.dp)
        ) {
            histogramData?.let { HistogramOverlay(data = it) }
        }

        AnimatedVisibility(
            visible = uiState.isRecording,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 92.dp)
        ) {
            RecordingTimerBadge(
                seconds = uiState.recordingSeconds,
                isPaused = uiState.isRecordingPaused
            )
        }

        AnimatedVisibility(
            visible = uiState.isBursting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 92.dp)
        ) {
            BurstCounterBadge(count = uiState.burstCount)
        }

        val bannerMessage = uiState.statusMessage ?: uiState.cameraError ?: uiState.extensionFallbackMessage
        AnimatedVisibility(
            visible = bannerMessage != null && !uiState.isRecording && !uiState.isBursting,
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
                    activeFilter = uiState.activeFilter,
                    onSelectFilter = viewModel::selectFilter,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            AnimatedVisibility(
                visible = uiState.activeMode == CameraMode.VIDEO && !uiState.showFilterTray,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                VideoControlBar(
                    profiles = uiState.proCapabilities.availableVideoProfiles,
                    activeProfile = uiState.activeVideoProfile,
                    selectedFps = uiState.selectedVideoFps,
                    hasFlashUnit = uiState.proCapabilities.hasFlashUnit,
                    torchEnabled = uiState.videoTorchEnabled,
                    isRecording = uiState.isRecording,
                    onSelectPreset = viewModel::selectVideoPreset,
                    onSelectFps = viewModel::selectVideoFps,
                    onToggleTorch = viewModel::toggleVideoTorch,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            AnimatedVisibility(
                visible = uiState.activeMode == CameraMode.PRO && !uiState.showFilterTray,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                ProControlPanel(
                    capabilities = uiState.proCapabilities,
                    settings = uiState.proSettings,
                    activeTab = uiState.activeProTab,
                    captureFormat = uiState.captureFormat,
                    rawToggleAvailable = uiState.isRawToggleAvailable,
                    histogramEnabled = uiState.histogramEnabled,
                    focusPeakingEnabled = uiState.focusPeakingEnabled,
                    onSelectTab = viewModel::selectProTab,
                    onUpdateSettings = viewModel::updateProSettings,
                    onSelectFormat = viewModel::selectCaptureFormat,
                    onToggleHistogram = viewModel::toggleHistogram,
                    onToggleFocusPeaking = viewModel::toggleFocusPeaking,
                    onReset = viewModel::resetProSettings,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            BottomCameraBar(
                activeMode = uiState.activeMode,
                isCapturing = uiState.isCapturing,
                isBursting = uiState.isBursting,
                isRecording = uiState.isRecording,
                isRecordingPaused = uiState.isRecordingPaused,
                isMicMuted = uiState.isMicMuted,
                lastThumbnail = uiState.lastCaptureThumbnail,
                lastCaptureIsVideo = uiState.lastCaptureIsVideo,
                iconRotation = iconRotation,
                cameraFlipCount = uiState.cameraFlipCount,
                onSelectMode = viewModel::selectMode,
                onShutterClick = handleShutterAction,
                onBurstStart = viewModel::startBurstShot,
                onBurstStop = viewModel::stopBurstShot,
                onPauseResumeClick = viewModel::togglePauseResumeRecording,
                onToggleMicMute = viewModel::toggleMicMute,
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
