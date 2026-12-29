package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.core.player.AudioOutputKind
import tv.own.owntv.core.player.TrackLanguages
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.skip.SkipMode
import tv.own.owntv.ui.shared.epg.isolated
import tv.own.owntv.ui.shared.format.westernDigits

// What a setting is set to, in the words of its row and its panel.

@Composable
internal fun onOff(on: Boolean): String = stringResource(if (on) R.string.common_on else R.string.common_off)

/** "On" for all of [parts], "Off" for none, else the names of those that are on. */
@Composable
internal fun partsLabel(parts: List<Pair<String, Boolean>>): String = when {
    parts.none { it.second } -> stringResource(R.string.common_off)
    parts.all { it.second } -> stringResource(R.string.common_on)
    else -> parts.filter { it.second }.joinToString(stringResource(R.string.content_epg_bits_separator)) { it.first }
}

@Composable
internal fun skipLabel(mode: SkipMode): String = stringResource(
    when (mode) {
        SkipMode.OFF -> R.string.common_off
        SkipMode.BUTTON -> R.string.settings_skip_mode_button
        SkipMode.AUTO -> R.string.settings_skip_mode_auto
    },
)

/** The channel preview: nothing, a picture, or a picture and its sound. */
internal enum class PreviewMode { OFF, MUTED, SOUND }

internal fun previewMode(on: Boolean, sound: Boolean): PreviewMode = when {
    !on -> PreviewMode.OFF
    sound -> PreviewMode.SOUND
    else -> PreviewMode.MUTED
}

@Composable
internal fun previewLabel(mode: PreviewMode): String = stringResource(
    when (mode) {
        PreviewMode.OFF -> R.string.common_off
        PreviewMode.MUTED -> R.string.settings_page_preview_muted
        PreviewMode.SOUND -> R.string.settings_page_preview_sound
    },
)

@Composable
internal fun reminderLabel(mode: SettingsRepository.ReminderMode): String = stringResource(
    when (mode) {
        SettingsRepository.ReminderMode.ASK -> R.string.settings_reminder_ask
        SettingsRepository.ReminderMode.SWITCH -> R.string.settings_reminder_switch
        SettingsRepository.ReminderMode.NOTIFY -> R.string.settings_reminder_notify
    },
)

@Composable
internal fun languageLabel(tag: String): String =
    SupportedLocales.all.find { it.languageTag == tag }?.endonym ?: stringResource(R.string.settings_language_system_default)

@Composable
internal fun trackLanguageLabel(code: String, audio: Boolean = false): String = when (code) {
    "" -> stringResource(if (audio) R.string.settings_auto else R.string.settings_none_auto)
    TrackLanguages.ORIGINAL -> stringResource(R.string.settings_language_original)
    else -> TrackLanguages.displayName(code, LocalConfiguration.current.locales[0])
}

/** No preference first, then, for sound, the film's own language, then every language by its name. */
@Composable
internal fun trackLanguageChoices(withOriginal: Boolean): List<SettingsChoice<String>> {
    val locale = LocalConfiguration.current.locales[0]
    val auto = trackLanguageLabel("", audio = withOriginal)
    val original = trackLanguageLabel(TrackLanguages.ORIGINAL)
    return remember(locale, withOriginal, auto, original) {
        listOfNotNull(SettingsChoice("", auto), SettingsChoice(TrackLanguages.ORIGINAL, original).takeIf { withOriginal }) +
            TrackLanguages.sortedFor(locale).map { SettingsChoice(it, TrackLanguages.displayName(it, locale)) }
    }
}

@Composable
internal fun savedLabel(count: Int): String =
    if (count == 0) stringResource(R.string.settings_reset_player_choices_none)
    else pluralStringResource(R.plurals.settings_reset_player_choices_count, count, count)

@Composable
internal fun outputDelayLabel(output: AudioOutputKind, ms: Int): String =
    stringResource(
        R.string.settings_output_audio_delay_value,
        isolated(stringResource(outputName(output))),
        isolated(stringResource(R.string.settings_audio_delay_value, ms).westernDigits()),
    )

internal fun outputName(output: AudioOutputKind): Int = when (output) {
    AudioOutputKind.HDMI -> R.string.settings_audio_output_hdmi
    AudioOutputKind.ARC -> R.string.settings_audio_output_arc
    AudioOutputKind.BLUETOOTH -> R.string.settings_audio_output_bluetooth
    AudioOutputKind.SPEAKER -> R.string.settings_audio_output_speaker
    AudioOutputKind.OTHER -> R.string.settings_audio_output_other
}
