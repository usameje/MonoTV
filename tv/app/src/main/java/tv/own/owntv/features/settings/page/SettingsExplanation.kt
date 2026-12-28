package tv.own.owntv.features.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

@Composable
internal fun SettingsExplanation(row: SettingsRow) = SettingsExplanation(row.icon, row.title, row.help, preview = row.preview)

/** What a setting does, at the end side of the page: a picture of it or its icon, its name and a few plain lines. It takes no focus. */
@Composable
internal fun SettingsExplanation(
    icon: OwnTVIcon,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    preview: (@Composable () -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Column(modifier.fillMaxWidth()) {
        if (preview != null) {
            preview()
        } else {
            Box(Modifier.size(64.dp).background(colors.surface, MonoThemeTokens.shapes.large), contentAlignment = Alignment.Center) {
                OwnTVIcon(icon, colors.onBackground, Modifier.size(28.dp))
            }
        }
        MonoText(
            title.westernDigits(), style = type.heading, color = colors.onBackground, modifier = Modifier.padding(top = spacing.lg, bottom = spacing.sm),
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        MonoText(text.westernDigits(), style = type.body, color = colors.onSurfaceMuted, maxLines = 12, overflow = TextOverflow.Ellipsis)
    }
}
