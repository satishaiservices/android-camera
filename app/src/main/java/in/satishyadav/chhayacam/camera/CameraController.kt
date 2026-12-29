package `in`.satishyadav.chhayacam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.MediaActionSound
import android.net.Uri
import android.provider.MediaStore
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.common.util.concurrent.ListenableFuture
import `in`.satishyadav.chhayacam.data.MediaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class BoundCameraInfo(
    val extensionActiveLabel: String?,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val proCapabilities: ProCapabilities
)

/**
 * Manages CameraX 1.6.2 lifecycle binding, Extensions (Portrait/Night), Video capture,
 * and Camera2 Interop manual controls via Camera2CameraControl.
 */
class CameraController(
    private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var currentTargetRotation: Int = Surface.ROTATION_0

    private val shutterSound: MediaActionSound by lazy {
        MediaActionSound().apply {
            load(MediaActionSound.SHUTTER_CLICK)
            load(MediaActionSound.START_VIDEO_RECORDING)
            load(MediaActionSound.STOP_VIDEO_RECORDING)
        }
    }

    /**
     * Dynamically updates capture output rotation from OrientationEventListener so every
     * portrait and landscape photo/video saves right-side up.
     */
    fun updateDeviceOrientation(snappedDegrees: Int) {
        val rotation = when (((snappedDegrees % 360) + 360) % 360) {
            90 -> Surface.ROTATION_270
            180 -> Surface.ROTATION_180
            270 -> Surface.ROTATION_90
            else -> Surface.ROTATION_0
        }
        currentTargetRotation = rotation
        imageCapture?.targetRotation = rotation
        videoCapture?.targetRotation = rotation
    }

    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        mode: CameraMode,
        lensFacing: Int,
        mirrorFrontCamera: Boolean
    ): BoundCameraInfo {
        val provider = cameraProvider ?: ProcessCameraProvider.getInstance(context)
            .await(mainExecutor)
            .also { cameraProvider = it }

        // Always unbind previous lens/mode use cases before rebinding to prevent stale sessions.
        provider.unbindAll()

        val extManager = extensionsManager ?: try {
            ExtensionsManager.getInstanceAsync(context, provider)
                .await(mainExecutor)
                .also { extensionsManager = it }
        } catch (_: Exception) {
            null
        }

        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        var extensionLabel: String? = null
        val resolvedSelector = when (mode) {
            CameraMode.PORTRAIT -> {
                if (extManager?.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH) == true) {
                    extensionLabel = "Bokeh"
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                } else {
                    baseSelector
                }
            }

            CameraMode.NIGHT -> {
                if (extManager?.isExtensionAvailable(baseSelector, ExtensionMode.NIGHT) == true) {
                    extensionLabel = "Night"
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.NIGHT)
                } else {
                    baseSelector
                }
            }

            else -> baseSelector
        }

        // Activity is portrait-locked, so Preview keeps display rotation (ROTATION_0) while
        // ImageCapture and VideoCapture track physical device rotation dynamically.
        val preview = Preview.Builder()
            .setTargetRotation(Surface.ROTATION_0)
            .build()
            .apply {
                setSurfaceProvider(mainExecutor) { request ->
                    _surfaceRequest.value = request
                }
            }

        val boundCamera: Camera = if (mode == CameraMode.VIDEO) {
            val qualitySelector = QualitySelector.fromOrderedList(
                listOf(Quality.FHD, Quality.HD, Quality.SD),
                FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)
            )
            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            val vc = VideoCapture.withOutput(recorder).apply {
                targetRotation = currentTargetRotation
            }
            imageCapture = null
            videoCapture = vc
            provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, vc)
        } else {
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setTargetRotation(currentTargetRotation)
                .build()
            videoCapture = null
            imageCapture = capture
            provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, capture)
        }

        activeCamera = boundCamera
        val zoomState = boundCamera.cameraInfo.zoomState.value
        val capabilities = readProCapabilities(boundCamera, lensFacing)

        // Ensure front mirror metadata is honored only when taking photos; keep preview natural.
        if (mode != CameraMode.PRO) {
            clearManualControls()
        }

        return BoundCameraInfo(
            extensionActiveLabel = extensionLabel,
            minZoomRatio = zoomState?.minZoomRatio ?: 1f,
            maxZoomRatio = zoomState?.maxZoomRatio ?: 1f,
            proCapabilities = capabilities
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun readProCapabilities(camera: Camera, lensFacing: Int): ProCapabilities {
        val info2 = try {
            Camera2CameraInfo.from(camera.cameraInfo)
        } catch (_: Exception) {
            return ProCapabilities(lensFacing = lensFacing)
        }

        val hwLevel = when (info2.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "STANDARD"
        }

        val capabilities = info2.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        val supportsManual = capabilities?.contains(
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
        ) == true
        val hasRawCapability = capabilities?.contains(
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW
        ) == true

        val streamMap = info2.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSizes = streamMap?.getOutputSizes(ImageFormat.RAW_SENSOR)
            ?.map { SensorSize(it.width, it.height) }
            .orEmpty()
        val rawGate = RawCapabilityGate.evaluate(
            hasRawCapability = hasRawCapability,
            rawOutputSizes = rawSizes
        )

        val maxJpeg = streamMap?.getOutputSizes(ImageFormat.JPEG)
            ?.map { SensorSize(it.width, it.height) }
            ?.maxByOrNull { it.pixelArea }

        val isoRange = info2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = info2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocusDist = info2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

        val exposureState = camera.cameraInfo.exposureState
        val evRange = exposureState.exposureCompensationRange
        val evStep = exposureState.exposureCompensationStep.toFloat().let { if (it > 0f) it else 0.5f }

        return ProCapabilities(
            lensFacing = lensFacing,
            hardwareLevelLabel = hwLevel,
            supportsManualSensor = supportsManual && isoRange != null && expRange != null,
            hasRawCapability = rawGate.hasRawCapability,
            supportsRawAbove720p = rawGate.supportsRawAbove720p,
            maxRawResolution = rawGate.maxRawSize,
            maxJpegResolution = maxJpeg,
            isoMin = isoRange?.lower ?: 100,
            isoMax = isoRange?.upper ?: 1600,
            exposureTimeMinNs = expRange?.lower ?: 1_000_000L,
            exposureTimeMaxNs = (expRange?.upper ?: 100_000_000L).coerceAtMost(500_000_000L),
            minFocusDistance = minFocusDist,
            evMin = evRange.lower,
            evMax = evRange.upper,
            evStep = evStep
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyProSettings(settings: ProSettings, capabilities: ProCapabilities) {
        val camera = activeCamera ?: return
        val camera2Control = try {
            Camera2CameraControl.from(camera.cameraControl)
        } catch (_: Exception) {
            return
        }

        val builder = CaptureRequestOptions.Builder()

        if (settings.manualExposureEnabled && capabilities.supportsManualSensor) {
            val safeIso = settings.iso.coerceIn(capabilities.isoMin, capabilities.isoMax)
            val safeExp = settings.exposureTimeNs.coerceIn(
                capabilities.exposureTimeMinNs,
                capabilities.exposureTimeMaxNs
            )
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CameraMetadata.CONTROL_AE_MODE_OFF
            )
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CameraMetadata.CONTROL_AE_MODE_ON
            )
            if (camera.cameraInfo.exposureState.isExposureCompensationSupported) {
                camera.cameraControl.setExposureCompensationIndex(
                    settings.evIndex.coerceIn(capabilities.evMin, capabilities.evMax)
                )
            }
        }

        val focusDistance = settings.focusDistance
        if (focusDistance != null && capabilities.minFocusDistance > 0f) {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CameraMetadata.CONTROL_AF_MODE_OFF
            )
            builder.setCaptureRequestOption(
                CaptureRequest.LENS_FOCUS_DISTANCE,
                focusDistance.coerceIn(0f, capabilities.minFocusDistance)
            )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        camera2Control.setCaptureRequestOptions(builder.build())
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun clearManualControls() {
        val camera = activeCamera ?: return
        try {
            Camera2CameraControl.from(camera.cameraControl).clearCaptureRequestOptions()
            if (camera.cameraInfo.exposureState.isExposureCompensationSupported) {
                camera.cameraControl.setExposureCompensationIndex(0)
            }
        } catch (_: Exception) {
            // Safe no-op if camera is already unbound.
        }
    }

    fun focusAtSurfaceCoordinates(surfaceX: Float, surfaceY: Float, request: SurfaceRequest) {
        val camera = activeCamera ?: return
        val factory = SurfaceOrientedMeteringPointFactory(
            request.resolution.width.toFloat(),
            request.resolution.height.toFloat()
        )
        val point = factory.createPoint(surfaceX, surfaceY)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    fun setZoomRatio(ratio: Float): Float {
        val camera = activeCamera ?: return 1f
        val state = camera.cameraInfo.zoomState.value ?: return 1f
        val clamped = ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        camera.cameraControl.setZoomRatio(clamped)
        return clamped
    }

    fun takePhoto(
        lensFacing: Int,
        mirrorFrontCamera: Boolean,
        playSound: Boolean,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = imageCapture ?: run {
            onError("Camera not ready")
            return
        }

        val metadata = ImageCapture.Metadata().apply {
            if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                isReversedHorizontal = mirrorFrontCamera
            }
        }

        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            mediaRepository.createPhotoContentValues()
        )
            .setMetadata(metadata)
            .build()

        if (playSound) {
            try {
                shutterSound.play(MediaActionSound.SHUTTER_CLICK)
            } catch (_: Exception) {
                // Ignore audio errors on muted devices.
            }
        }

        capture.takePicture(
            outputOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    val uri = outputFileResults.savedUri
                    if (uri != null) {
                        onSaved(uri)
                    } else {
                        onError("Photo saved without URI")
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception.message ?: "Failed to save photo")
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        withAudio: Boolean,
        playSound: Boolean,
        onStarted: () -> Unit,
        onFinalized: (Uri?, String?) -> Unit
    ) {
        val vc = videoCapture ?: run {
            onFinalized(null, "Video mode not ready")
            return
        }

        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
            .setContentValues(mediaRepository.createVideoContentValues())
            .build()

        if (playSound) {
            try {
                shutterSound.play(MediaActionSound.START_VIDEO_RECORDING)
            } catch (_: Exception) {
            }
        }

        val pending = vc.output
            .prepareRecording(context, outputOptions)
            .apply {
                if (withAudio) withAudioEnabled()
            }

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (playSound) {
                        try {
                            shutterSound.play(MediaActionSound.STOP_VIDEO_RECORDING)
                        } catch (_: Exception) {
                        }
                    }
                    if (!event.hasError()) {
                        onFinalized(event.outputResults.outputUri, null)
                    } else {
                        onFinalized(null, "Recording stopped with error (${event.error})")
                    }
                }
            }
        }
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun release() {
        stopVideoRecording()
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        try {
            shutterSound.release()
        } catch (_: Exception) {
        }
    }

    private suspend fun <T> ListenableFuture<T>.await(executor: Executor): T =
        suspendCancellableCoroutine { cont ->
            addListener(
                {
                    try {
                        cont.resume(get())
                    } catch (e: Exception) {
                        cont.resumeWithException(e.cause ?: e)
                    }
                },
                executor
            )
            cont.invokeOnCancellation { cancel(true) }
        }
}
