package `in`.satishyadav.chhayacam.camera

import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode
import kotlin.math.ln
import kotlin.math.pow

enum class CameraMode(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    PRO("Pro"),
    PORTRAIT("Portrait"),
    NIGHT("Night")
}

enum class CaptureFormat(val label: String) {
    JPEG("JPEG"),
    RAW("RAW"),
    RAW_JPEG("RAW+JPEG")
}

enum class FlashSetting(val label: String) {
    AUTO("Auto"),
    ON("On"),
    OFF("Off"),
    TORCH("Torch");

    fun next(): FlashSetting = when (this) {
        AUTO -> ON
        ON -> OFF
        OFF -> TORCH
        TORCH -> AUTO
    }
}

enum class WhiteBalancePreset(val label: String, val kelvin: Int?) {
    AUTO("Auto", null),
    DAYLIGHT("Day", 5500),
    CLOUDY("Cloudy", 6500),
    TUNGSTEN("Warm", 3200),
    FLUORESCENT("Fluor", 4000),
    SHADE("Shade", 7500)
}

enum class EdgeModeOption(val label: String, val camera2Value: Int) {
    OFF("Off", 0),           // CameraMetadata.EDGE_MODE_OFF
    FAST("Fast", 1),         // CameraMetadata.EDGE_MODE_FAST
    HIGH_QUALITY("HQ", 2)    // CameraMetadata.EDGE_MODE_HIGH_QUALITY
}

enum class NoiseReductionOption(val label: String, val camera2Value: Int) {
    OFF("Off", 0),           // CameraMetadata.NOISE_REDUCTION_MODE_OFF
    MINIMAL("Min", 3),       // CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL
    HIGH_QUALITY("HQ", 2)    // CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY
}

enum class ProControlTab(val label: String) {
    ISO("ISO"),
    SHUTTER("S"),
    FOCUS("MF"),
    WB("WB"),
    EV("EV"),
    EDGE("Edge"),
    NR("NR"),
    RAW("RAW")
}

/**
 * Lightweight, non-destructive color look presets shown from the top bar filter icon.
 */
enum class ColorPreset(
    val label: String,
    val tintColor: Color,
    val tintAlpha: Float,
    val swatchColor: Color
) {
    ORIGINAL("Original", Color.Transparent, 0f, Color(0xFFB5A698)),
    LATTE("Latte", Color(0xFFD8B894), 0.14f, Color(0xFFD8B894)),
    ESPRESSO("Espresso", Color(0xFF4A3224), 0.18f, Color(0xFF4A3224)),
    CREAM("Cream", Color(0xFFF3E5D0), 0.14f, Color(0xFFEBD9BF)),
    NOIR("Noir", Color(0xFF2B2826), 0.30f, Color(0xFF4A4542))
}

/**
 * Pure Kotlin representation of a Camera2 output dimension (keeps JVM unit tests stub-free).
 */
data class SensorSize(val width: Int, val height: Int) {
    val longEdge: Int get() = maxOf(width, height)
    val shortEdge: Int get() = minOf(width, height)
    val pixelArea: Long get() = width.toLong() * height.toLong()

    fun formatLabel(): String = "${longEdge}×${shortEdge}"

    fun megaPixelsLabel(): String {
        val mp = pixelArea / 1_000_000.0
        return if (mp >= 1.0) String.format(java.util.Locale.US, "%.1fMP", mp)
        else formatLabel()
    }
}

data class RawGateResult(
    val hasRawCapability: Boolean,
    val supportsRawAbove720p: Boolean,
    val maxRawSize: SensorSize?
)

/**
 * Enforces the strict RAW / DNG capture rule:
 * 1. Active sensor supports REQUEST_AVAILABLE_CAPABILITIES_RAW
 * 2. Active photo resolution is the sensor's maximum native resolution
 * 3. Resolution height (short edge, portrait/landscape normalized) is strictly > 720p
 */
object RawCapabilityGate {
    const val MIN_LONG_EDGE_PX = 1280
    const val MIN_SHORT_EDGE_PX = 720

    fun evaluate(
        hasRawCapability: Boolean,
        rawOutputSizes: List<SensorSize>
    ): RawGateResult {
        if (!hasRawCapability || rawOutputSizes.isEmpty()) {
            return RawGateResult(
                hasRawCapability = hasRawCapability,
                supportsRawAbove720p = false,
                maxRawSize = null
            )
        }

        val maxRaw = rawOutputSizes.maxByOrNull { it.pixelArea }
        val exceeds720p = maxRaw != null &&
            maxRaw.longEdge > MIN_LONG_EDGE_PX &&
            maxRaw.shortEdge > MIN_SHORT_EDGE_PX

        return RawGateResult(
            hasRawCapability = true,
            supportsRawAbove720p = exceeds720p,
            maxRawSize = if (exceeds720p) maxRaw else null
        )
    }

    fun isRawToggleAllowed(
        hasRawCapability: Boolean,
        supportsRawAbove720p: Boolean,
        selectedResolution: SensorSize?,
        maxNativeResolution: SensorSize?
    ): Boolean {
        if (!hasRawCapability || !supportsRawAbove720p) return false
        if (selectedResolution == null || maxNativeResolution == null) return false
        return selectedResolution == maxNativeResolution &&
            selectedResolution.shortEdge > MIN_SHORT_EDGE_PX
    }
}

/**
 * Converts a target white-balance color temperature (Kelvin) into approximate inverse
 * Camera2 RGGB channel gains so warm scenes boost blue and cool scenes boost red.
 */
object KelvinToRggb {
    const val MIN_KELVIN = 2000
    const val MAX_KELVIN = 10000

    data class Gains(val red: Float, val greenEven: Float, val greenOdd: Float, val blue: Float)

    fun calculate(kelvin: Int): Gains {
        val temp = kelvin.coerceIn(MIN_KELVIN, MAX_KELVIN) / 100.0
        val r: Double
        val g: Double
        val b: Double

        if (temp <= 66.0) {
            r = 255.0
            g = 99.4708025861 * ln(temp) - 161.1195681661
            b = if (temp <= 19.0) 0.0 else 138.5177312231 * ln(temp - 10.0) - 305.0447927307
        } else {
            r = 329.698727446 * (temp - 60.0).pow(-0.1332047592)
            g = 288.1221695283 * (temp - 60.0).pow(-0.0755148492)
            b = 255.0
        }

        val rn = (r.coerceIn(1.0, 255.0)) / 255.0
        val gn = (g.coerceIn(1.0, 255.0)) / 255.0
        val bn = (b.coerceIn(1.0, 255.0)) / 255.0

        // Neutralize the illuminant: divide by normalized RGB relative to green.
        val redGain = (gn / rn).toFloat().coerceIn(0.6f, 4.0f)
        val blueGain = (gn / bn).toFloat().coerceIn(0.6f, 4.0f)
        return Gains(red = redGain, greenEven = 1.0f, greenOdd = 1.0f, blue = blueGain)
    }
}

/**
 * Pure Kotlin orientation snapping (with hysteresis) and shortest-angle icon rotation helper.
 */
object OrientationHelper {
    private const val HYSTERESIS_DEGREES = 15

    fun snapDegrees(rawDegrees: Int, previousSnapped: Int): Int {
        if (rawDegrees < 0) return previousSnapped
        val normalized = ((rawDegrees % 360) + 360) % 360
        val distanceFromPrevious = angularDistance(normalized, previousSnapped)
        if (distanceFromPrevious < 45 + HYSTERESIS_DEGREES) {
            return previousSnapped
        }
        return when (normalized) {
            in 45 until 135 -> 90
            in 135 until 225 -> 180
            in 225 until 315 -> 270
            else -> 0
        }
    }

    fun targetIconRotation(deviceDegrees: Int): Float = when (((deviceDegrees % 360) + 360) % 360) {
        90 -> -90f
        180 -> 180f
        270 -> 90f
        else -> 0f
    }

    fun shortestAngleTarget(currentAngle: Float, deviceDegrees: Int): Float {
        val desired = targetIconRotation(deviceDegrees)
        var delta = (desired - currentAngle) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return currentAngle + delta
    }

    private fun angularDistance(a: Int, b: Int): Int {
        val diff = kotlin.math.abs(a - b) % 360
        return minOf(diff, 360 - diff)
    }
}

class HistogramData(
    val luminance: FloatArray,
    val red: FloatArray,
    val green: FloatArray,
    val blue: FloatArray
)

data class ProCapabilities(
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val hardwareLevelLabel: String = "Unknown",
    val hasFlashUnit: Boolean = false,
    val supportsManualSensor: Boolean = false,
    val supportsAeLock: Boolean = false,
    val supportsManualAwbKelvin: Boolean = false,
    val availableWbPresets: List<WhiteBalancePreset> = listOf(WhiteBalancePreset.AUTO),
    val availableEdgeModes: List<EdgeModeOption> = emptyList(),
    val availableNoiseReductionModes: List<NoiseReductionOption> = emptyList(),
    val hasRawCapability: Boolean = false,
    val supportsRawAbove720p: Boolean = false,
    val supportsRawOutputFormat: Boolean = false,
    val supportsRawJpegOutputFormat: Boolean = false,
    val maxRawResolution: SensorSize? = null,
    val maxJpegResolution: SensorSize? = null,
    val availablePhotoResolutions: List<SensorSize> = emptyList(),
    val isoMin: Int = 100,
    val isoMax: Int = 1600,
    val exposureTimeMinNs: Long = 1_000_000L,
    val exposureTimeMaxNs: Long = 100_000_000L,
    val minFocusDistance: Float = 0f,
    val evMin: Int = -4,
    val evMax: Int = 4,
    val evStep: Float = 0.5f
)

data class ProSettings(
    val manualExposureEnabled: Boolean = false,
    val aeLocked: Boolean = false,
    val iso: Int = 200,
    val exposureTimeNs: Long = 8_333_333L,
    val focusDistance: Float? = null,
    val wbPreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val manualWbKelvinEnabled: Boolean = false,
    val wbKelvin: Int = 5500,
    val evIndex: Int = 0,
    val edgeMode: EdgeModeOption? = null,
    val noiseReductionMode: NoiseReductionOption? = null
)

/**
 * Pure state-transition helpers for front/back lens switching and RAW gating.
 */
object LensSwitchEvaluator {
    fun onLensSwitchRequested(current: CameraUiState, nextLensFacing: Int): CameraUiState {
        return current.copy(
            lensFacing = nextLensFacing,
            cameraFlipCount = current.cameraFlipCount + 1,
            extensionActiveLabel = null,
            extensionFallbackMessage = null,
            zoomRatio = 1f,
            focusPoint = null,
            flashSetting = FlashSetting.OFF,
            captureFormat = CaptureFormat.JPEG,
            selectedPhotoResolution = null,
            proCapabilities = ProCapabilities(lensFacing = nextLensFacing),
            proSettings = ProSettings()
        )
    }

    fun onLensCapabilitiesProbed(
        current: CameraUiState,
        probedCapabilities: ProCapabilities
    ): CameraUiState {
        val selectedRes = current.selectedPhotoResolution
            ?.takeIf { it in probedCapabilities.availablePhotoResolutions }
            ?: probedCapabilities.maxJpegResolution

        val rawAllowed = RawCapabilityGate.isRawToggleAllowed(
            hasRawCapability = probedCapabilities.hasRawCapability,
            supportsRawAbove720p = probedCapabilities.supportsRawAbove720p,
            selectedResolution = selectedRes,
            maxNativeResolution = probedCapabilities.maxJpegResolution
        )
        val safeFormat = sanitizeCaptureFormat(current.captureFormat, probedCapabilities, rawAllowed)

        val clampedPro = current.proSettings.copy(
            manualExposureEnabled = current.proSettings.manualExposureEnabled &&
                probedCapabilities.supportsManualSensor,
            aeLocked = current.proSettings.aeLocked && probedCapabilities.supportsAeLock,
            manualWbKelvinEnabled = current.proSettings.manualWbKelvinEnabled &&
                probedCapabilities.supportsManualAwbKelvin,
            wbPreset = current.proSettings.wbPreset
                .takeIf { it in probedCapabilities.availableWbPresets }
                ?: WhiteBalancePreset.AUTO,
            iso = current.proSettings.iso.coerceIn(
                probedCapabilities.isoMin,
                probedCapabilities.isoMax
            ),
            exposureTimeNs = current.proSettings.exposureTimeNs.coerceIn(
                probedCapabilities.exposureTimeMinNs,
                probedCapabilities.exposureTimeMaxNs
            ),
            evIndex = current.proSettings.evIndex.coerceIn(
                probedCapabilities.evMin,
                probedCapabilities.evMax
            ),
            focusDistance = if (probedCapabilities.minFocusDistance > 0f) {
                current.proSettings.focusDistance?.coerceIn(0f, probedCapabilities.minFocusDistance)
            } else {
                null
            },
            edgeMode = current.proSettings.edgeMode
                ?.takeIf { it in probedCapabilities.availableEdgeModes },
            noiseReductionMode = current.proSettings.noiseReductionMode
                ?.takeIf { it in probedCapabilities.availableNoiseReductionModes }
        )

        return current.copy(
            proCapabilities = probedCapabilities,
            proSettings = clampedPro,
            selectedPhotoResolution = selectedRes,
            captureFormat = safeFormat,
            flashSetting = if (probedCapabilities.hasFlashUnit) current.flashSetting else FlashSetting.OFF,
            activeProTab = if (current.activeProTab == ProControlTab.RAW && !rawAllowed) {
                ProControlTab.ISO
            } else {
                current.activeProTab
            }
        )
    }

    fun onPhotoResolutionSelected(current: CameraUiState, newResolution: SensorSize): CameraUiState {
        val rawAllowed = RawCapabilityGate.isRawToggleAllowed(
            hasRawCapability = current.proCapabilities.hasRawCapability,
            supportsRawAbove720p = current.proCapabilities.supportsRawAbove720p,
            selectedResolution = newResolution,
            maxNativeResolution = current.proCapabilities.maxJpegResolution
        )
        return current.copy(
            selectedPhotoResolution = newResolution,
            captureFormat = sanitizeCaptureFormat(current.captureFormat, current.proCapabilities, rawAllowed),
            activeProTab = if (!rawAllowed && current.activeProTab == ProControlTab.RAW) {
                ProControlTab.ISO
            } else {
                current.activeProTab
            }
        )
    }

    private fun sanitizeCaptureFormat(
        requested: CaptureFormat,
        caps: ProCapabilities,
        rawAllowed: Boolean
    ): CaptureFormat {
        if (!rawAllowed) return CaptureFormat.JPEG
        return when (requested) {
            CaptureFormat.JPEG -> CaptureFormat.JPEG
            CaptureFormat.RAW -> if (caps.supportsRawOutputFormat) CaptureFormat.RAW else CaptureFormat.JPEG
            CaptureFormat.RAW_JPEG -> when {
                caps.supportsRawJpegOutputFormat -> CaptureFormat.RAW_JPEG
                caps.supportsRawOutputFormat -> CaptureFormat.RAW
                else -> CaptureFormat.JPEG
            }
        }
    }
}

data class CameraUiState(
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val activeMode: CameraMode = CameraMode.PHOTO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val cameraFlipCount: Int = 0,
    val deviceOrientationDegrees: Int = 0,
    val activePreset: ColorPreset = ColorPreset.ORIGINAL,
    val flashSetting: FlashSetting = FlashSetting.AUTO,
    val captureFormat: CaptureFormat = CaptureFormat.JPEG,
    val selectedPhotoResolution: SensorSize? = null,
    val isCapturing: Boolean = false,
    val isBursting: Boolean = false,
    val burstCount: Int = 0,
    val isRecording: Boolean = false,
    val recordingSeconds: Long = 0L,
    val lastCaptureUri: Uri? = null,
    val lastCaptureIsVideo: Boolean = false,
    val lastCaptureThumbnail: Bitmap? = null,
    val focusPoint: Offset? = null,
    val zoomRatio: Float = 1f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val mirrorFrontCamera: Boolean = true,
    val shutterSoundEnabled: Boolean = true,
    val volumeKeyShutterEnabled: Boolean = true,
    val extensionActiveLabel: String? = null,
    val extensionFallbackMessage: String? = null,
    val activeProTab: ProControlTab = ProControlTab.ISO,
    val focusPeakingEnabled: Boolean = false,
    val histogramEnabled: Boolean = false,
    val proCapabilities: ProCapabilities = ProCapabilities(),
    val proSettings: ProSettings = ProSettings(),
    val showFilterTray: Boolean = false,
    val showSettingsMenu: Boolean = false,
    val showAboutDialog: Boolean = false,
    val statusMessage: String? = null,
    val cameraError: String? = null
) {
    val isRawToggleAvailable: Boolean
        get() = RawCapabilityGate.isRawToggleAllowed(
            hasRawCapability = proCapabilities.hasRawCapability,
            supportsRawAbove720p = proCapabilities.supportsRawAbove720p,
            selectedResolution = selectedPhotoResolution,
            maxNativeResolution = proCapabilities.maxJpegResolution
        ) && (proCapabilities.supportsRawOutputFormat || proCapabilities.supportsRawJpegOutputFormat)
}
