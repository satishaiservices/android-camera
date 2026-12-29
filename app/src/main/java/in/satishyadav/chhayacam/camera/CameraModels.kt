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

data class ProCapabilities(
    val hardwareLevelLabel: String = "Unknown",
    val supportsManualSensor: Boolean = false,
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

data class CameraUiState(
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val activeMode: CameraMode = CameraMode.PHOTO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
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
