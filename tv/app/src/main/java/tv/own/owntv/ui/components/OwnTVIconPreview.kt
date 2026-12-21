package tv.own.owntv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The icons the top bar and the hero use, side by side at the bar's 24dp and the hero's 18dp. */
private val PreviewIcons = listOf(
    OwnTVIcon.SEARCH, OwnTVIcon.PERSON, OwnTVIcon.WEATHER, OwnTVIcon.PLAY, OwnTVIcon.INFO, OwnTVIcon.LANGUAGE,
    OwnTVIcon.BACKSPACE, OwnTVIcon.CLEAR, OwnTVIcon.LIST, OwnTVIcon.FILTER, OwnTVIcon.FAVORITE, OwnTVIcon.HISTORY,
)

@Composable
private fun IconStrip(dark: Boolean) {
    MonoTheme(MonoFormFactor.TV, darkTheme = dark) {
        val colors = MonoThemeTokens.colors
        Column(Modifier.background(colors.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (size in listOf(24, 18)) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    PreviewIcons.forEach { OwnTVIcon(it, colors.onBackground, Modifier.size(size.dp), strokeWidth = 2.dp) }
                }
            }
        }
    }
}

@Preview
@Composable
private fun CustomIconsDarkPreview() = IconStrip(dark = true)

@Preview
@Composable
private fun CustomIconsLightPreview() = IconStrip(dark = false)
