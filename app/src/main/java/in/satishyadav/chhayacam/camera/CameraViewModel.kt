package `in`.satishyadav.chhayacam.camera

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.SurfaceRequest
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
import kotlin.coroutines.resume

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = AppPreferences(application)
    private val mediaRepository = MediaRepository(application)
    val cameraController = CameraController(application, mediaRepository)

    val surfaceRequest: StateFlow<SurfaceRequest?> = cameraController.surfaceRequest
    val histogramData: StateFlow<HistogramData?> = cameraController.histogramData
    val focusPeakingBitmap: StateFlow<Bitmap?> = cameraController.focusPeakingBitmap

    private val _uiState = MutableStateFlow(
        CameraUiState(
            mirrorFrontCamera = preferences.mirrorFrontCamera,
            shutterSoundEnabled = preferences.shutterSoundEnabled,
            volumeKeyShutterEnabled = preferences.volumeKeyShutterEnabled
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var messageJob: Job? = null
    private var focusClearJob: Job? = null
    private var burstJob: Job? = null

    init {
        refreshLatestMedia()
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner) {
        val snapshot = _uiState.value
        val analysisNeeded = snapshot.activeMode == CameraMode.PRO &&
            (snapshot.histogramEnabled || snapshot.focusPeakingEnabled)
        cameraController.setAnalysisFlags(snapshot.histogramEnabled, snapshot.focusPeakingEnabled)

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
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update {
            it.copy(
                activeMode = mode,
                extensionFallbackMessage = null,
                showFilterTray = false
            )
        }
    }

    fun toggleLensFacing() {
        stopBurstShot()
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
                showSettingsMenu = false
            )
        }
    }

    fun dismissFilterTray() {
        _uiState.update { it.copy(showFilterTray = false) }
    }

    fun selectFilter(filter: FilmFilter) {
        // Immediate GPU uniform switch when shader effect is already bound.
        cameraController.setActiveFilter(filter)
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setSettingsMenuExpanded(expanded: Boolean) {
        _uiState.update {
            it.copy(
                showSettingsMenu = expanded,
                showFilterTray = if (expanded) false else it.showFilterTray
            )
        }
    }

    fun setAboutDialogVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showAboutDialog = visible,
                showSettingsMenu = false
            )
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
        _uiState.update { it.copy(isCapturing = true) }

        cameraController.takePhoto(
            lensFacing = state.lensFacing,
            mirrorFrontCamera = state.mirrorFrontCamera,
            playSound = state.shutterSoundEnabled,
            onSaved = { uri ->
                _uiState.update { it.copy(isCapturing = false) }
                onMediaCaptured(uri, isVideo = false)
            },
            onError = { message ->
                _uiState.update { it.copy(isCapturing = false) }
                showStatusMessage(message)
            }
        )
    }

    fun startBurstShot() {
        val state = _uiState.value
        if (state.activeMode == CameraMode.VIDEO || state.isBursting) return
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
        if (state.isRecording) return

        cameraController.startVideoRecording(
            withAudio = withAudio,
            initialMuted = state.isMicMuted,
            playSound = state.shutterSoundEnabled,
            onStarted = {
                _uiState.update {
                    it.copy(
                        isRecording = true,
                        isRecordingPaused = false,
                        recordingSeconds = 0L
                    )
                }
                startTimer()
            },
            onPaused = {
                _uiState.update { it.copy(isRecordingPaused = true) }
            },
            onResumed = {
                _uiState.update { it.copy(isRecordingPaused = false) }
            },
            onFinalized = { uri, error ->
                stopTimer()
                _uiState.update {
                    it.copy(
                        isRecording = false,
                        isRecordingPaused = false,
                        recordingSeconds = 0L
                    )
                }
                if (uri != null) {
                    onMediaCaptured(uri, isVideo = true)
                } else if (error != null) {
                    showStatusMessage(error)
                }
            }
        )
    }

    fun togglePauseResumeRecording() {
        val state = _uiState.value
        if (!state.isRecording) return
        if (state.isRecordingPaused) {
            cameraController.resumeVideoRecording()
        } else {
            cameraController.pauseVideoRecording()
        }
    }

    fun toggleMicMute() {
        val next = !_uiState.value.isMicMuted
        _uiState.update { it.copy(isMicMuted = next) }
        if (_uiState.value.isRecording) {
            cameraController.setRecordingMuted(next)
        }
    }

    fun stopRecording() {
        cameraController.stopVideoRecording()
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
            val latest = mediaRepository.loadLatestMedia()
            if (latest != null) {
                _uiState.update {
                    it.copy(
                        lastCaptureUri = latest.uri,
                        lastCaptureIsVideo = latest.isVideo,
                        lastCaptureThumbnail = latest.thumbnail
                    )
                }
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
        stopTimer()
        cameraController.release()
    }

    private companion object {
        const val MAX_BURST_SHOTS = 30
    }
}
