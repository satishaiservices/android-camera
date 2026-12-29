package `in`.satishyadav.chhayacam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.RggbChannelVector
import android.location.Location
import android.media.MediaActionSound
import android.media.MediaRecorder
import android.net.Uri
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCaseGroup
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
 * Core CameraX 1.6.2 + Camera2 Interop + real-time GPU ColorGradingCameraEffect engine.
 */
class CameraController(
    private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val colorProcessor = ColorGradingSurfaceProcessor()

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val _histogramData = MutableStateFlow<HistogramData?>(null)
    val histogramData: StateFlow<HistogramData?> = _histogramData.asStateFlow()

    private val _focusPeakingBitmap = MutableStateFlow<Bitmap?>(null)
    val focusPeakingBitmap: StateFlow<Bitmap?> = _focusPeakingBitmap.asStateFlow()

    private val _qrCodeResult = MutableStateFlow<String?>(null)
    val qrCodeResult: StateFlow<String?> = _qrCodeResult.asStateFlow()

    @Volatile
    private var histogramEnabledFlag = false

    @Volatile
    private var focusPeakingEnabledFlag = false

    @Volatile
    private var qrScanEnabledFlag = false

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

    fun setActiveFilter(filter: FilmFilter) {
        colorProcessor.activeFilterIndex = filter.shaderIndex
    }

    fun setAnalysisFlags(histogramEnabled: Boolean, focusPeakingEnabled: Boolean) {
        histogramEnabledFlag = histogramEnabled
        focusPeakingEnabledFlag = focusPeakingEnabled
        if (!histogramEnabled) _histogramData.value = null
        if (!focusPeakingEnabled) _focusPeakingBitmap.value = null
    }

    fun setQrScanEnabled(enabled: Boolean) {
        qrScanEnabledFlag = enabled
        if (!enabled) _qrCodeResult.value = null
    }

    fun clearQrCodeResult() {
        _qrCodeResult.value = null
    }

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

    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        mode: CameraMode,
        lensFacing: Int,
        requestedFormat: CaptureFormat,
        selectedResolution: SensorSize?,
        selectedVideoResolution: SensorSize?,
        selectedVideoFps: Int,
        flashSetting: FlashSetting,
        videoTorchEnabled: Boolean,
        activeFilter: FilmFilter,
        activeExtraMode: ExtraMode? = null,
        enableAnalysis: Boolean
    ): BoundCameraInfo {
        colorProcessor.activeFilterIndex = activeFilter.shaderIndex
        qrScanEnabledFlag = activeExtraMode == ExtraMode.QR_SCANNER

        val provider = cameraProvider ?: ProcessCameraProvider.getInstance(context)
            .await(mainExecutor)
            .also { cameraProvider = it }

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
        val requestedExtMode = when (mode) {
            CameraMode.PORTRAIT -> ExtensionMode.BOKEH
            CameraMode.NIGHT -> ExtensionMode.NIGHT
            else -> null
        }

        val resolvedSelector = if (requestedExtMode != null && extManager != null) {
            selectBestExtensionLens(
                extManager = extManager,
                baseSelector = baseSelector,
                lensFacing = lensFacing,
                extensionMode = requestedExtMode
            ) { label -> extensionLabel = label }
        } else {
            baseSelector
        }
        // Never display intrusive "extension unavailable" warning banners on single-lens/non-OEM devices.
        val extensionFallback: String? = null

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

        // Activity is portrait-locked; Preview stays ROTATION_0 while captures follow OrientationEventListener.
        val previewBuilder = Preview.Builder()
            .setTargetRotation(Surface.ROTATION_0)

        if (mode == CameraMode.VIDEO) {
            val extender = Camera2Interop.Extender(previewBuilder)
            extender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
            if (selectedVideoFps == 30 || selectedVideoFps == 60) {
                extender.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    Range(selectedVideoFps, selectedVideoFps)
                )
            }
        }

        val preview = previewBuilder.build().apply {
            setSurfaceProvider(mainExecutor) { request ->
                _surfaceRequest.value = request
            }
        }

        // Always attach the lightweight single-pass shader (uFilterMode == 0 is instant pass-through)
        // so switching between ANY of the 15 filters takes <1ms with ZERO unbindAll()/rebind lag.
        val isRawOutput = desiredOutputFormat == ImageCapture.OUTPUT_FORMAT_RAW ||
            desiredOutputFormat == ImageCapture.OUTPUT_FORMAT_RAW_JPEG
        val effectTargets = CameraEffectTargetPolicy.resolveTargets(
            isVideoMode = mode == CameraMode.VIDEO,
            shouldApplyFilter = true,
            isRawCapture = isRawOutput
        )

        val boundCamera: Camera = if (mode == CameraMode.VIDEO) {
            val preferredQuality = mapSizeToQuality(selectedVideoResolution)
            val orderedQualities = listOf(
                preferredQuality,
                Quality.UHD,
                Quality.FHD,
                Quality.HD,
                Quality.SD
            ).distinct()
            val qualitySelector = QualitySelector.fromOrderedList(
                orderedQualities,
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

            val groupWithEffect = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(vc)
                .apply {
                    if (effectTargets != CameraEffectTargetPolicy.TARGET_NONE) {
                        addEffect(
                            ColorGradingCameraEffect(
                                targets = effectTargets,
                                processor = colorProcessor,
                                onError = {}
                            )
                        )
                    }
                }
                .build()

            try {
                provider.bindToLifecycle(lifecycleOwner, resolvedSelector, groupWithEffect)
            } catch (_: Exception) {
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, vc)
            }
        } else {
            val capture = buildImageCapture(
                outputFormat = desiredOutputFormat,
                selectedResolution = selectedResolution,
                flashSetting = flashSetting
            )
            videoCapture = null
            imageCapture = capture
            activeOutputFormat = desiredOutputFormat

            val shouldBindAnalysis = (enableAnalysis && mode == CameraMode.PRO) ||
                activeExtraMode == ExtraMode.QR_SCANNER
            val analysis = when {
                activeExtraMode == ExtraMode.QR_SCANNER -> buildQrAnalysis()
                shouldBindAnalysis -> buildImageAnalysis()
                else -> null
            }
            imageAnalysis = analysis

            val group = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(capture)
                .apply {
                    if (analysis != null) addUseCase(analysis)
                    if (effectTargets != 0) {
                        addEffect(
                            ColorGradingCameraEffect(
                                targets = effectTargets,
                                processor = colorProcessor,
                                onError = {}
                            )
                        )
                    }
                }
                .build()

            try {
                provider.bindToLifecycle(lifecycleOwner, resolvedSelector, group)
            } catch (_: Exception) {
                // Safe fallback 1: drop ImageAnalysis if older Android 10 HAL rejects 3 streams
                imageAnalysis = null
                provider.unbindAll()
                val fallbackGroup = UseCaseGroup.Builder()
                    .addUseCase(preview)
                    .addUseCase(capture)
                    .apply {
                        if (effectTargets != 0) {
                            addEffect(
                                ColorGradingCameraEffect(
                                    targets = effectTargets,
                                    processor = colorProcessor,
                                    onError = {}
                                )
                            )
                        }
                    }
                    .build()
                try {
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, fallbackGroup)
                } catch (_: Exception) {
                    // Safe fallback 2: standard JPEG without CameraEffect
                    val safeCapture = buildImageCapture(
                        outputFormat = ImageCapture.OUTPUT_FORMAT_JPEG,
                        selectedResolution = selectedResolution,
                        flashSetting = flashSetting
                    )
                    imageCapture = safeCapture
                    activeOutputFormat = ImageCapture.OUTPUT_FORMAT_JPEG
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, resolvedSelector, preview, safeCapture)
                }
            }
        }

        activeCamera = boundCamera
        val zoomState = boundCamera.cameraInfo.zoomState.value
        val capabilities = readProCapabilities(boundCamera, lensFacing, imageCaptureCaps)

        if (mode == CameraMode.VIDEO) {
            setVideoTorch(videoTorchEnabled)
        } else {
            applyFlashSetting(flashSetting)
        }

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

    /**
     * Multi-lens OEM extension selector: iterates CameraManager.cameraIdList across all
     * physical & logical lenses matching lensFacing and picks whichever supports BOKEH or NIGHT.
     * Silently falls back to standard baseSelector if none support the extension.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun selectBestExtensionLens(
        extManager: ExtensionsManager,
        baseSelector: CameraSelector,
        lensFacing: Int,
        extensionMode: Int,
        onExtensionLabel: (String) -> Unit
    ): CameraSelector {
        val label = if (extensionMode == ExtensionMode.BOKEH) "Bokeh" else "Night"
        // Fast path: default selector for this facing direction
        try {
            if (extManager.isExtensionAvailable(baseSelector, extensionMode)) {
                onExtensionLabel(label)
                return extManager.getExtensionEnabledCameraSelector(baseSelector, extensionMode)
            }
        } catch (_: Exception) {
        }

        // Probe every physical/logical camera ID matching this lensFacing
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return baseSelector
        val targetFacingChar = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        val candidates = mutableListOf<CameraLensCandidate>()
        val selectorById = mutableMapOf<String, CameraSelector>()

        try {
            for (cameraId in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(cameraId)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                if (facing != targetFacingChar) continue

                val candidateSelector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .addCameraFilter { cameraInfos ->
                        cameraInfos.filter { info ->
                            try {
                                Camera2CameraInfo.from(info).cameraId == cameraId
                            } catch (_: Exception) {
                                false
                            }
                        }
                    }
                    .build()

                val supported = try {
                    extManager.isExtensionAvailable(candidateSelector, extensionMode)
                } catch (_: Exception) {
                    false
                }

                candidates.add(
                    CameraLensCandidate(
                        cameraId = cameraId,
                        lensFacing = lensFacing,
                        supportsExtension = supported
                    )
                )
                selectorById[cameraId] = candidateSelector
            }
        } catch (_: Exception) {
            return baseSelector
        }

        val chosen = ExtensionLensSelector.selectBestLens(candidates, lensFacing)
        val chosenSelector = chosen.selectedCameraId?.let { selectorById[it] }
        return if (chosen.extensionEnabled && chosenSelector != null) {
            try {
                onExtensionLabel(label)
                extManager.getExtensionEnabledCameraSelector(chosenSelector, extensionMode)
            } catch (_: Exception) {
                baseSelector
            }
        } else {
            baseSelector
        }
    }

    private fun mapSizeToQuality(size: SensorSize?): Quality {
        if (size == null) return Quality.FHD
        return when {
            size.shortEdge >= 2160 || size.longEdge >= 3840 -> Quality.UHD
            size.shortEdge >= 1080 || size.longEdge >= 1920 -> Quality.FHD
            size.shortEdge >= 720 || size.longEdge >= 1280 -> Quality.HD
            else -> Quality.SD
        }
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

    private fun buildQrAnalysis(): ImageAnalysis {
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(1280, 720),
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
                    QrCodeAnalyzer(
                        isEnabled = { qrScanEnabledFlag },
                        onDecoded = { text -> _qrCodeResult.value = text }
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

    fun setVideoTorch(enabled: Boolean) {
        val camera = activeCamera ?: return
        if (!camera.cameraInfo.hasFlashUnit()) return
        camera.cameraControl.enableTorch(enabled)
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

        // FULL Photo Resolution list sorted SMALLEST -> HIGHEST
        val jpegSizes = streamMap?.getOutputSizes(ImageFormat.JPEG)
            ?.map { SensorSize(it.width, it.height) }
            ?.distinctBy { "${it.longEdge}x${it.shortEdge}" }
            ?.sortedBy { it.pixelArea }
            .orEmpty()
        val maxJpeg = jpegSizes.lastOrNull()

        // FULL Video Resolution list sorted SMALLEST -> HIGHEST with dynamic per-size 30/60fps probing
        val fpsRanges = info2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.map { it.lower to it.upper }
            .orEmpty()

        val videoCapQualities = try {
            Recorder.getVideoCapabilities(camera.cameraInfo)
                .getSupportedQualities(DynamicRange.SDR)
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }

        val recorderSizes = streamMap?.getOutputSizes(MediaRecorder::class.java)
            ?.distinctBy { "${maxOf(it.width, it.height)}x${minOf(it.width, it.height)}" }
            ?.sortedBy { it.width.toLong() * it.height.toLong() }
            .orEmpty()

        val videoProfiles = if (recorderSizes.isNotEmpty()) {
            recorderSizes.map { rawSize ->
                val minDuration = try {
                    streamMap?.getOutputMinFrameDuration(MediaRecorder::class.java, rawSize) ?: 0L
                } catch (_: Exception) {
                    0L
                }
                val (fps30, fps60) = VideoProfileHelper.buildSupportedFps(fpsRanges, minDuration)
                VideoProfileOption(
                    size = SensorSize(rawSize.width, rawSize.height),
                    supports30Fps = fps30,
                    supports60Fps = fps60
                )
            }
        } else {
            buildList {
                val (fps30, fps60) = VideoProfileHelper.buildSupportedFps(fpsRanges, 0L)
                if (Quality.SD in videoCapQualities) add(VideoProfileOption(SensorSize(720, 480), fps30, false))
                if (Quality.HD in videoCapQualities) add(VideoProfileOption(SensorSize(1280, 720), fps30, fps60))
                if (Quality.FHD in videoCapQualities) add(VideoProfileOption(SensorSize(1920, 1080), fps30, fps60))
                if (Quality.UHD in videoCapQualities) add(VideoProfileOption(SensorSize(3840, 2160), fps30, fps60))
            }
        }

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

        // Probe high-speed video support for Slow Motion mode (>= 120fps)
        val highSpeedMaxFps = try {
            streamMap?.highSpeedVideoFpsRanges
                ?.maxOfOrNull { it.upper }
                ?: 0
        } catch (_: Exception) {
            0
        }
        val extraModes = buildSet {
            add(ExtraMode.QR_SCANNER)
            add(ExtraMode.DOCUMENT_SCANNER)
            add(ExtraMode.PANORAMA)
            add(ExtraMode.TIME_LAPSE)
            if (highSpeedMaxFps >= 120) {
                add(ExtraMode.SLOW_MOTION)
            }
        }
        val slowMoLabel = if (highSpeedMaxFps >= 120) "${highSpeedMaxFps}fps" else null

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
            availablePhotoResolutions = jpegSizes,
            availableVideoProfiles = videoProfiles,
            availableExtraModes = extraModes,
            slowMotionFpsLabel = slowMoLabel,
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

        settings.edgeMode?.takeIf { it in capabilities.availableEdgeModes }?.let { edge ->
            builder.setCaptureRequestOption(CaptureRequest.EDGE_MODE, edge.camera2Value)
        }

        settings.noiseReductionMode
            ?.takeIf { it in capabilities.availableNoiseReductionModes }
            ?.let { nr ->
                builder.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nr.camera2Value)
            }

        try {
            camera2Control.setCaptureRequestOptions(builder.build())
        } catch (_: Exception) {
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
        location: Location? = null,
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
            if (location != null) {
                this.location = location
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
        initialMuted: Boolean,
        playSound: Boolean,
        onStarted: () -> Unit,
        onPaused: () -> Unit,
        onResumed: () -> Unit,
        onFinalized: (Uri?, String?) -> Unit
    ): Recording? {
        val vc = videoCapture ?: run {
            onFinalized(null, "Video mode not ready")
            return null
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
                if (withAudio) withAudioEnabled(initialMuted)
            }

        val recording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Pause -> onPaused()
                is VideoRecordEvent.Resume -> onResumed()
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
        activeRecording = recording
        return recording
    }

    fun pauseVideoRecording() {
        try {
            activeRecording?.pause()
        } catch (_: Exception) {
        }
    }

    fun resumeVideoRecording() {
        try {
            activeRecording?.resume()
        } catch (_: Exception) {
        }
    }

    fun setRecordingMuted(muted: Boolean) {
        try {
            activeRecording?.mute(muted)
        } catch (_: Exception) {
        }
    }

    fun isRecordingActive(): Boolean = activeRecording != null

    fun stopVideoRecording() {
        // Do NOT null out activeRecording here — wait strictly for VideoRecordEvent.Finalize
        // so the UI never fake-stops while CameraX is still recording in the background.
        try {
            activeRecording?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopVideoRecording()
        colorProcessor.release()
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
