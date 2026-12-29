package `in`.satishyadav.chhayacam.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Local-only offline preferences. No cloud backup, no sync, no network calls.
 * Note: ThemeMode intentionally defaults to AUTO on every launch per design spec.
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

    private companion object {
        const val KEY_MIRROR_FRONT = "mirror_front_camera"
        const val KEY_SHUTTER_SOUND = "shutter_sound_enabled"
    }
}
