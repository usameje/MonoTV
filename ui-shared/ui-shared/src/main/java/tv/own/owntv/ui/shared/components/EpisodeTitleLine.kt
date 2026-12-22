package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * `S2 E4 · title` on one line from the app language's start edge: the code, then the dot, then the title, from
 * the right in Arabic. Three texts in a row, because in one string the dot goes to the wrong side of a code
 * that reads left to right. The [code] itself always reads left to right; a long title is cut.
 */
@Composable
fun EpisodeTitleLine(code: String, title: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(code, Modifier.testTag("episode_code"), style = style, color = color, maxLines = 1, textDirection = TextDirection.Ltr)
        MonoText("·", Modifier.testTag("episode_dot"), style = style, color = color, maxLines = 1)
        MonoText(
            title,
            Modifier.weight(1f, fill = false).testTag("episode_title"),
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
}
