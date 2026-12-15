package tv.own.owntv.ui.shared.text

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Keeps the whole line height on the first and last lines and puts the spare room under the baseline,
 * where Readex Pro's Arabic descenders need it: 0.47 em, against the font's own 0.25.
 */
private val DescenderRoom = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None)

/**
 * The text of MonoTV's new UI. It is [BasicText], not tv-material's `Text`, which draws through an
 * offscreen layer that cuts off Arabic letters.
 *
 * Each string takes its direction from its own content. To line a short string up with the layout around
 * it, let the parent place it (leave the text its own width). Do not force [TextAlign.Left] or
 * [TextAlign.Right]: Android cuts letters off a truncated line aligned against its own direction.
 */
@Composable
fun MonoText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MonoThemeTokens.typography.body,
    color: Color = MonoThemeTokens.colors.onBackground,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Visible,
    textAlign: TextAlign = TextAlign.Unspecified,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.merge(
            TextStyle(
                color = color,
                textAlign = textAlign,
                textDirection = TextDirection.Content,
                lineHeightStyle = DescenderRoom,
            ),
        ),
        maxLines = maxLines,
        minLines = minLines,
        overflow = overflow,
    )
}

@Preview
@Composable
private fun MonoTextPreview() {
    MonoTheme(MonoFormFactor.TV) {
        MonoText("مسلسل الحي القديم · The Old Quarter")
    }
}
