package `in`.satishyadav.chhayacam.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Local-only offline preferences. No cloud backup, no sync, no network calls.
 * - ThemeMode intentionally defaults to AUTO on every launch.
 * - Volume hardware shutter intentionally defaults to ON immediately on launch.
 */
class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("chhayacam_local_prefs", Context.MODE_PRIVATE)

    var mirrorFrontCamera: Boolean
        get() = prefs.getBoolean(KEY_MIRROR_FRONT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_MIRROR_FRONT, value).apply()
        }

    var shutterSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHUTTER_SOUND, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHUTTER_SOUND, value).apply()
        }

    var volumeKeyShutterEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOLUME_SHUTTER, true)
        set(value) {
            prefs.edit().putBoolean(KEY_VOLUME_SHUTTER, value).apply()
        }

    private companion object {
        const val KEY_MIRROR_FRONT = "mirror_front_camera"
        const val KEY_SHUTTER_SOUND = "shutter_sound_enabled"
        const val KEY_VOLUME_SHUTTER = "volume_key_shutter_enabled"
    }
}
