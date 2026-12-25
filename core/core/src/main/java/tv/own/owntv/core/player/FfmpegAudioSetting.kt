package tv.own.owntv.core.player

import android.content.Context
import androidx.annotation.VisibleForTesting

/**
 * "FFmpeg audio decoder": whether ExoPlayer may decode sound with the engine's FFmpeg, for formats the
 * device has no decoder for (DTS, DTS-HD, TrueHD, MP2 on many boxes). On by default — hardware decoders
 * and passthrough still win via [OwnTVRenderersFactory], and FFmpeg only decodes what the device lacks.
 *
 * Read once per process, at app start ([load]), and fixed for the life of the process: a change only
 * takes effect after a restart, so no player ever runs half on one audio path and half on the other.
 * Kept per device in its own preferences file — it is about what this device's decoders do, so it is not
 * part of backups or local sync.
 *
 * Existing installs from before Exo-first VOD may have `ffmpeg_audio = false` stored from the old
 * default; [KEY_MIGRATED_DEFAULT_ON] resets that once to `true`, while honoring any manual toggle
 * saved afterwards.
 */
object FfmpegAudioSetting {

    private const val PREFS_NAME = "owntv_audio_engine"
    private const val KEY_FFMPEG_AUDIO = "ffmpeg_audio"
    private const val KEY_MIGRATED_DEFAULT_ON = "ffmpeg_audio_default_on_v1"

    /** What this process plays with. True by default until [load] reads an explicit opt-out. */
    @Volatile
    var active: Boolean = true
        private set

    /** Called by each app in `Application.onCreate`, before Koin starts and before any player exists. */
    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_MIGRATED_DEFAULT_ON, false)) {
            prefs.edit()
                .putBoolean(KEY_FFMPEG_AUDIO, true)
                .putBoolean(KEY_MIGRATED_DEFAULT_ON, true)
                .apply()
        }
        active = prefs.getBoolean(KEY_FFMPEG_AUDIO, true)
    }

    /** The saved choice — what the next start of the app will use. */
    fun saved(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_MIGRATED_DEFAULT_ON, false)) return true
        return prefs.getBoolean(KEY_FFMPEG_AUDIO, true)
    }

    /** Saves the choice for the next start. Written synchronously: the caller restarts the app right after. */
    fun save(context: Context, on: Boolean): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_FFMPEG_AUDIO, on)
            .putBoolean(KEY_MIGRATED_DEFAULT_ON, true)
            .commit()

    @VisibleForTesting
    fun setActiveForTesting(on: Boolean) {
        active = on
    }
}
