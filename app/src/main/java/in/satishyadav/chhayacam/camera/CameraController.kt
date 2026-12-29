package `in`.satishyadav.chhayacam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.RggbChannelVector
import android.media.MediaActionSound
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class BoundCameraInfo(
    val extensionActiveLabel: String?,
    val extensionFallbackMessage: String?,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val proCapabilities: ProCapabilities
)

/**
 * Core CameraX 1.6.2 + Camera2 Interop engine.
 * Engineered for maximum optical fidelity on older flagship lenses (Android 10+ Zeiss/Sony)
 * while gracefully gating unsupported controls so older HALs never crash.
 */
class CameraController(
    private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val _histogramData = MutableStateFlow<HistogramData?>(null)
    val histogramData: StateFlow<HistogramData?> = _histogramData.asStateFlow()

    private val _focusPeakingBitmap = MutableStateFlow<Bitmap?>(null)
    val focusPeakingBitmap: StateFlow<Bitmap?> = _focusPeakingBitmap.asStateFlow()

    @Volatile
    private var histogramEnabledFlag = false

    @Volatile
    private var focusPeakingEnabledFlag = false

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var activeRecording: Recording? = null
    private var activeOutputFormat: Int = ImageCapture.OUTPUT_FORMAT_JPEG
    private var currentTargetRotation: Int = Surface.ROTATION_0

    private val shutterSound: MediaActionSound by lazy {
        MediaActionSound().apply {
            load(MediaActionSound.SHUTTER_CLICK)
            load(MediaActionSound.START_VIDEO_RECORDING)
            load(MediaActionSound.STOP_VIDEO_RECORDING)
        }
    }

    fun setAnalysisFlags(histogramEnabled: Boolean, focusPeakingEnabled: Boolean) {
        histogramEnabledFlag = histogramEnabled
        focusPeakingEnabledFlag = focusPeakingEnabled
        if (!histogramEnabled) _histogramData.value = null
        if (!focusPeakingEnabled) _focusPeakingBitmap.value = null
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
        requestedFormat: CaptureFormat,
        selectedResolution: SensorSize?,
        flashSetting: FlashSetting,
        enableAnalysis: Boolean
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
        var extensionFallback: String? = null
        val resolvedSelector = when (mode) {
            CameraMode.PORTRAIT -> {
                if (extManager?.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH) == true) {
                    extensionLabel = "Bokeh"
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                } else {
                    extensionFallback = "Portrait bokeh unavailable on this lens — using standard photo"
                    baseSelector
                }
            }

            CameraMode.NIGHT -> {
                if (extManager?.isExtensionAvailable(baseSelector, ExtensionMode.NIGHT) == true) {
                    extensionLabel = "Night"
                    extManager.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.NIGHT)
                } else {
                    extensionFallback = "Night extension unavailable on this lens — using standard photo"
                    baseSelector
                }
            }

            else -> baseSelector
        }

        // Probe base Camera2 output formats safely before building ImageCapture.
        val probeCameraInfo = try {
            provider.getCameraInfo(resolvedSelector)
        } catch (_: Exception) {
            provider.getCameraInfo(baseSelector)
        }
        val imageCaptureCaps = try {
            ImageCapture.getImageCaptureCapabilities(probeCameraInfo).supportedOutputFormats
        } catch (_: Exception) {
            setOf(ImageCapture.OUTPUT_FORMAT_JPEG)
        }

        val desiredOutputFormat = if (mode == CameraMode.PRO) {
            when (requestedFormat) {
                CaptureFormat.RAW -> if (imageCaptureCaps.contains(ImageCapture.OUTPUT_FORMAT_RAW)) {
                    ImageCapture.OUTPUT_FORMAT_RAW
                } else {
                    ImageCapture.OUTPUT_FORMAT_JPEG
                }

                CaptureFormat.RAW_JPEG -> when {
                    imageCaptureCaps.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG) ->
                        ImageCapture.OUTPUT_FORMAT_RAW_JPEG
                    imageCaptureCaps.contains(ImageCapture.OUTPUT_FORMAT_RAW) ->
                        ImageCapture.OUTPUT_FORMAT_RAW
                    else -> ImageCapture.OUTPUT_FORMAT_JPEG
                }

                CaptureFormat.JPEG -> ImageCapture.OUTPUT_FORMAT_JPEG
            }
        } else {
            ImageCapture.OUTPUT_FORMAT_JPEG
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
            imageAnalysis = null
            videoCapture = vc
            activeOutputFormat = ImageCapture.OUTPUT_FORMAT_JPEG
            provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, vc)
        } else {
            val capture = buildImageCapture(
                outputFormat = desiredOutputFormat,
                selectedResolution = selectedResolution,
                flashSetting = flashSetting
            )
            videoCapture = null
            imageCapture = capture
            activeOutputFormat = desiredOutputFormat

            val shouldBindAnalysis = enableAnalysis && mode == CameraMode.PRO
            if (shouldBindAnalysis) {
                val analysis = buildImageAnalysis()
                imageAnalysis = analysis
                try {
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, capture, analysis)
                } catch (_: Exception) {
                    // Older Android 10 LEGACY/LIMITED devices may reject 3 concurrent streams.
                    imageAnalysis = null
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, capture)
                }
            } else {
                imageAnalysis = null
                try {
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, capture)
                } catch (_: Exception) {
                    // Fallback cleanly to 100% JPEG if vendor rejected RAW combination.
                    val fallbackCapture = buildImageCapture(
                        outputFormat = ImageCapture.OUTPUT_FORMAT_JPEG,
                        selectedResolution = selectedResolution,
                        flashSetting = flashSetting
                    )
                    imageCapture = fallbackCapture
                    activeOutputFormat = ImageCapture.OUTPUT_FORMAT_JPEG
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, fallbackCapture)
                }
            }
        }

        activeCamera = boundCamera
        val zoomState = boundCamera.cameraInfo.zoomState.value
        val capabilities = readProCapabilities(boundCamera, lensFacing, imageCaptureCaps)

        applyFlashSetting(flashSetting)

        if (mode != CameraMode.PRO) {
            clearManualControls()
        }

        return BoundCameraInfo(
            extensionActiveLabel = extensionLabel,
            extensionFallbackMessage = extensionFallback,
            minZoomRatio = zoomState?.minZoomRatio ?: 1f,
            maxZoomRatio = zoomState?.maxZoomRatio ?: 1f,
            proCapabilities = capabilities
        )
    }

    private fun buildImageCapture(
        outputFormat: Int,
        selectedResolution: SensorSize?,
        flashSetting: FlashSetting
    ): ImageCapture {
        val builder = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setOutputFormat(outputFormat)
            .setTargetRotation(currentTargetRotation)
            .setFlashMode(
                when (flashSetting) {
                    FlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    FlashSetting.ON -> ImageCapture.FLASH_MODE_ON
                    FlashSetting.OFF, FlashSetting.TORCH -> ImageCapture.FLASH_MODE_OFF
                }
            )

        if (outputFormat != ImageCapture.OUTPUT_FORMAT_RAW) {
            builder.setJpegQuality(100)
        }

        if (selectedResolution != null && outputFormat == ImageCapture.OUTPUT_FORMAT_JPEG) {
            val selector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(selectedResolution.width, selectedResolution.height),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()
            builder.setResolutionSelector(selector)
        }

        return builder.build()
    }

    private fun buildImageAnalysis(): ImageAnalysis {
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                )
            )
            .build()

        return ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .apply {
                setAnalyzer(
                    analysisExecutor,
                    FrameAnalyzer(
                        isHistogramEnabled = { histogramEnabledFlag },
                        isFocusPeakingEnabled = { focusPeakingEnabledFlag },
                        onHistogram = { data -> _histogramData.value = data },
                        onFocusPeaking = { bmp -> _focusPeakingBitmap.value = bmp }
                    )
                )
            }
    }

    fun applyFlashSetting(setting: FlashSetting) {
        val camera = activeCamera ?: return
        val hasFlash = camera.cameraInfo.hasFlashUnit()
        if (!hasFlash) {
            imageCapture?.flashMode = ImageCapture.FLASH_MODE_OFF
            return
        }
        when (setting) {
            FlashSetting.AUTO -> {
                camera.cameraControl.enableTorch(false)
                imageCapture?.flashMode = ImageCapture.FLASH_MODE_AUTO
            }

            FlashSetting.ON -> {
                camera.cameraControl.enableTorch(false)
                imageCapture?.flashMode = ImageCapture.FLASH_MODE_ON
            }

            FlashSetting.OFF -> {
                camera.cameraControl.enableTorch(false)
                imageCapture?.flashMode = ImageCapture.FLASH_MODE_OFF
            }

            FlashSetting.TORCH -> {
                imageCapture?.flashMode = ImageCapture.FLASH_MODE_OFF
                camera.cameraControl.enableTorch(true)
            }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun readProCapabilities(
        camera: Camera,
        lensFacing: Int,
        supportedOutputFormats: Set<Int>
    ): ProCapabilities {
        val info2 = try {
            Camera2CameraInfo.from(camera.cameraInfo)
        } catch (_: Exception) {
            return ProCapabilities(
                lensFacing = lensFacing,
                hasFlashUnit = camera.cameraInfo.hasFlashUnit()
            )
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
        val supportsManualSensor = capabilities?.contains(
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
        ) == true
        val supportsManualPostProc = capabilities?.contains(
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING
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

        val jpegSizes = streamMap?.getOutputSizes(ImageFormat.JPEG)
            ?.map { SensorSize(it.width, it.height) }
            ?.filter { it.shortEdge >= 480 }
            ?.distinctBy { "${it.longEdge}x${it.shortEdge}" }
            ?.sortedByDescending { it.pixelArea }
            .orEmpty()
        val maxJpeg = jpegSizes.firstOrNull()

        val awbModes = info2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)
            ?.toSet()
            .orEmpty()
        val wbPresets = buildList {
            add(WhiteBalancePreset.AUTO)
            if (awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT)) add(WhiteBalancePreset.DAYLIGHT)
            if (awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT)) add(WhiteBalancePreset.CLOUDY)
            if (awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT)) add(WhiteBalancePreset.TUNGSTEN)
            if (awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT)) add(WhiteBalancePreset.FLUORESCENT)
            if (awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_SHADE)) add(WhiteBalancePreset.SHADE)
        }
        val supportsManualAwbKelvin = supportsManualPostProc &&
            awbModes.contains(CameraMetadata.CONTROL_AWB_MODE_OFF)

        val edgeModesRaw = info2.getCameraCharacteristic(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
        val availableEdgeModes = EdgeModeOption.entries.filter {
            edgeModesRaw?.contains(it.camera2Value) == true
        }

        val nrModesRaw = info2.getCameraCharacteristic(
            CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES
        )
        val availableNrModes = NoiseReductionOption.entries.filter {
            nrModesRaw?.contains(it.camera2Value) == true
        }

        val aeLockAvailable = info2.getCameraCharacteristic(
            CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE
        ) == true

        val isoRange = info2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expRange = info2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val minFocusDist = info2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

        val exposureState = camera.cameraInfo.exposureState
        val evRange = exposureState.exposureCompensationRange
        val evStep = exposureState.exposureCompensationStep.toFloat().let { if (it > 0f) it else 0.5f }

        return ProCapabilities(
            lensFacing = lensFacing,
            hardwareLevelLabel = hwLevel,
            hasFlashUnit = camera.cameraInfo.hasFlashUnit(),
            supportsManualSensor = supportsManualSensor && isoRange != null && expRange != null,
            supportsAeLock = aeLockAvailable,
            supportsManualAwbKelvin = supportsManualAwbKelvin,
            availableWbPresets = wbPresets,
            availableEdgeModes = availableEdgeModes,
            availableNoiseReductionModes = availableNrModes,
            hasRawCapability = rawGate.hasRawCapability,
            supportsRawAbove720p = rawGate.supportsRawAbove720p,
            supportsRawOutputFormat = supportedOutputFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW),
            supportsRawJpegOutputFormat = supportedOutputFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG),
            maxRawResolution = rawGate.maxRawSize,
            maxJpegResolution = maxJpeg,
            availablePhotoResolutions = jpegSizes.take(6),
            isoMin = isoRange?.lower ?: 100,
            isoMax = isoRange?.upper ?: 1600,
            exposureTimeMinNs = expRange?.lower ?: 1_000_000L,
            exposureTimeMaxNs = (expRange?.upper ?: 1_000_000_000L).coerceAtMost(4_000_000_000L),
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

        // 1) ISO & Shutter Speed / AE compensation + AE Lock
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
            if (capabilities.supportsAeLock) {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, settings.aeLocked)
            }
            if (camera.cameraInfo.exposureState.isExposureCompensationSupported) {
                camera.cameraControl.setExposureCompensationIndex(
                    settings.evIndex.coerceIn(capabilities.evMin, capabilities.evMax)
                )
            }
        }

        // 2) Manual Focus Distance (macro to infinity)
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

        // 3) White Balance (Kelvin RGGB gains when supported, else hardware AWB preset)
        if (settings.manualWbKelvinEnabled && capabilities.supportsManualAwbKelvin) {
            val g = KelvinToRggb.calculate(settings.wbKelvin)
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CameraMetadata.CONTROL_AWB_MODE_OFF
            )
            builder.setCaptureRequestOption(
                CaptureRequest.COLOR_CORRECTION_MODE,
                CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
            )
            builder.setCaptureRequestOption(
                CaptureRequest.COLOR_CORRECTION_GAINS,
                RggbChannelVector(g.red, g.greenEven, g.greenOdd, g.blue)
            )
        } else {
            val awbMode = when (settings.wbPreset) {
                WhiteBalancePreset.AUTO -> CameraMetadata.CONTROL_AWB_MODE_AUTO
                WhiteBalancePreset.DAYLIGHT -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
                WhiteBalancePreset.CLOUDY -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                WhiteBalancePreset.TUNGSTEN -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
                WhiteBalancePreset.FLUORESCENT -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
                WhiteBalancePreset.SHADE -> CameraMetadata.CONTROL_AWB_MODE_SHADE
            }
            if (settings.wbPreset in capabilities.availableWbPresets) {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awbMode)
            }
        }

        // 4) Edge Sharpening Mode (OFF preserves organic Zeiss/Sony optical micro-contrast)
        settings.edgeMode?.takeIf { it in capabilities.availableEdgeModes }?.let { edge ->
            builder.setCaptureRequestOption(CaptureRequest.EDGE_MODE, edge.camera2Value)
        }

        // 5) Noise Reduction Mode (OFF/MINIMAL preserves natural sensor texture)
        settings.noiseReductionMode
            ?.takeIf { it in capabilities.availableNoiseReductionModes }
            ?.let { nr ->
                builder.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nr.camera2Value)
            }

        try {
            camera2Control.setCaptureRequestOptions(builder.build())
        } catch (_: Exception) {
            // Never crash on partial vendor HAL implementations.
        }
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
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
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
        burstSuffix: String = "",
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

        if (playSound) {
            try {
                shutterSound.play(MediaActionSound.SHUTTER_CLICK)
            } catch (_: Exception) {
            }
        }

        val callback = object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val uri = outputFileResults.savedUri
                if (uri != null) {
                    onSaved(uri)
                } else {
                    onError("Photo saved")
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onError(exception.message ?: "Failed to save photo")
            }
        }

        when (activeOutputFormat) {
            ImageCapture.OUTPUT_FORMAT_RAW -> {
                val rawOptions = ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    mediaRepository.createRawContentValues(burstSuffix)
                )
                    .setMetadata(metadata)
                    .build()
                capture.takePicture(rawOptions, mainExecutor, callback)
            }

            ImageCapture.OUTPUT_FORMAT_RAW_JPEG -> {
                val rawOptions = ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    mediaRepository.createRawContentValues(burstSuffix)
                )
                    .setMetadata(metadata)
                    .build()
                val jpegOptions = ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    mediaRepository.createPhotoContentValues(burstSuffix)
                )
                    .setMetadata(metadata)
                    .build()
                capture.takePicture(rawOptions, jpegOptions, mainExecutor, callback)
            }

            else -> {
                val jpegOptions = ImageCapture.OutputFileOptions.Builder(
                    context.contentResolver,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    mediaRepository.createPhotoContentValues(burstSuffix)
                )
                    .setMetadata(metadata)
                    .build()
                capture.takePicture(jpegOptions, mainExecutor, callback)
            }
        }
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
            analysisExecutor.shutdownNow()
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
