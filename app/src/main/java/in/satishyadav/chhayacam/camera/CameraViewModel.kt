package `in`.satishyadav.chhayacam.camera

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.SurfaceRequest
import androidx.camera.video.Recording
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import `in`.satishyadav.chhayacam.data.AppPreferences
import `in`.satishyadav.chhayacam.data.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = AppPreferences(application)
    val mediaRepository = MediaRepository(application)
    val cameraController = CameraController(application, mediaRepository)

    val surfaceRequest: StateFlow<SurfaceRequest?> = cameraController.surfaceRequest
    val histogramData: StateFlow<HistogramData?> = cameraController.histogramData
    val focusPeakingBitmap: StateFlow<Bitmap?> = cameraController.focusPeakingBitmap
    val qrCodeResult: StateFlow<String?> = cameraController.qrCodeResult

    private val _uiState = MutableStateFlow(
        CameraUiState(
            mirrorFrontCamera = preferences.mirrorFrontCamera,
            shutterSoundEnabled = preferences.shutterSoundEnabled,
            volumeKeyShutterEnabled = preferences.volumeKeyShutterEnabled,
            gridRuleOfThirdsEnabled = preferences.gridRuleOfThirdsEnabled,
            gridGoldenRatioEnabled = preferences.gridGoldenRatioEnabled,
            horizonLevelerEnabled = preferences.horizonLevelerEnabled,
            gpsLocationTagEnabled = preferences.gpsLocationTagEnabled,
            watermarkSettings = preferences.watermarkSettings
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    // ViewModel owns the single source-of-truth Recording instance so Compose recompositions
    // can never shadow or lose the active recording reference.
    private var activeRecording: Recording? = null
    private val stopGuard = AtomicBoolean(false)

    private var timerJob: Job? = null
    private var messageJob: Job? = null
    private var focusClearJob: Job? = null
    private var burstJob: Job? = null
    private var timeLapseJob: Job? = null
    private val panoramaFrameUris = mutableListOf<Uri>()

    init {
        refreshSaveFolderState()
        refreshLatestMedia()
    }

    private fun refreshSaveFolderState() {
        val resolved = mediaRepository.resolveFolder(preferences)
        _uiState.update {
            it.copy(
                saveFolderDisplayPath = resolved.displayPath,
                isCustomSaveFolder = resolved.isCustom
            )
        }
    }

    fun setCustomSaveFolder(treeUriString: String, displayName: String) {
        preferences.customSaveFolderUri = treeUriString
        preferences.customSaveFolderName = displayName
        refreshSaveFolderState()
        refreshLatestMedia()
        showStatusMessage("Save folder: $displayName")
    }

    fun resetSaveFolderToDefault() {
        preferences.customSaveFolderUri = null
        preferences.customSaveFolderName = null
        refreshSaveFolderState()
        refreshLatestMedia()
        showStatusMessage("Save folder reset to ${SaveFolderPolicy.DEFAULT_DISPLAY_PATH}")
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner) {
        val snapshot = _uiState.value
        val analysisNeeded = snapshot.activeMode == CameraMode.PRO &&
            (snapshot.histogramEnabled || snapshot.focusPeakingEnabled)
        cameraController.setAnalysisFlags(snapshot.histogramEnabled, snapshot.focusPeakingEnabled)
        cameraController.setQrScanEnabled(snapshot.activeExtraMode == ExtraMode.QR_SCANNER)

        viewModelScope.launch {
            try {
                val info = cameraController.bind(
                    lifecycleOwner = lifecycleOwner,
                    mode = snapshot.activeMode,
                    lensFacing = snapshot.lensFacing,
                    requestedFormat = snapshot.captureFormat,
                    selectedResolution = snapshot.selectedPhotoResolution,
                    selectedVideoResolution = snapshot.selectedVideoResolution,
                    selectedVideoFps = snapshot.selectedVideoFps,
                    flashSetting = snapshot.flashSetting,
                    videoTorchEnabled = snapshot.videoTorchEnabled,
                    activeFilter = snapshot.activeFilter,
                    activeExtraMode = snapshot.activeExtraMode,
                    enableAnalysis = analysisNeeded
                )
                _uiState.update { current ->
                    val withCapabilities = LensSwitchEvaluator.onLensCapabilitiesProbed(
                        current = current,
                        probedCapabilities = info.proCapabilities
                    )
                    withCapabilities.copy(
                        extensionActiveLabel = info.extensionActiveLabel,
                        extensionFallbackMessage = info.extensionFallbackMessage,
                        minZoomRatio = info.minZoomRatio,
                        maxZoomRatio = info.maxZoomRatio,
                        zoomRatio = 1f.coerceIn(info.minZoomRatio, info.maxZoomRatio),
                        cameraError = null
                    )
                }
                val updated = _uiState.value
                if (updated.activeMode == CameraMode.PRO) {
                    cameraController.applyProSettings(updated.proSettings, updated.proCapabilities)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(cameraError = e.message ?: "Unable to start camera")
                }
            }
        }
    }

    fun cycleThemeMode() {
        _uiState.update { it.copy(themeMode = it.themeMode.next()) }
    }

    fun cycleFlashSetting() {
        if (!_uiState.value.proCapabilities.hasFlashUnit) return
        val next = _uiState.value.flashSetting.next()
        _uiState.update { it.copy(flashSetting = next) }
        cameraController.applyFlashSetting(next)
    }

    fun toggleVideoTorch() {
        if (!_uiState.value.proCapabilities.hasFlashUnit) return
        val next = !_uiState.value.videoTorchEnabled
        _uiState.update { it.copy(videoTorchEnabled = next) }
        cameraController.setVideoTorch(next)
    }

    fun selectMode(mode: CameraMode) {
        stopBurstShot()
        stopTimeLapse()
        clearPanoramaFrames()
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update {
            it.copy(
                activeMode = mode,
                activeExtraMode = null,
                extensionFallbackMessage = null,
                showFilterTray = false
            )
        }
    }

    fun selectExtraMode(mode: ExtraMode) {
        if (mode !in _uiState.value.proCapabilities.availableExtraModes) return
        stopBurstShot()
        stopTimeLapse()
        clearPanoramaFrames()
        cameraController.clearQrCodeResult()
        _uiState.update {
            it.copy(
                activeExtraMode = mode,
                activeMode = if (mode == ExtraMode.SLOW_MOTION) CameraMode.VIDEO else CameraMode.PHOTO,
                showSettingsScreen = false,
                showFilterTray = false
            )
        }
    }

    fun exitExtraMode() {
        stopTimeLapse()
        clearPanoramaFrames()
        cameraController.clearQrCodeResult()
        _uiState.update { it.copy(activeExtraMode = null) }
    }

    fun clearQrScanResult() {
        cameraController.clearQrCodeResult()
    }

    fun setTimeLapseInterval(seconds: Int) {
        _uiState.update { it.copy(timeLapseIntervalSec = seconds) }
    }

    fun toggleTimeLapse() {
        if (_uiState.value.isTimeLapseRunning) {
            stopTimeLapse()
        } else {
            startTimeLapse()
        }
    }

    private fun startTimeLapse() {
        timeLapseJob?.cancel()
        _uiState.update { it.copy(isTimeLapseRunning = true, timeLapseFrameCount = 0) }
        timeLapseJob = viewModelScope.launch {
            var count = 0
            while (_uiState.value.isTimeLapseRunning) {
                count += 1
                val snap = _uiState.value
                val savedUri = suspendCancellableCoroutine<Uri?> { cont ->
                    cameraController.takePhoto(
                        lensFacing = snap.lensFacing,
                        mirrorFrontCamera = snap.mirrorFrontCamera,
                        playSound = false,
                        location = getLocationIfEnabled(),
                        burstSuffix = "_TL${count.toString().padStart(3, '0')}",
                        onSaved = { uri -> if (cont.isActive) cont.resume(uri) },
                        onError = { if (cont.isActive) cont.resume(null) }
                    )
                }
                if (savedUri != null) {
                    _uiState.update { it.copy(timeLapseFrameCount = count) }
                    onMediaCaptured(savedUri, isVideo = false)
                }
                delay(_uiState.value.timeLapseIntervalSec * 1000L)
            }
        }
    }

    private fun stopTimeLapse() {
        timeLapseJob?.cancel()
        timeLapseJob = null
        if (_uiState.value.isTimeLapseRunning) {
            _uiState.update { it.copy(isTimeLapseRunning = false, timeLapseFrameCount = 0) }
        }
    }

    fun capturePanoramaFrame() {
        val snap = _uiState.value
        cameraController.takePhoto(
            lensFacing = snap.lensFacing,
            mirrorFrontCamera = snap.mirrorFrontCamera,
            playSound = snap.shutterSoundEnabled,
            location = getLocationIfEnabled(),
            burstSuffix = "_PF${panoramaFrameUris.size + 1}",
            onSaved = { uri ->
                viewModelScope.launch {
                    panoramaFrameUris.add(uri)
                    val thumb = mediaRepository.loadThumbnail(uri)
                    val nextThumbs = if (thumb != null) {
                        (_uiState.value.panoramaThumbnails + thumb).takeLast(6)
                    } else {
                        _uiState.value.panoramaThumbnails
                    }
                    _uiState.update {
                        it.copy(
                            panoramaFrameCount = panoramaFrameUris.size,
                            panoramaThumbnails = nextThumbs
                        )
                    }
                }
            },
            onError = { showStatusMessage(it) }
        )
    }

    fun finishPanoramaStitch() {
        val frames = panoramaFrameUris.toList()
        if (frames.size < 2) {
            showStatusMessage("Capture at least 2 frames to stitch")
            return
        }
        viewModelScope.launch {
            showStatusMessage("Stitching panorama…")
            val stitched = mediaRepository.savePanoramaStrip(frames)
            panoramaFrameUris.clear()
            _uiState.update {
                it.copy(
                    panoramaFrameCount = 0,
                    panoramaThumbnails = emptyList()
                )
            }
            if (stitched != null) {
                val finalUri = finalizeSavedPhoto(stitched, isRaw = false, isDocScan = false)
                onMediaCaptured(finalUri, isVideo = false)
                showStatusMessage("Saved to ${_uiState.value.saveFolderDisplayPath}")
            } else {
                showStatusMessage("Could not stitch panorama")
            }
        }
    }

    private fun clearPanoramaFrames() {
        panoramaFrameUris.clear()
        if (_uiState.value.panoramaFrameCount > 0 || _uiState.value.panoramaThumbnails.isNotEmpty()) {
            _uiState.update { it.copy(panoramaFrameCount = 0, panoramaThumbnails = emptyList()) }
        }
    }

    fun toggleLensFacing() {
        stopBurstShot()
        stopTimeLapse()
        clearPanoramaFrames()
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update { current ->
            val next = if (current.lensFacing == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }
            LensSwitchEvaluator.onLensSwitchRequested(current, next)
        }
    }

    fun onDeviceOrientationChanged(rawDegrees: Int) {
        val current = _uiState.value.deviceOrientationDegrees
        val snapped = OrientationHelper.snapDegrees(rawDegrees, current)
        if (snapped != current) {
            _uiState.update { it.copy(deviceOrientationDegrees = snapped) }
            cameraController.updateDeviceOrientation(snapped)
        }
    }

    fun updateHorizonTilt(degrees: Float) {
        _uiState.update { it.copy(horizonTiltDegrees = degrees) }
    }

    fun selectPhotoResolution(size: SensorSize) {
        _uiState.update { current ->
            LensSwitchEvaluator.onPhotoResolutionSelected(current, size)
        }
    }

    fun selectVideoResolution(size: SensorSize) {
        val profile = _uiState.value.proCapabilities.availableVideoProfiles
            .firstOrNull { it.size == size } ?: return
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update { current ->
            val safeFps = if (profile.supportsFps(current.selectedVideoFps)) {
                current.selectedVideoFps
            } else {
                30
            }
            current.copy(
                selectedVideoResolution = size,
                selectedVideoFps = safeFps
            )
        }
    }

    fun selectVideoPreset(shortEdge: Int) {
        val matching = _uiState.value.proCapabilities.availableVideoProfiles
            .firstOrNull {
                if (shortEdge >= 2160) it.size.shortEdge >= 2160 || it.size.longEdge >= 3840
                else it.size.shortEdge == 1080
            } ?: return
        selectVideoResolution(matching.size)
    }

    fun selectVideoFps(fps: Int) {
        val activeProfile = _uiState.value.activeVideoProfile ?: return
        if (!activeProfile.supportsFps(fps)) return
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update { it.copy(selectedVideoFps = fps) }
    }

    fun selectCaptureFormat(format: CaptureFormat) {
        val state = _uiState.value
        if (format != CaptureFormat.JPEG && !state.isRawToggleAvailable) return
        _uiState.update { it.copy(captureFormat = format) }
    }

    fun selectProTab(tab: ProControlTab) {
        _uiState.update { it.copy(activeProTab = tab) }
    }

    fun toggleFocusPeaking() {
        val next = !_uiState.value.focusPeakingEnabled
        _uiState.update { it.copy(focusPeakingEnabled = next) }
        cameraController.setAnalysisFlags(_uiState.value.histogramEnabled, next)
    }

    fun toggleHistogram() {
        val next = !_uiState.value.histogramEnabled
        _uiState.update { it.copy(histogramEnabled = next) }
        cameraController.setAnalysisFlags(next, _uiState.value.focusPeakingEnabled)
    }

    fun toggleFilterTray() {
        _uiState.update {
            it.copy(
                showFilterTray = !it.showFilterTray,
                showSettingsScreen = false
            )
        }
    }

    fun dismissFilterTray() {
        _uiState.update { it.copy(showFilterTray = false) }
    }

    fun selectFilter(filter: FilmFilter) {
        cameraController.setActiveFilter(filter)
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setSettingsScreenVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showSettingsScreen = visible,
                showFilterTray = if (visible) false else it.showFilterTray
            )
        }
    }

    fun setAboutScreenVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showAboutScreen = visible,
                showSettingsScreen = if (visible) false else it.showSettingsScreen
            )
        }
    }

    fun openMediaViewer() {
        viewModelScope.launch {
            val all = mediaRepository.loadAllRecentMedia(preferences = preferences)
            if (all.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        recentMedia = all,
                        showMediaViewer = true
                    )
                }
            }
        }
    }

    fun closeMediaViewer() {
        _uiState.update { it.copy(showMediaViewer = false) }
        refreshLatestMedia()
    }

    fun deleteMediaItem(item: MediaItem) {
        viewModelScope.launch {
            val deleted = mediaRepository.deleteMedia(item.uri)
            if (deleted) {
                val updatedList = mediaRepository.loadAllRecentMedia(preferences = preferences)
                _uiState.update {
                    it.copy(
                        recentMedia = updatedList,
                        showMediaViewer = updatedList.isNotEmpty()
                    )
                }
                refreshLatestMedia()
            }
        }
    }

    fun toggleMirrorFrontCamera() {
        val next = !_uiState.value.mirrorFrontCamera
        preferences.mirrorFrontCamera = next
        _uiState.update { it.copy(mirrorFrontCamera = next) }
    }

    fun toggleShutterSound() {
        val next = !_uiState.value.shutterSoundEnabled
        preferences.shutterSoundEnabled = next
        _uiState.update { it.copy(shutterSoundEnabled = next) }
    }

    fun toggleVolumeKeyShutter() {
        val next = !_uiState.value.volumeKeyShutterEnabled
        preferences.volumeKeyShutterEnabled = next
        _uiState.update { it.copy(volumeKeyShutterEnabled = next) }
    }

    fun toggleGridRuleOfThirds() {
        val next = !_uiState.value.gridRuleOfThirdsEnabled
        preferences.gridRuleOfThirdsEnabled = next
        _uiState.update { it.copy(gridRuleOfThirdsEnabled = next) }
    }

    fun toggleGridGoldenRatio() {
        val next = !_uiState.value.gridGoldenRatioEnabled
        preferences.gridGoldenRatioEnabled = next
        _uiState.update { it.copy(gridGoldenRatioEnabled = next) }
    }

    fun toggleHorizonLeveler() {
        val next = !_uiState.value.horizonLevelerEnabled
        preferences.horizonLevelerEnabled = next
        _uiState.update { it.copy(horizonLevelerEnabled = next) }
    }

    fun setGpsLocationTagEnabled(enabled: Boolean) {
        preferences.gpsLocationTagEnabled = enabled
        _uiState.update { it.copy(gpsLocationTagEnabled = enabled) }
    }

    fun updateWatermarkSettings(transform: (WatermarkSettings) -> WatermarkSettings) {
        val updated = transform(_uiState.value.watermarkSettings)
        preferences.watermarkSettings = updated
        _uiState.update { it.copy(watermarkSettings = updated) }
    }

    fun updateProSettings(transform: (ProSettings) -> ProSettings) {
        val current = _uiState.value
        val updated = transform(current.proSettings)
        _uiState.update { it.copy(proSettings = updated) }
        cameraController.applyProSettings(updated, current.proCapabilities)
    }

    fun resetProSettings() {
        val caps = _uiState.value.proCapabilities
        val defaults = ProSettings(
            manualExposureEnabled = false,
            aeLocked = false,
            iso = 200.coerceIn(caps.isoMin, caps.isoMax),
            exposureTimeNs = 8_333_333L.coerceIn(caps.exposureTimeMinNs, caps.exposureTimeMaxNs),
            focusDistance = null,
            wbPreset = WhiteBalancePreset.AUTO,
            manualWbKelvinEnabled = false,
            wbKelvin = 5500,
            evIndex = 0,
            edgeMode = null,
            noiseReductionMode = null
        )
        _uiState.update { it.copy(proSettings = defaults) }
        cameraController.applyProSettings(defaults, caps)
    }

    fun onTapToFocus(viewOffset: Offset, surfaceOffset: Offset, request: SurfaceRequest) {
        cameraController.focusAtSurfaceCoordinates(surfaceOffset.x, surfaceOffset.y, request)
        _uiState.update { it.copy(focusPoint = viewOffset) }
        focusClearJob?.cancel()
        focusClearJob = viewModelScope.launch {
            delay(1400L)
            _uiState.update { it.copy(focusPoint = null) }
        }
    }

    fun onPinchZoom(zoomScale: Float) {
        val target = _uiState.value.zoomRatio * zoomScale
        val applied = cameraController.setZoomRatio(target)
        _uiState.update { it.copy(zoomRatio = applied) }
    }

    fun capturePhoto() {
        val state = _uiState.value
        if (state.isCapturing || state.isBursting) return

        when (state.activeExtraMode) {
            ExtraMode.PANORAMA -> {
                capturePanoramaFrame()
                return
            }

            ExtraMode.TIME_LAPSE -> {
                toggleTimeLapse()
                return
            }

            else -> Unit
        }

        _uiState.update { it.copy(isCapturing = true) }
        val isDocScan = state.activeExtraMode == ExtraMode.DOCUMENT_SCANNER
        val isRaw = state.activeMode == CameraMode.PRO && state.captureFormat != CaptureFormat.JPEG

        cameraController.takePhoto(
            lensFacing = state.lensFacing,
            mirrorFrontCamera = state.mirrorFrontCamera,
            playSound = state.shutterSoundEnabled,
            location = getLocationIfEnabled(),
            onSaved = { uri ->
                viewModelScope.launch {
                    val finalUri = finalizeSavedPhoto(uri, isRaw = isRaw, isDocScan = isDocScan)
                    _uiState.update { it.copy(isCapturing = false) }
                    onMediaCaptured(finalUri, isVideo = false)
                    showStatusMessage("Saved to ${_uiState.value.saveFolderDisplayPath}")
                }
            },
            onError = { message ->
                _uiState.update { it.copy(isCapturing = false) }
                showStatusMessage(message)
            }
        )
    }

    private suspend fun finalizeSavedPhoto(
        sourceUri: Uri,
        isRaw: Boolean,
        isDocScan: Boolean
    ): Uri {
        val state = _uiState.value
        if (!isRaw) {
            if (isDocScan) {
                mediaRepository.enhanceDocumentPhoto(sourceUri)
            } else if (state.activeFilter != FilmFilter.ORIGINAL) {
                mediaRepository.applyFilmFilterToJpeg(sourceUri, state.activeFilter)
            }
            if (state.watermarkSettings.enabled) {
                mediaRepository.applyBottomLeftWatermark(sourceUri, state.watermarkSettings)
            }
        }
        return mediaRepository.moveToCustomFolderIfConfigured(
            sourceUri = sourceUri,
            mimeType = if (isRaw) "image/x-adobe-dng" else "image/jpeg",
            extension = if (isRaw) "dng" else "jpg",
            preferences = preferences
        )
    }

    fun startBurstShot() {
        val state = _uiState.value
        if (state.activeMode == CameraMode.VIDEO || state.isBursting || state.activeExtraMode != null) return
        burstJob?.cancel()
        _uiState.update { it.copy(isBursting = true, burstCount = 0) }

        burstJob = viewModelScope.launch {
            var shotIndex = 0
            while (_uiState.value.isBursting && shotIndex < MAX_BURST_SHOTS) {
                shotIndex += 1
                val snap = _uiState.value
                val savedUri = suspendCancellableCoroutine<Uri?> { cont ->
                    cameraController.takePhoto(
                        lensFacing = snap.lensFacing,
                        mirrorFrontCamera = snap.mirrorFrontCamera,
                        playSound = false,
                        location = getLocationIfEnabled(),
                        burstSuffix = "_B${shotIndex.toString().padStart(2, '0')}",
                        onSaved = { uri -> if (cont.isActive) cont.resume(uri) },
                        onError = { if (cont.isActive) cont.resume(null) }
                    )
                }
                if (savedUri != null) {
                    _uiState.update { it.copy(burstCount = shotIndex) }
                    onMediaCaptured(savedUri, isVideo = false)
                } else {
                    break
                }
                delay(65L)
            }
            _uiState.update { it.copy(isBursting = false, burstCount = 0) }
        }
    }

    fun stopBurstShot() {
        burstJob?.cancel()
        burstJob = null
        if (_uiState.value.isBursting) {
            _uiState.update { it.copy(isBursting = false, burstCount = 0) }
        }
    }

    fun startRecording(withAudio: Boolean) {
        val state = _uiState.value
        if (state.recordingPhase != VideoRecordingPhase.IDLE || activeRecording != null) return

        stopGuard.set(false)
        _uiState.update {
            it.copy(recordingPhase = VideoRecordingStateMachine.onStartRequested(it.recordingPhase))
        }

        activeRecording = cameraController.startVideoRecording(
            withAudio = withAudio,
            initialMuted = state.isMicMuted,
            playSound = state.shutterSoundEnabled,
            onStarted = {
                _uiState.update {
                    it.copy(
                        recordingPhase = VideoRecordingStateMachine.onEventStart(),
                        isRecording = true,
                        isRecordingPaused = false,
                        recordingSeconds = 0L
                    )
                }
                startTimer()
            },
            onPaused = {
                _uiState.update {
                    it.copy(
                        recordingPhase = VideoRecordingStateMachine.onEventPause(it.recordingPhase),
                        isRecordingPaused = true
                    )
                }
            },
            onResumed = {
                _uiState.update {
                    it.copy(
                        recordingPhase = VideoRecordingStateMachine.onEventResume(it.recordingPhase),
                        isRecordingPaused = false
                    )
                }
            },
            onFinalized = { uri, error ->
                stopTimer()
                activeRecording = null
                stopGuard.set(false)
                _uiState.update {
                    it.copy(
                        recordingPhase = VideoRecordingStateMachine.onEventFinalize(),
                        isRecording = false,
                        isRecordingPaused = false,
                        recordingSeconds = 0L
                    )
                }
                if (uri != null) {
                    viewModelScope.launch {
                        val finalUri = mediaRepository.moveToCustomFolderIfConfigured(
                            sourceUri = uri,
                            mimeType = "video/mp4",
                            extension = "mp4",
                            preferences = preferences
                        )
                        onMediaCaptured(finalUri, isVideo = true)
                        showStatusMessage("Saved to ${_uiState.value.saveFolderDisplayPath}")
                    }
                } else if (error != null) {
                    showStatusMessage(error)
                }
            }
        )
    }

    fun togglePauseResumeRecording() {
        val state = _uiState.value
        val recording = activeRecording ?: return
        if (state.recordingPhase != VideoRecordingPhase.RECORDING &&
            state.recordingPhase != VideoRecordingPhase.PAUSED
        ) return
        try {
            if (state.isRecordingPaused) recording.resume() else recording.pause()
        } catch (_: Exception) {
        }
    }

    fun toggleMicMute() {
        val next = !_uiState.value.isMicMuted
        _uiState.update { it.copy(isMicMuted = next) }
        try {
            activeRecording?.mute(next)
        } catch (_: Exception) {
        }
    }

    fun stopRecording() {
        val phase = _uiState.value.recordingPhase
        if (phase == VideoRecordingPhase.IDLE || phase == VideoRecordingPhase.STOPPING) return
        if (!stopGuard.compareAndSet(false, true)) return

        _uiState.update {
            it.copy(recordingPhase = VideoRecordingStateMachine.onStopRequested(phase))
        }
        try {
            activeRecording?.stop() ?: cameraController.stopVideoRecording()
        } catch (_: Exception) {
            cameraController.stopVideoRecording()
        }
    }

    fun stopRecordingIfActive() {
        if (activeRecording != null ||
            cameraController.isRecordingActive() ||
            _uiState.value.recordingPhase == VideoRecordingPhase.RECORDING ||
            _uiState.value.recordingPhase == VideoRecordingPhase.PAUSED ||
            _uiState.value.recordingPhase == VideoRecordingPhase.STARTING
        ) {
            stopRecording()
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLocationIfEnabled(): Location? {
        if (!_uiState.value.gpsLocationTagEnabled) return null
        return try {
            val lm = getApplication<Application>().getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            null
        }
    }

    private fun onMediaCaptured(uri: Uri, isVideo: Boolean) {
        viewModelScope.launch {
            val thumbnail = mediaRepository.loadThumbnail(uri)
            _uiState.update {
                it.copy(
                    lastCaptureUri = uri,
                    lastCaptureIsVideo = isVideo,
                    lastCaptureThumbnail = thumbnail
                )
            }
        }
    }

    fun refreshLatestMedia() {
        viewModelScope.launch {
            val latest = mediaRepository.loadLatestMedia(preferences = preferences)
            _uiState.update {
                it.copy(
                    lastCaptureUri = latest?.uri,
                    lastCaptureIsVideo = latest?.isVideo ?: false,
                    lastCaptureThumbnail = latest?.thumbnail
                )
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                if (!_uiState.value.isRecordingPaused) {
                    _uiState.update { it.copy(recordingSeconds = it.recordingSeconds + 1L) }
                }
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
        messageJob?.cancel()
        messageJob = viewModelScope.launch {
            delay(2800L)
            _uiState.update { it.copy(statusMessage = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopBurstShot()
        stopTimeLapse()
        stopTimer()
        cameraController.release()
    }

    private companion object {
        const val MAX_BURST_SHOTS = 30
    }
}
