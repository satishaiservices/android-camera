package `in`.satishyadav.chhayacam.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.text.font.FontWeight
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
import `in`.satishyadav.chhayacam.camera.CaptureFormat
import `in`.satishyadav.chhayacam.camera.ExtraMode
import `in`.satishyadav.chhayacam.camera.FilmFilter
import `in`.satishyadav.chhayacam.camera.OrientationHelper
import `in`.satishyadav.chhayacam.ui.components.BottomCameraBar
import `in`.satishyadav.chhayacam.ui.components.BurstCounterBadge
import `in`.satishyadav.chhayacam.ui.components.FilterTray
import `in`.satishyadav.chhayacam.ui.components.FramingAidsOverlay
import `in`.satishyadav.chhayacam.ui.components.HistogramOverlay
import `in`.satishyadav.chhayacam.ui.components.ProControlPanel
import `in`.satishyadav.chhayacam.ui.components.RecordingTimerBadge
import `in`.satishyadav.chhayacam.ui.components.TopCameraBar
import `in`.satishyadav.chhayacam.ui.components.VideoControlBar
import `in`.satishyadav.chhayacam.ui.theme.ChhayaTheme
import kotlin.math.atan2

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

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.setGpsLocationTagEnabled(granted)
    }

    // Custom Save Folder picker via Storage Access Framework (SAF)
    val saveFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
                val docId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
                val display = docId.substringAfter(':').ifBlank { docId }
                viewModel.setCustomSaveFolder(treeUri.toString(), display)
            } catch (_: Exception) {
                viewModel.resetSaveFolderToDefault()
            }
        }
    }

    // Horizon Leveler accelerometer sensor (active ONLY when toggle is ON)
    DisposableEffect(context, uiState.horizonLevelerEnabled) {
        if (!uiState.horizonLevelerEnabled) return@DisposableEffect onDispose {}
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                val tiltDeg = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                viewModel.updateHorizonTilt(tiltDeg)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) {
            sensorManager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { sensorManager?.unregisterListener(listener) }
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

                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    viewModel.stopBurstShot()
                    viewModel.stopRecordingIfActive()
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

    val anyOverlayOpen = uiState.showSettingsScreen || uiState.showAboutScreen || uiState.showMediaViewer

    LaunchedEffect(volumeShutterTrigger) {
        if (volumeShutterTrigger > 0 && hasCameraPermission && !anyOverlayOpen) {
            handleShutterAction()
        }
    }

    // System back closes open screens gracefully
    BackHandler(enabled = anyOverlayOpen || uiState.activeExtraMode != null) {
        when {
            uiState.showMediaViewer -> viewModel.closeMediaViewer()
            uiState.showAboutScreen -> viewModel.setAboutScreenVisible(false)
            uiState.showSettingsScreen -> viewModel.setSettingsScreenVisible(false)
            uiState.activeExtraMode != null -> viewModel.exitExtraMode()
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
    val gpuEffectActive = uiState.activeFilter != FilmFilter.ORIGINAL

    // NOTE: activeFilter / gpuEffectActive are intentionally NOT keys here so switching
    // between ANY of the 15 filters updates the GPU shader uniform in-place (<1ms, zero rebind).
    LaunchedEffect(
        uiState.activeMode,
        uiState.activeExtraMode,
        uiState.lensFacing,
        uiState.captureFormat,
        uiState.selectedPhotoResolution,
        uiState.selectedVideoResolution,
        uiState.selectedVideoFps,
        analysisActive,
        hasCameraPermission
    ) {
        viewModel.bindCamera(lifecycleOwner)
    }

    val surfaceRequest by viewModel.surfaceRequest.collectAsStateWithLifecycle()
    val histogramData by viewModel.histogramData.collectAsStateWithLifecycle()
    val focusPeakingBitmap by viewModel.focusPeakingBitmap.collectAsStateWithLifecycle()
    val qrResult by viewModel.qrCodeResult.collectAsStateWithLifecycle()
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
                            val rawTransformed = with(coordinateTransformer) {
                                viewOffset.transform()
                            }
                            // Guarantee tap-to-focus fires immediately even if matrix is initializing
                            val safeSurfaceOffset = if (
                                rawTransformed.x.isFinite() && rawTransformed.y.isFinite()
                            ) {
                                rawTransformed
                            } else {
                                Offset(
                                    x = (viewOffset.x / size.width.coerceAtLeast(1)) * request.resolution.width,
                                    y = (viewOffset.y / size.height.coerceAtLeast(1)) * request.resolution.height
                                )
                            }
                            viewModel.onTapToFocus(viewOffset, safeSurfaceOffset, request)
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

        // Optional Focus Peaking overlay (Pro mode only)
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

        // Optional Framing Aids (Rule of Thirds, Golden Ratio, Horizon Leveler — ALL OFF by default)
        FramingAidsOverlay(
            showRuleOfThirds = uiState.gridRuleOfThirdsEnabled,
            showGoldenRatio = uiState.gridGoldenRatioEnabled,
            showHorizonLeveler = uiState.horizonLevelerEnabled,
            horizonTiltDegrees = uiState.horizonTiltDegrees,
            lineColor = overlay.focusReticle,
            levelColor = Color(0xFFD8B894)
        )

        if (flipFade.value > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(overlay.surface.copy(alpha = flipFade.value))
            )
        }

        // Softly translucent gradient scrims
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(overlay.topBarScrim, Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, overlay.bottomBarScrim)))
        )

        uiState.focusPoint?.let { pt ->
            FocusReticle(point = pt, color = overlay.focusReticle)
        }

        TopCameraBar(
            themeMode = uiState.themeMode,
            flashSetting = uiState.flashSetting,
            hasFlashUnit = uiState.proCapabilities.hasFlashUnit,
            filterActive = uiState.showFilterTray || gpuEffectActive,
            iconRotation = iconRotation,
            onCycleTheme = viewModel::cycleThemeMode,
            onCycleFlash = viewModel::cycleFlashSetting,
            onToggleFilters = viewModel::toggleFilterTray,
            onOpenSettings = { viewModel.setSettingsScreenVisible(true) },
            onOpenAbout = { viewModel.setAboutScreenVisible(true) },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Active Extra Mode pill (only when user picked one from Settings -> Extra Modes)
        AnimatedVisibility(
            visible = uiState.activeExtraMode != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 74.dp)
        ) {
            uiState.activeExtraMode?.let { extra ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = overlay.sheetSurface,
                    modifier = Modifier.border(1.dp, overlay.controlBorder, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when (extra) {
                                ExtraMode.TIME_LAPSE -> if (uiState.isTimeLapseRunning) {
                                    "Time-Lapse · ${uiState.timeLapseFrameCount} frames"
                                } else {
                                    "Time-Lapse · ${uiState.timeLapseIntervalSec}s"
                                }

                                ExtraMode.PANORAMA -> "Panorama · ${uiState.panoramaFrameCount} frames"
                                else -> extra.label
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = overlay.onSurface
                        )
                        if (extra == ExtraMode.PANORAMA && uiState.panoramaFrameCount >= 2) {
                            Text(
                                text = "Stitch",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = overlay.surface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(overlay.onSurface)
                                    .clickable { viewModel.finishPanoramaStitch() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Exit ${extra.label}",
                            tint = overlay.onSurfaceMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { viewModel.exitExtraMode() }
                        )
                    }
                }
            }
        }

        // Panorama capture guidance bar (center alignment line, thumbnails, progress, Done/Stitch)
        AnimatedVisibility(
            visible = uiState.activeExtraMode == ExtraMode.PANORAMA,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = overlay.sheetSurface.copy(alpha = 0.80f),
                modifier = Modifier.border(1.dp, overlay.controlBorder, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when {
                            uiState.panoramaFrameCount == 0 -> "Tap shutter to start · Pan slowly right →"
                            uiState.panoramaFrameCount == 1 -> "Pan slowly right → · Keep arrow centered"
                            else -> "Keep arrow centered · ${uiState.panoramaFrameCount} frames captured"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = overlay.onSurface
                    )
                    // Horizontal center alignment strip + live captured thumbnails
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(overlay.controlSurface)
                            .border(1.dp, overlay.controlBorder, RoundedCornerShape(10.dp))
                    ) {
                        // Horizontal guide line
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .align(Alignment.Center)
                                .background(overlay.onSurface.copy(alpha = 0.45f))
                        )
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            uiState.panoramaThumbnails.forEach { thumb ->
                                val bmp = remember(thumb) { thumb.asImageBitmap() }
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                )
                            }
                            repeat((6 - uiState.panoramaThumbnails.size).coerceAtLeast(0)) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                        // Center alignment arrow/crosshair
                        Box(
                            modifier = Modifier
                                .size(2.dp, 26.dp)
                                .align(Alignment.Center)
                                .background(overlay.onSurface)
                        )
                    }
                    if (uiState.panoramaFrameCount >= 2) {
                        Text(
                            text = "Done · Stitch Panorama",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = overlay.surface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(overlay.onSurface)
                                .clickable { viewModel.finishPanoramaStitch() }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Offline QR Scanner decoded bottom sheet / pill with Copy and Open (URL) actions
        AnimatedVisibility(
            visible = uiState.activeExtraMode == ExtraMode.QR_SCANNER && !qrResult.isNullOrBlank(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 18.dp, end = 18.dp, bottom = 180.dp)
        ) {
            val decoded = qrResult.orEmpty()
            val isOpenable = decoded.startsWith("http://", ignoreCase = true) ||
                decoded.startsWith("https://", ignoreCase = true) ||
                decoded.startsWith("mailto:", ignoreCase = true) ||
                decoded.startsWith("tel:", ignoreCase = true)

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = overlay.sheetSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, overlay.controlBorder, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (decoded.startsWith("WIFI:", ignoreCase = true)) "Wi-Fi QR Detected"
                        else if (isOpenable) "Link Detected"
                        else "QR / Barcode Detected",
                        style = MaterialTheme.typography.titleMedium,
                        color = overlay.onSurface
                    )
                    Text(
                        text = decoded,
                        style = MaterialTheme.typography.bodySmall,
                        color = overlay.onSurfaceMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("QR", decoded))
                            viewModel.clearQrScanResult()
                        }) {
                            Text("Copy", color = overlay.onSurface)
                        }
                        if (isOpenable) {
                            TextButton(onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(decoded)))
                                } catch (_: Exception) {
                                }
                                viewModel.clearQrScanResult()
                            }) {
                                Text("Open", color = overlay.onSurface)
                            }
                        }
                        TextButton(onClick = { viewModel.clearQrScanResult() }) {
                            Text("Dismiss", color = overlay.onSurfaceMuted)
                        }
                    }
                }
            }
        }

        // Live RGB / Luminance Histogram overlay (Pro mode only)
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

        val bannerMessage = uiState.statusMessage ?: uiState.cameraError
        AnimatedVisibility(
            visible = bannerMessage != null && !uiState.isRecording && !uiState.isBursting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 112.dp, start = 24.dp, end = 24.dp)
        ) {
            Surface(
                color = overlay.sheetSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(1.dp, overlay.controlBorder, RoundedCornerShape(16.dp))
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
                visible = uiState.activeExtraMode == ExtraMode.TIME_LAPSE && !uiState.showFilterTray,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = overlay.sheetSurface,
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .border(1.dp, overlay.controlBorder, RoundedCornerShape(18.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(1, 2, 5, 10).forEach { sec ->
                            val selected = uiState.timeLapseIntervalSec == sec
                            Text(
                                text = "${sec}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) overlay.surface else overlay.onSurface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) overlay.onSurface else Color.Transparent)
                                    .clickable { viewModel.setTimeLapseInterval(sec) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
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
                recordingPhase = uiState.recordingPhase,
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
                onThumbnailClick = { viewModel.openMediaViewer() },
                onFlipCamera = viewModel::toggleLensFacing
            )
        }

        // Full-screen Coffee Material 3 Settings Screen
        AnimatedVisibility(
            visible = uiState.showSettingsScreen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            SettingsScreen(
                uiState = uiState,
                onClose = { viewModel.setSettingsScreenVisible(false) },
                onSelectExtraMode = viewModel::selectExtraMode,
                onSelectPhotoResolution = viewModel::selectPhotoResolution,
                onSelectVideoResolution = viewModel::selectVideoResolution,
                onToggleRaw = { enabled ->
                    viewModel.selectCaptureFormat(
                        if (enabled) CaptureFormat.RAW_JPEG else CaptureFormat.JPEG
                    )
                },
                onToggleRuleOfThirds = viewModel::toggleGridRuleOfThirds,
                onToggleGoldenRatio = viewModel::toggleGridGoldenRatio,
                onToggleHorizonLeveler = viewModel::toggleHorizonLeveler,
                onToggleVolumeShutter = viewModel::toggleVolumeKeyShutter,
                onToggleMirrorFront = viewModel::toggleMirrorFrontCamera,
                onToggleShutterSound = viewModel::toggleShutterSound,
                onRequestGpsToggle = { enable ->
                    if (!enable) {
                        viewModel.setGpsLocationTagEnabled(false)
                    } else {
                        val fine = hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                        val coarse = hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (fine || coarse) {
                            viewModel.setGpsLocationTagEnabled(true)
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    }
                },
                onChangeSaveFolder = { saveFolderPickerLauncher.launch(null) },
                onResetSaveFolder = { viewModel.resetSaveFolderToDefault() },
                onUpdateWatermark = viewModel::updateWatermarkSettings
            )
        }

        // Full-screen In-App Photo Preview Viewer with swipe, zoom, EXIF, share, delete
        AnimatedVisibility(
            visible = uiState.showMediaViewer,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            MediaViewerScreen(
                items = uiState.recentMedia,
                mediaRepository = viewModel.mediaRepository,
                onClose = viewModel::closeMediaViewer,
                onDelete = viewModel::deleteMediaItem
            )
        }

        // Full-screen About ("i") Screen with Satish Yadav developer info & clickable contacts
        AnimatedVisibility(
            visible = uiState.showAboutScreen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            AboutScreen(onClose = { viewModel.setAboutScreenVisible(false) })
        }
    }
}

@Composable
private fun FocusReticle(
    point: Offset,
    color: Color
) {
    val scaleAnim = remember(point) { Animatable(1.38f) }
    val alphaAnim = remember(point) { Animatable(1f) }
    LaunchedEffect(point) {
        scaleAnim.animateTo(1f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
        alphaAnim.animateTo(0.25f, animationSpec = tween(durationMillis = 900))
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val boxSize = 68.dp.toPx() * scaleAnim.value
        val half = boxSize / 2f
        drawRoundRect(
            color = color.copy(alpha = alphaAnim.value),
            topLeft = Offset(point.x - half, point.y - half),
            size = Size(boxSize, boxSize),
            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
            style = Stroke(width = 1.8.dp.toPx())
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
