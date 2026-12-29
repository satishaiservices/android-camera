package `in`.satishyadav.chhayacam.camera

import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import `in`.satishyadav.chhayacam.ui.theme.ThemeMode

enum class CameraMode(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    PRO("Pro"),
    PORTRAIT("Portrait"),
    NIGHT("Night")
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
}

data class RawGateResult(
    val hasRawCapability: Boolean,
    val supportsRawAbove720p: Boolean,
    val maxRawSize: SensorSize?
)

/**
 * Enforces the RAW > 720p capability gate per lens.
 * Strictly requires both Camera2 RAW capability AND at least one RAW_SENSOR output strictly
 * larger than 1280×720 (normalized by long/short edge to handle portrait and landscape sensors).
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
}

/**
 * Pure Kotlin orientation snapping (with hysteresis), target rotation mapping,
 * and shortest-angle rotation calculation for smooth viewfinder icon animation.
 */
object OrientationHelper {
    private const val HYSTERESIS_DEGREES = 15

    fun snapDegrees(rawDegrees: Int, previousSnapped: Int): Int {
        if (rawDegrees < 0) return previousSnapped // ORIENTATION_UNKNOWN (-1)
        val normalized = ((rawDegrees % 360) + 360) % 360

        // Keep current bucket unless the device rotated well past the 45° boundary.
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

    /**
     * Converts OrientationEventListener snapped degrees (0, 90, 180, 270 clockwise device tilt)
     * into the counter-rotating icon angle so small viewfinder icons stay upright.
     */
    fun targetIconRotation(deviceDegrees: Int): Float = when (((deviceDegrees % 360) + 360) % 360) {
        90 -> -90f
        180 -> 180f
        270 -> 90f
        else -> 0f
    }

    /**
     * Computes a continuous rotation target taking the shortest angular path (never spins 270°).
     */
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

data class ProCapabilities(
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val hardwareLevelLabel: String = "Unknown",
    val supportsManualSensor: Boolean = false,
    val hasRawCapability: Boolean = false,
    val supportsRawAbove720p: Boolean = false,
    val maxRawResolution: SensorSize? = null,
    val maxJpegResolution: SensorSize? = null,
    val isoMin: Int = 100,
    val isoMax: Int = 1600,
    val exposureTimeMinNs: Long = 1_000_000L,   // 1/1000 s
    val exposureTimeMaxNs: Long = 100_000_000L, // 1/10 s
    val minFocusDistance: Float = 0f,
    val evMin: Int = -4,
    val evMax: Int = 4,
    val evStep: Float = 0.5f
)

data class ProSettings(
    val manualExposureEnabled: Boolean = false,
    val iso: Int = 200,
    val exposureTimeNs: Long = 8_333_333L, // ~1/120 s
    val focusDistance: Float? = null,      // null = continuous AF
    val evIndex: Int = 0
)

/**
 * Pure state-transition helpers for front/back lens switching so unit tests can directly
 * verify capability resets and RAW > 720p re-evaluation without Android dependencies.
 */
object LensSwitchEvaluator {
    fun onLensSwitchRequested(current: CameraUiState, nextLensFacing: Int): CameraUiState {
        return current.copy(
            lensFacing = nextLensFacing,
            cameraFlipCount = current.cameraFlipCount + 1,
            extensionActiveLabel = null,
            zoomRatio = 1f,
            focusPoint = null,
            // Immediately clear previous lens capabilities so stale back/front RAW or manual
            // flags are never carried over while the new lens is rebinding.
            proCapabilities = ProCapabilities(lensFacing = nextLensFacing),
            proSettings = ProSettings()
        )
    }

    fun onLensCapabilitiesProbed(
        current: CameraUiState,
        probedCapabilities: ProCapabilities
    ): CameraUiState {
        val clampedPro = current.proSettings.copy(
            manualExposureEnabled = current.proSettings.manualExposureEnabled &&
                probedCapabilities.supportsManualSensor,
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
            }
        )
        return current.copy(
            proCapabilities = probedCapabilities,
            proSettings = clampedPro
        )
    }
}

data class CameraUiState(
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val activeMode: CameraMode = CameraMode.PHOTO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val cameraFlipCount: Int = 0,
    val deviceOrientationDegrees: Int = 0,
    val activePreset: ColorPreset = ColorPreset.ORIGINAL,
    val isCapturing: Boolean = false,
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
    val extensionActiveLabel: String? = null,
    val proCapabilities: ProCapabilities = ProCapabilities(),
    val proSettings: ProSettings = ProSettings(),
    val showFilterTray: Boolean = false,
    val showSettingsMenu: Boolean = false,
    val showAboutDialog: Boolean = false,
    val statusMessage: String? = null,
    val cameraError: String? = null
)
