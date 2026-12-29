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

enum class ExtraMode(val label: String, val subtitle: String) {
    QR_SCANNER("QR Scanner", "Offline barcode & QR reader"),
    DOCUMENT_SCANNER("Document Scanner", "High-contrast page capture"),
    PANORAMA("Panorama", "Guided multi-frame horizontal stitch"),
    TIME_LAPSE("Time-Lapse", "Interval capture sequence"),
    SLOW_MOTION("Slow Motion", "High-speed 120fps+ capture")
}

enum class WatermarkPlacement {
    BOTTOM_LEFT
}

data class WatermarkSettings(
    val enabled: Boolean = false,
    val customText: String = "ChhayaCam",
    val includeDateTime: Boolean = true,
    val includeDeviceName: Boolean = false,
    val placement: WatermarkPlacement = WatermarkPlacement.BOTTOM_LEFT
) {
    fun buildStampLine(dateTimeText: String, deviceName: String): String {
        val parts = buildList {
            val trimmed = customText.trim()
            if (trimmed.isNotEmpty()) add(trimmed)
            if (includeDeviceName && deviceName.isNotBlank()) add(deviceName.trim())
            if (includeDateTime && dateTimeText.isNotBlank()) add(dateTimeText.trim())
        }
        return parts.joinToString(" · ")
    }
}

/**
 * Pure capability-gating helpers shared by Compose UI and unit tests so unsupported
 * hardware controls/modes gracefully disable with zero risk of Android 10–12 crashes.
 */
object HardwareCapabilityGate {
    fun isProTabSupported(
        tab: ProControlTab,
        caps: ProCapabilities,
        rawToggleAvailable: Boolean
    ): Boolean = when (tab) {
        ProControlTab.ISO, ProControlTab.SHUTTER -> caps.supportsManualSensor
        ProControlTab.FOCUS -> caps.minFocusDistance > 0f
        ProControlTab.WB -> caps.availableWbPresets.size > 1 || caps.supportsManualAwbKelvin
        ProControlTab.EV -> caps.evMax > caps.evMin || caps.supportsAeLock
        ProControlTab.EDGE -> caps.availableEdgeModes.isNotEmpty()
        ProControlTab.NR -> caps.availableNoiseReductionModes.isNotEmpty()
        ProControlTab.RAW -> rawToggleAvailable
    }

    fun isExtraModeSupported(mode: ExtraMode, caps: ProCapabilities): Boolean =
        mode in caps.availableExtraModes
}

data class MediaItem(
    val uri: Uri,
    val isVideo: Boolean,
    val displayName: String,
    val dateAddedSec: Long,
    val sizeBytes: Long
)

data class MediaExifMetadata(
    val fileName: String,
    val resolution: String,
    val fileSizeLabel: String,
    val iso: String,
    val shutterSpeed: String,
    val aperture: String,
    val lens: String,
    val dateTime: String,
    val location: String?
)

enum class VideoRecordingPhase {
    IDLE,
    STARTING,
    RECORDING,
    PAUSED,
    STOPPING
}

/**
 * Pure video recording state machine strictly driven by CameraX VideoRecordEvent callbacks.
 * Never fake-stops the UI before Finalize fires.
 */
object VideoRecordingStateMachine {
    fun onStartRequested(current: VideoRecordingPhase): VideoRecordingPhase =
        if (current == VideoRecordingPhase.IDLE) VideoRecordingPhase.STARTING else current

    fun onEventStart(): VideoRecordingPhase = VideoRecordingPhase.RECORDING

    fun onEventPause(current: VideoRecordingPhase): VideoRecordingPhase =
        if (current == VideoRecordingPhase.RECORDING) VideoRecordingPhase.PAUSED else current

    fun onEventResume(current: VideoRecordingPhase): VideoRecordingPhase =
        if (current == VideoRecordingPhase.PAUSED) VideoRecordingPhase.RECORDING else current

    fun onStopRequested(current: VideoRecordingPhase): VideoRecordingPhase =
        if (current == VideoRecordingPhase.RECORDING || current == VideoRecordingPhase.PAUSED || current == VideoRecordingPhase.STARTING) {
            VideoRecordingPhase.STOPPING
        } else {
            current
        }

    fun onEventFinalize(): VideoRecordingPhase = VideoRecordingPhase.IDLE
}

/**
 * Candidate camera descriptor used by multi-lens OEM extension probing (BOKEH / NIGHT).
 */
data class CameraLensCandidate(
    val cameraId: String,
    val lensFacing: Int,
    val supportsExtension: Boolean
)

data class ExtensionSelectionResult(
    val selectedCameraId: String?,
    val extensionEnabled: Boolean,
    val fallbackMessage: String?
)

/**
 * Iterates all physical/logical lenses matching the active facing direction and prefers
 * whichever lens supports the requested OEM extension (BOKEH or NIGHT).
 * If none support it, silently falls back to standard Photo with zero warning banner.
 */
object ExtensionLensSelector {
    fun selectBestLens(
        candidates: List<CameraLensCandidate>,
        targetLensFacing: Int
    ): ExtensionSelectionResult {
        val matching = candidates.filter { it.lensFacing == targetLensFacing }
        val extensionLens = matching.firstOrNull { it.supportsExtension }
        return if (extensionLens != null) {
            ExtensionSelectionResult(
                selectedCameraId = extensionLens.cameraId,
                extensionEnabled = true,
                fallbackMessage = null
            )
        } else {
            ExtensionSelectionResult(
                selectedCameraId = matching.firstOrNull()?.cameraId,
                extensionEnabled = false,
                fallbackMessage = null // Silently fall back — never show a warning banner.
            )
        }
    }
}

/**
 * Ensures switching between any of the 15 color grading / film filters NEVER triggers
 * a CameraX unbindAll() or rebind. Filters update the active GL shader uniform in-place.
 */
object FilterSwitchPolicy {
    fun requiresCameraRebind(previous: FilmFilter, next: FilmFilter): Boolean = false
}

/**
 * Guarantees CameraEffect target bitmask NEVER uses the unsupported PREVIEW | IMAGE_CAPTURE pair.
 * Photo/Pro/Portrait/Night filters use PREVIEW for live look + JPEG bitmap post-processing on save,
 * leaving RAW/DNG sensor data untouched.
 */
object CameraEffectTargetPolicy {
    const val TARGET_NONE = 0
    const val TARGET_PREVIEW = 1              // CameraEffect.PREVIEW
    const val TARGET_VIDEO_CAPTURE = 2        // CameraEffect.VIDEO_CAPTURE
    const val TARGET_PREVIEW_AND_VIDEO = 3    // CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE

    fun resolveTargets(
        isVideoMode: Boolean,
        shouldApplyFilter: Boolean,
        isRawCapture: Boolean
    ): Int {
        if (!shouldApplyFilter) return TARGET_NONE
        return if (isVideoMode) {
            TARGET_PREVIEW_AND_VIDEO
        } else {
            // Never return PREVIEW | IMAGE_CAPTURE (unsupported by CameraX).
            // Live viewfinder gets the GPU shader; JPEG save gets the filter baked on IO thread;
            // RAW/DNG stays untouched raw sensor data.
            TARGET_PREVIEW
        }
    }

    fun isSupportedBitmask(targets: Int): Boolean =
        targets == TARGET_NONE ||
            targets == TARGET_PREVIEW ||
            targets == TARGET_VIDEO_CAPTURE ||
            targets == TARGET_PREVIEW_AND_VIDEO
}

/**
 * Save folder policy: defaults to DCIM/ChhayaCam/, supports custom SAF tree URIs,
 * and falls back cleanly when unset or permission is revoked.
 */
object SaveFolderPolicy {
    const val DEFAULT_DISPLAY_PATH = "DCIM/ChhayaCam/"

    data class ResolvedFolder(
        val treeUriString: String?,
        val displayPath: String,
        val isCustom: Boolean
    )

    fun resolve(
        customTreeUri: String?,
        customDisplayName: String?,
        hasPersistedPermission: Boolean
    ): ResolvedFolder {
        if (!customTreeUri.isNullOrBlank() && hasPersistedPermission) {
            val label = customDisplayName?.takeIf { it.isNotBlank() } ?: "Custom Folder"
            return ResolvedFolder(
                treeUriString = customTreeUri,
                displayPath = label,
                isCustom = true
            )
        }
        return ResolvedFolder(
            treeUriString = null,
            displayPath = DEFAULT_DISPLAY_PATH,
            isCustom = false
        )
    }
}

/**
 * Pure helper for ordering recent media items newest-first in the preview pager.
 */
object MediaPagerHelper {
    fun sortNewestFirst(items: List<MediaItem>): List<MediaItem> =
        items.sortedWith(compareByDescending<MediaItem> { it.dateAddedSec }.thenByDescending { it.displayName })

    fun orderNewestFirst(entries: List<Pair<Long, String>>): List<String> =
        entries.sortedWith(compareByDescending<Pair<Long, String>> { it.first }.thenByDescending { it.second })
            .map { it.second }

    fun isVideoItem(item: MediaItem): Boolean =
        isVideoFileName(item.displayName, item.isVideo)

    fun isVideoFileName(displayName: String, isVideoFlag: Boolean = false): Boolean =
        isVideoFlag || displayName.endsWith(".mp4", ignoreCase = true)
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
 * 15 real-time GPU shader color grading & film looks (Photo JPEG, Video, and Pro preview).
 * RAW/DNG captures intentionally remain untouched raw sensor data.
 */
enum class FilmFilter(
    val shaderIndex: Int,
    val label: String,
    val swatchColor: Color
) {
    ORIGINAL(0, "Original", Color(0xFFB5A698)),
    BW_MONO(1, "B&W", Color(0xFF8E8E8E)),
    HIGH_CONTRAST_BW(2, "Hi-Con B&W", Color(0xFF2B2B2B)),
    SEPIA(3, "Sepia", Color(0xFF9C7A54)),
    VINTAGE_FILM(4, "Vintage Film", Color(0xFFB5926B)),
    OLD_FILM(5, "Old Film", Color(0xFFCBB18B)),
    GRAIN_FILM(6, "Grain Film", Color(0xFF9A8B7A)),
    WARM_CINEMA(7, "Warm Cinema", Color(0xFFC48A5A)),
    COOL_TEAL(8, "Cool Teal", Color(0xFF4F8287)),
    VIVID(9, "Vivid", Color(0xFFD16D56)),
    MATTE_FADE(10, "Matte Fade", Color(0xFFA89F95)),
    RETRO_WARM(11, "Retro Warm", Color(0xFFCE9A64)),
    EMERALD_MOODY(12, "Emerald Moody", Color(0xFF3E6354)),
    OLD_FILM_BW(13, "Old Film B&W", Color(0xFF757068)),
    VINTAGE_BW(14, "Vintage B&W", Color(0xFF5A554E))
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

    fun videoShortLabel(): String = when {
        shortEdge >= 2160 || longEdge >= 3840 -> "4K"
        shortEdge >= 1080 || longEdge >= 1920 -> "1080p"
        shortEdge >= 720 || longEdge >= 1280 -> "720p"
        shortEdge >= 480 || longEdge >= 640 -> "480p"
        else -> "${shortEdge}p"
    }
}

data class VideoProfileOption(
    val size: SensorSize,
    val supports30Fps: Boolean,
    val supports60Fps: Boolean
) {
    fun supportsFps(fps: Int): Boolean = when (fps) {
        60 -> supports60Fps
        30 -> supports30Fps
        else -> false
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

/**
 * Evaluates video resolution & frame rate support accurately per lens.
 */
object VideoProfileHelper {
    fun buildSupportedFps(
        availableRanges: List<Pair<Int, Int>>,
        minFrameDurationNs: Long
    ): Pair<Boolean, Boolean> {
        val rangeSupports30 = availableRanges.any { it.second >= 30 }
        val rangeSupports60 = availableRanges.any { it.second >= 60 }
        val durationSupports30 = minFrameDurationNs <= 0L || minFrameDurationNs <= 37_000_000L
        val durationSupports60 = minFrameDurationNs <= 0L || minFrameDurationNs <= 18_500_000L
        return (rangeSupports30 && durationSupports30) to (rangeSupports60 && durationSupports60)
    }

    fun pickBestDefaultVideoProfile(profiles: List<VideoProfileOption>): VideoProfileOption? {
        // Prefer 1080p if available, otherwise highest supported resolution.
        return profiles.firstOrNull { it.size.shortEdge == 1080 }
            ?: profiles.lastOrNull()
    }

    fun supports1080p(profiles: List<VideoProfileOption>): Boolean =
        profiles.any { it.size.shortEdge == 1080 || (it.size.longEdge == 1920 && it.size.shortEdge >= 1080) }

    fun supports4K(profiles: List<VideoProfileOption>): Boolean =
        profiles.any { it.size.shortEdge >= 2160 || it.size.longEdge >= 3840 }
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
    // Sorted SMALLEST -> HIGHEST
    val availablePhotoResolutions: List<SensorSize> = emptyList(),
    // Sorted SMALLEST -> HIGHEST
    val availableVideoProfiles: List<VideoProfileOption> = emptyList(),
    val availableExtraModes: Set<ExtraMode> = setOf(
        ExtraMode.QR_SCANNER,
        ExtraMode.DOCUMENT_SCANNER,
        ExtraMode.PANORAMA,
        ExtraMode.TIME_LAPSE
    ),
    val slowMotionFpsLabel: String? = null,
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
            videoTorchEnabled = false,
            captureFormat = CaptureFormat.JPEG,
            selectedPhotoResolution = null,
            selectedVideoResolution = null,
            selectedVideoFps = 30,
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

        val chosenVideoProfile = probedCapabilities.availableVideoProfiles
            .firstOrNull { it.size == current.selectedVideoResolution }
            ?: VideoProfileHelper.pickBestDefaultVideoProfile(probedCapabilities.availableVideoProfiles)

        val safeFps = if (chosenVideoProfile?.supportsFps(current.selectedVideoFps) == true) {
            current.selectedVideoFps
        } else if (chosenVideoProfile?.supports30Fps == true) {
            30
        } else {
            30
        }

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
            selectedVideoResolution = chosenVideoProfile?.size,
            selectedVideoFps = safeFps,
            captureFormat = safeFormat,
            flashSetting = if (probedCapabilities.hasFlashUnit) current.flashSetting else FlashSetting.OFF,
            videoTorchEnabled = if (probedCapabilities.hasFlashUnit) current.videoTorchEnabled else false,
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
    val activeFilter: FilmFilter = FilmFilter.ORIGINAL,
    val flashSetting: FlashSetting = FlashSetting.AUTO,
    val videoTorchEnabled: Boolean = false,
    val captureFormat: CaptureFormat = CaptureFormat.JPEG,
    val selectedPhotoResolution: SensorSize? = null,
    val selectedVideoResolution: SensorSize? = null,
    val selectedVideoFps: Int = 30,
    val isCapturing: Boolean = false,
    val isBursting: Boolean = false,
    val burstCount: Int = 0,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingPhase: VideoRecordingPhase = VideoRecordingPhase.IDLE,
    val isMicMuted: Boolean = false,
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
    val gridRuleOfThirdsEnabled: Boolean = false,
    val gridGoldenRatioEnabled: Boolean = false,
    val horizonLevelerEnabled: Boolean = false,
    val horizonTiltDegrees: Float = 0f,
    val gpsLocationTagEnabled: Boolean = false,
    val saveFolderDisplayPath: String = SaveFolderPolicy.DEFAULT_DISPLAY_PATH,
    val isCustomSaveFolder: Boolean = false,
    val watermarkSettings: WatermarkSettings = WatermarkSettings(),
    val activeExtraMode: ExtraMode? = null,
    val timeLapseIntervalSec: Int = 2,
    val isTimeLapseRunning: Boolean = false,
    val timeLapseFrameCount: Int = 0,
    val panoramaFrameCount: Int = 0,
    val panoramaThumbnails: List<Bitmap> = emptyList(),
    val qrScanResult: String? = null,
    val extensionActiveLabel: String? = null,
    val extensionFallbackMessage: String? = null,
    val activeProTab: ProControlTab = ProControlTab.ISO,
    val focusPeakingEnabled: Boolean = false,
    val histogramEnabled: Boolean = false,
    val proCapabilities: ProCapabilities = ProCapabilities(),
    val proSettings: ProSettings = ProSettings(),
    val recentMedia: List<MediaItem> = emptyList(),
    val showFilterTray: Boolean = false,
    val showSettingsScreen: Boolean = false,
    val showAboutScreen: Boolean = false,
    val showMediaViewer: Boolean = false,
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

    val activeVideoProfile: VideoProfileOption?
        get() = proCapabilities.availableVideoProfiles.firstOrNull { it.size == selectedVideoResolution }
}
