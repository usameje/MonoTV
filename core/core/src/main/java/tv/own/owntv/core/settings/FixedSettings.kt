package tv.own.owntv.core.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.settings.SettingsRepository.Keys
import tv.own.owntv.core.theme.BackgroundStyle
import tv.own.owntv.core.theme.GlassConfig

/**
 * Settings one app has no row for. That app always reads the value given here, whatever is stored: a
 * value an older version, a backup or a sync left behind would otherwise stay with a user who has no
 * way to change it. Nothing is erased. Backups still carry the stored value, and the other app reads it.
 */
class FixedSettings private constructor(
    /** The value read for each key; null means the setting's own default. */
    private val values: Map<Preferences.Key<*>, Any?> = emptyMap(),
    /** Keys that carry a profile id or a menu name after one of these: read as never set. */
    private val unsetPrefixes: List<String> = emptyList(),
    /** Settings that now share one row: the first reads what the second holds. */
    private val follows: Map<Preferences.Key<*>, Preferences.Key<*>> = emptyMap(),
    /** Whether a playlist may name its own engine; these are stored with the playlist, not here. */
    internal val playlistEngines: Boolean = true,
) {
    /** The last file seen and its result: every collector gets the same [Preferences] on a write. */
    @Volatile private var last: Pair<Preferences, Preferences>? = null

    internal fun over(stored: Preferences): Preferences {
        if (values.isEmpty() && unsetPrefixes.isEmpty() && follows.isEmpty()) return stored
        last?.let { (from, result) -> if (from === stored) return result }
        val read = stored.toMutablePreferences()
        stored.asMap().keys.filter { key -> unsetPrefixes.any { key.name.startsWith(it) } }.forEach { read -= it }
        values.forEach { (key, value) -> read.put(key, value) }
        follows.forEach { (key, source) -> read.put(key, stored.asMap()[source]) }
        return read.toPreferences().also { last = stored to it }
    }

    private fun MutablePreferences.put(key: Preferences.Key<*>, value: Any?) {
        @Suppress("UNCHECKED_CAST")
        if (value == null) this -= key else this[key as Preferences.Key<Any>] = value
    }

    companion object {
        /** Every stored value counts: the mobile app. */
        val NONE = FixedSettings()

        /** The rows the TV settings no longer have, see `docs/design/settings-31.md`. */
        val TV: FixedSettings by lazy {
            FixedSettings(
                values = unset(TV_UNSET) + buildMap {
                    put(Keys.METADATA_MODE, MetadataMode.TMDB_ONLY.name)
                    put(Keys.GUIDE_DAYS_TO_KEEP, 7)
                    put(Keys.RECORDING_PRE_ROLL_MINUTES, 1)
                    put(Keys.RECORDING_POST_ROLL_MINUTES, 3)
                    put(Keys.LIVE_LATENCY_RESET_416, true)
                    put(Keys.GLASS_SCOPE, GlassConfig.ON_BITS)
                    put(Keys.GLASS_ALPHA, SettingsRepository.GLASS_ALPHA_DEFAULT_PCT)
                    put(Keys.BG_STYLE, BackgroundStyle.STAGE.name)
                },
                unsetPrefixes = listOf(
                    "${Keys.FONT_SIZE_PCT.name}_", "${Keys.POPUP_FONT_SIZE_PCT.name}_",
                    HOME_CONFIG_PREFIX, MENU_ORDER_PREFIX, MENU_HIDDEN_PREFIX,
                ),
                follows = mapOf(
                    Keys.SKIP_RECAP to Keys.SKIP_INTRO,
                    Keys.SKIP_CREDITS to Keys.SKIP_INTRO,
                    Keys.SKIP_PREVIEW to Keys.SKIP_INTRO,
                    Keys.AUTO_FRAME_RATE_LIVE to Keys.AUTO_FRAME_RATE,
                ),
                playlistEngines = false,
            )
        }

        private fun unset(keys: List<Preferences.Key<*>>): Map<Preferences.Key<*>, Any?> = keys.associateWith { null }

        private val TV_UNSET: List<Preferences.Key<*>> = listOf(
            // Look
            Keys.FONT_SIZE_PCT, Keys.POPUP_FONT_SIZE_PCT, Keys.POPUP_SIZE_PCT, Keys.MAIN_FONT_FAMILY, Keys.POPUP_FONT_FAMILY,
            Keys.ACCENT, Keys.ACCENT_CUSTOM, Keys.FOCUS_HIGHLIGHT, Keys.FOCUS_HIGHLIGHT_WIDTH, Keys.BRAND_ACCENT_TRIANGLE,
            Keys.BG_LOOK, Keys.BG_DIM, Keys.BG_BLUR, Keys.BG_ACCENT_LIGHT,
            Keys.AMBIENT_GLOW_ENABLED, Keys.AMBIENT_GLOW_PULSE, Keys.ANIMATION_LEVEL,
            // Browsing, Home and the menu
            Keys.QUICK_PINNED, Keys.NAV_MENU_MODE, Keys.ANDROID_TV_HOME,
            Keys.REMEMBER_LAST_LIVE, Keys.REMEMBER_LAST_MOVIES, Keys.REMEMBER_LAST_SERIES,
            Keys.REMEMBER_CAT_LIVE, Keys.REMEMBER_CAT_MOVIES, Keys.REMEMBER_CAT_SERIES,
            Keys.LIVE_SHOW_ALL_RAIL, Keys.LIVE_SHOW_CATCHUP_RAIL, Keys.GUIDE_FOLLOWS_LIVE_CATEGORY,
            // The remote
            Keys.CH_NAV_ENABLED, Keys.CH_NAV_UP_SKIP, Keys.CH_NAV_DOWN_SKIP, Keys.REMOTE_SHORTCUT_BINDINGS,
            Keys.PLAYER_HOLD_OK, Keys.PLAYER_SHORT_OK, Keys.PLAYER_SWAP_CHANNEL_KEYS, Keys.PLAYER_NUMBER_KEYS_TUNE,
            Keys.PLAYER_DPAD_UP_DOWN, Keys.LIVE_LEFT_RIGHT_REWINDS,
            // Watching and recording
            Keys.LIVE_PREVIEW_ON_OK, Keys.DIRECT_TUNE, Keys.DEFAULT_ZOOM, Keys.DEFAULT_VOLUME,
            Keys.SEEK_STEP_SEC, Keys.LIVE_REWIND_STEP_SEC, Keys.TIMESHIFT_RESUME_MODE, Keys.RESUME_MODE, Keys.SKIP_BUTTON_SHOW,
            Keys.CATCHUP_PLAYER, Keys.CATCHUP_TZ, Keys.CATCHUP_OFFSET_MIN, Keys.BACKGROUND_PLAYBACK, Keys.PIP_ENABLED,
            Keys.RECORDING_RESERVE_CONNECTION, Keys.RECORD_WHAT_IM_WATCHING,
            Keys.ONLINE_LYRICS, Keys.ONLINE_COVERS, Keys.AUDIO_BACK_KEEPS_PLAYING,
            // The connection and the picture
            Keys.LIVE_LATENCY_MODE, Keys.LIVE_LATENCY_CUSTOM_SECS, Keys.LIVE_PREROLL_SECS, Keys.LIVE_TUNE_TIMEOUT_SECS,
            Keys.VOD_BUFFER_SECS, Keys.VOD_NETWORK_TIMEOUT_SECS, Keys.VOD_RECONNECTS, Keys.VERIFY_MPV_CERTIFICATES,
            Keys.AFR_PAUSE_SECS, Keys.AFR_MATCH_RESOLUTION, Keys.MEASURED_STREAM_STATS,
            // The engine and the decoders
            Keys.LIVE_ENGINE, Keys.VOD_ENGINE, Keys.VOD_PREFER_EXO, Keys.HW_DECODING, Keys.SOFTWARE_DECODE_ABOVE_1080P,
            Keys.TUNNELED_PLAYBACK, Keys.TUNNELING_FAILED, Keys.AUDIO_PASSTHROUGH,
            // Services
            Keys.METADATA_ENABLED, Keys.THEINTRODB_API_KEY, Keys.UPDATE_CHECK_ON_START,
        )
    }
}
