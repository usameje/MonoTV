package tv.own.owntv.features.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * The row that opens and closes the options a form does not need. Closed, it names what is [set] in there, so that
 * nothing changed by hand stays out of sight.
 */
@Composable
internal fun AdvancedOptionsRow(open: Boolean, set: List<String>, onToggle: () -> Unit, modifier: Modifier = Modifier, help: SettingHelp? = null) {
    val title = stringResource(R.string.settings_open_subtitles_advanced)
    val line = set.joinToString(stringResource(R.string.content_epg_bits_separator)).ifBlank { stringResource(R.string.settings_form_advanced_line) }
    SettingsInnerRow(
        OwnTVIcon.GEAR, title, line, null, onToggle, modifier,
        help = help ?: SettingHelp(title, stringResource(R.string.setup_asked_only_help)), expanded = open,
    )
}
