package `in`.satishyadav.chhayacam.camera

import android.app.Application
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

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = AppPreferences(application)
    private val mediaRepository = MediaRepository(application)
    val cameraController = CameraController(application, mediaRepository)

    val surfaceRequest: StateFlow<SurfaceRequest?> = cameraController.surfaceRequest

    private val _uiState = MutableStateFlow(
        CameraUiState(
            mirrorFrontCamera = preferences.mirrorFrontCamera,
            shutterSoundEnabled = preferences.shutterSoundEnabled
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var messageJob: Job? = null
    private var focusClearJob: Job? = null

    init {
        refreshLatestMedia()
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner) {
        val snapshot = _uiState.value
        viewModelScope.launch {
            try {
                val info = cameraController.bind(
                    lifecycleOwner = lifecycleOwner,
                    mode = snapshot.activeMode,
                    lensFacing = snapshot.lensFacing,
                    mirrorFrontCamera = snapshot.mirrorFrontCamera
                )
                val initialPro = snapshot.proSettings.copy(
                    iso = snapshot.proSettings.iso.coerceIn(
                        info.proCapabilities.isoMin,
                        info.proCapabilities.isoMax
                    ),
                    exposureTimeNs = snapshot.proSettings.exposureTimeNs.coerceIn(
                        info.proCapabilities.exposureTimeMinNs,
                        info.proCapabilities.exposureTimeMaxNs
                    ),
                    evIndex = snapshot.proSettings.evIndex.coerceIn(
                        info.proCapabilities.evMin,
                        info.proCapabilities.evMax
                    )
                )
                _uiState.update {
                    it.copy(
                        extensionActiveLabel = info.extensionActiveLabel,
                        minZoomRatio = info.minZoomRatio,
                        maxZoomRatio = info.maxZoomRatio,
                        zoomRatio = 1f.coerceIn(info.minZoomRatio, info.maxZoomRatio),
                        proCapabilities = info.proCapabilities,
                        proSettings = initialPro,
                        cameraError = null
                    )
                }
                if (snapshot.activeMode == CameraMode.PRO) {
                    cameraController.applyProSettings(initialPro, info.proCapabilities)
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

    fun selectMode(mode: CameraMode) {
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update {
            it.copy(
                activeMode = mode,
                showFilterTray = false
            )
        }
    }

    fun toggleLensFacing() {
        if (_uiState.value.isRecording) {
            stopRecording()
        }
        _uiState.update {
            val next = if (it.lensFacing == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }
            it.copy(lensFacing = next)
        }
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

    fun selectPreset(preset: ColorPreset) {
        _uiState.update { it.copy(activePreset = preset) }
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
            iso = 200.coerceIn(caps.isoMin, caps.isoMax),
            exposureTimeNs = 8_333_333L.coerceIn(caps.exposureTimeMinNs, caps.exposureTimeMaxNs),
            focusDistance = null,
            evIndex = 0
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
        if (state.isCapturing) return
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

    fun startRecording(withAudio: Boolean) {
        val state = _uiState.value
        if (state.isRecording) return

        cameraController.startVideoRecording(
            withAudio = withAudio,
            playSound = state.shutterSoundEnabled,
            onStarted = {
                _uiState.update { it.copy(isRecording = true, recordingSeconds = 0L) }
                startTimer()
            },
            onFinalized = { uri, error ->
                stopTimer()
                _uiState.update { it.copy(isRecording = false, recordingSeconds = 0L) }
                if (uri != null) {
                    onMediaCaptured(uri, isVideo = true)
                } else if (error != null) {
                    showStatusMessage(error)
                }
            }
        )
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
                _uiState.update { it.copy(recordingSeconds = it.recordingSeconds + 1L) }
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
        stopTimer()
        cameraController.release()
    }
}
