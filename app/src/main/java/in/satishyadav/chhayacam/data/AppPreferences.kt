package `in`.satishyadav.chhayacam.data

import android.content.Context
import android.content.SharedPreferences
import `in`.satishyadav.chhayacam.camera.WatermarkSettings

/**
 * Local-only offline preferences. No cloud backup, no sync, no network calls.
 * - ThemeMode intentionally defaults to AUTO on every launch.
 * - Volume hardware shutter intentionally defaults to ON immediately on launch.
 * - Framing aids, GPS location tag, and custom watermark all default to OFF.
 */
class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("chhayacam_local_prefs", Context.MODE_PRIVATE)

    var mirrorFrontCamera: Boolean
        get() = prefs.getBoolean(KEY_MIRROR_FRONT, true)
        set(value) { prefs.edit().putBoolean(KEY_MIRROR_FRONT, value).apply() }

    var shutterSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHUTTER_SOUND, true)
        set(value) { prefs.edit().putBoolean(KEY_SHUTTER_SOUND, value).apply() }

    var volumeKeyShutterEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOLUME_SHUTTER, true)
        set(value) { prefs.edit().putBoolean(KEY_VOLUME_SHUTTER, value).apply() }

    var gridRuleOfThirdsEnabled: Boolean
        get() = prefs.getBoolean(KEY_GRID_THIRDS, false)
        set(value) { prefs.edit().putBoolean(KEY_GRID_THIRDS, value).apply() }

    var gridGoldenRatioEnabled: Boolean
        get() = prefs.getBoolean(KEY_GRID_GOLDEN, false)
        set(value) { prefs.edit().putBoolean(KEY_GRID_GOLDEN, value).apply() }

    var horizonLevelerEnabled: Boolean
        get() = prefs.getBoolean(KEY_HORIZON_LEVELER, false)
        set(value) { prefs.edit().putBoolean(KEY_HORIZON_LEVELER, value).apply() }

    var gpsLocationTagEnabled: Boolean
        get() = prefs.getBoolean(KEY_GPS_TAG, false)
        set(value) { prefs.edit().putBoolean(KEY_GPS_TAG, value).apply() }

    var customSaveFolderUri: String?
        get() = prefs.getString(KEY_SAVE_FOLDER_URI, null)
        set(value) { prefs.edit().putString(KEY_SAVE_FOLDER_URI, value).apply() }

    var customSaveFolderName: String?
        get() = prefs.getString(KEY_SAVE_FOLDER_NAME, null)
        set(value) { prefs.edit().putString(KEY_SAVE_FOLDER_NAME, value).apply() }

    var watermarkSettings: WatermarkSettings
        get() = WatermarkSettings(
            enabled = prefs.getBoolean(KEY_WM_ENABLED, false),
            customText = prefs.getString(KEY_WM_TEXT, "ChhayaCam") ?: "ChhayaCam",
            includeDateTime = prefs.getBoolean(KEY_WM_DATE, true),
            includeDeviceName = prefs.getBoolean(KEY_WM_DEVICE, false)
        )
        set(value) {
            prefs.edit()
                .putBoolean(KEY_WM_ENABLED, value.enabled)
                .putString(KEY_WM_TEXT, value.customText)
                .putBoolean(KEY_WM_DATE, value.includeDateTime)
                .putBoolean(KEY_WM_DEVICE, value.includeDeviceName)
                .apply()
        }

    private companion object {
        const val KEY_MIRROR_FRONT = "mirror_front_camera"
        const val KEY_SHUTTER_SOUND = "shutter_sound_enabled"
        const val KEY_VOLUME_SHUTTER = "volume_key_shutter_enabled"
        const val KEY_GRID_THIRDS = "grid_rule_of_thirds"
        const val KEY_GRID_GOLDEN = "grid_golden_ratio"
        const val KEY_HORIZON_LEVELER = "horizon_leveler"
        const val KEY_GPS_TAG = "gps_location_tag"
        const val KEY_SAVE_FOLDER_URI = "custom_save_folder_uri"
        const val KEY_SAVE_FOLDER_NAME = "custom_save_folder_name"
        const val KEY_WM_ENABLED = "watermark_enabled"
        const val KEY_WM_TEXT = "watermark_text"
        const val KEY_WM_DATE = "watermark_include_date"
        const val KEY_WM_DEVICE = "watermark_include_device"
    }
}
