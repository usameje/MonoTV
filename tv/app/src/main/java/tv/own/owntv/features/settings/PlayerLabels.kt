package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import tv.own.owntv.R
import androidx.compose.ui.res.stringResource
import tv.own.owntv.core.player.EnginePreference

/**
 * Pass as `stringResource(id, *NO_ARGS)` for a string with a literal `%` and no placeholder. The i18n
 * validator requires every `%` to be written `%%`, and only the formatting overload turns it back into
 * one — the plain overload shows "100%%".
 */
internal val NO_ARGS: Array<Any> = emptyArray()

/** "Auto" for 0, else the picture height ("1080p") — Maximum video quality. */
@Composable
internal fun videoQualityLabel(height: Int): String =
    if (height <= 0) stringResource(R.string.settings_auto) else stringResource(R.string.settings_video_quality_lines, height)

/**
 * Label for one engine preference — "ExoPlayer, then mpv", "mpv only", and so on.
 *
 * The engine names themselves are brands and never translated (`settings_player_*` are
 * `translatable="false"`), so only the two sentence frames around them are, which is also why the same
 * four labels serve both sections.
 */
@Composable
internal fun engineLabel(preference: EnginePreference): String {
    val exo = stringResource(R.string.settings_player_exoplayer)
    val mpv = stringResource(R.string.settings_player_mpv)
    return when (preference) {
        EnginePreference.EXO_FIRST -> stringResource(R.string.settings_engine_order, exo, mpv)
        EnginePreference.MPV_FIRST -> stringResource(R.string.settings_engine_order, mpv, exo)
        EnginePreference.EXO_ONLY -> stringResource(R.string.settings_engine_only, exo)
        EnginePreference.MPV_ONLY -> stringResource(R.string.settings_engine_only, mpv)
    }
}
