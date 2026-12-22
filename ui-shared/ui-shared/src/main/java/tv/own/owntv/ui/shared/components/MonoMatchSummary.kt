package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * What the match window is for, and under it on a line of its own what the channel is matched to now: [label] and
 * [value]. The value is a text of its own with its own direction, so a Latin guide name keeps its order in a right-to-left language.
 */
@Composable
fun MonoMatchSummary(explanation: String, label: String, value: String?, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.body
    Column(modifier.padding(bottom = spacing.md), Arrangement.spacedBy(spacing.sm)) {
        MonoText(explanation, style = style, color = colors.onSurfaceMuted)
        if (!value.isNullOrBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                MonoText(label, Modifier.alignByBaseline(), style = style, color = colors.onSurfaceMuted, maxLines = 1)
                MonoText(
                    value,
                    Modifier.weight(1f, fill = false).alignByBaseline(),
                    style = style,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        }
    }
}
