package tv.own.owntv.features.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The remote tips on the empty Settings search page. Read only: no focus, hint or dimming. */
@Composable
internal fun SettingsTips(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        SettingsCardHeading(stringResource(R.string.settings_tips_title))
        Column(
            Modifier.fillMaxWidth().clip(MonoThemeTokens.shapes.large).background(MonoThemeTokens.colors.surface),
        ) {
            SettingsTip(
                OwnTVIcon.MORE,
                stringResource(R.string.settings_tip_hold),
                stringResource(R.string.settings_tip_hold_line),
            )
            SettingsTip(
                OwnTVIcon.KEYBOARD,
                stringResource(R.string.settings_tip_number),
                stringResource(R.string.settings_tip_number_line),
            )
            SettingsTip(
                OwnTVIcon.REMOTE_CHANNEL_UP,
                stringResource(R.string.settings_tip_channel),
                stringResource(R.string.settings_tip_channel_line),
            )
            SettingsTip(
                OwnTVIcon.BACK,
                stringResource(R.string.settings_tip_back),
                stringResource(R.string.settings_tip_back_line),
            )
        }
    }
}

@Composable
private fun SettingsTip(icon: OwnTVIcon, title: String, line: String) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.fillMaxWidth().padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, colors.onBackground, Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MonoListRhythm.LineGap)) {
            MonoText(title, style = type.label, color = colors.onBackground)
            MonoText(line, style = type.meta, color = colors.onSurfaceMuted)
        }
    }
}
