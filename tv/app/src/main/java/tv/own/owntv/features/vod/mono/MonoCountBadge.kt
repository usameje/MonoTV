package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A small rounded pill holding an item count: tabular numbers so a column of badges lines up, a
 * secondary fill on the panel and a softer ink-coloured fill on a focused (light) row.
 */
@Composable
internal fun MonoCountBadge(count: Int, focused: Boolean, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val fill = if (focused) colors.onFocus.copy(alpha = 0.12f) else colors.surfaceVariant
    val ink = if (focused) colors.onFocus else colors.onSurfaceMuted
    MonoText(
        text = count.toString().westernDigits(),
        style = MonoThemeTokens.typography.meta.merge(TextStyle(fontFeatureSettings = "tnum")).control(),
        color = ink,
        maxLines = 1,
        modifier = modifier
            .background(fill, MonoThemeTokens.shapes.pill)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
