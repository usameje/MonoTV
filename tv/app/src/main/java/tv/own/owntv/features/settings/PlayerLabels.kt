package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import tv.own.owntv.R
import androidx.compose.ui.res.stringResource
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * Pass as `stringResource(id, *NO_ARGS)` for a string with a literal `%` and no placeholder. The i18n
 * validator requires every `%` to be written `%%`, and only the formatting overload turns it back into
 * one — the plain overload shows "100%%".
 */
internal val NO_ARGS: Array<Any> = emptyArray()

/** "Auto" for 0, else the picture height ("1080p") — Maximum video quality. */
@Composable
internal fun videoQualityLabel(height: Int): String =
    if (height <= 0) stringResource(R.string.settings_auto)
    else stringResource(R.string.settings_video_quality_lines, height).westernDigits()
