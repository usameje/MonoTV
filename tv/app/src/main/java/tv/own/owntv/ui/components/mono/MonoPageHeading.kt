package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The name of a page, a list or a window. Bold is for titles on a picture: on a plain page it closes the Arabic letters up. */
@Composable
@ReadOnlyComposable
internal fun monoHeadingStyle(): TextStyle = MonoThemeTokens.typography.title.copy(fontWeight = FontWeight.Medium)

/** A page's name over its cards, and a small line over it. */
@Composable
fun MonoPageHeading(
    title: String,
    modifier: Modifier = Modifier,
    line: String? = null,
    lineColor: Color = Color.Unspecified,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Column(modifier.fillMaxWidth().padding(bottom = MonoListRhythm.TitleToContent)) {
        if (line != null) {
            MonoText(
                text = line,
                style = typography.meta,
                color = if (lineColor == Color.Unspecified) colors.onSurfaceMuted else lineColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = spacing.sm),
            )
        }
        MonoText(
            text = title,
            style = monoHeadingStyle(),
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
