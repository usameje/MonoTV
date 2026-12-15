package tv.own.owntv.ui.shared.text

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Keeps the whole line height on the first and last lines, so Arabic descenders stay inside the box. */
private val UntrimmedLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * The text of MonoTV's new UI. It is [BasicText], not tv-material's `Text`, which draws through an
 * offscreen layer that cuts off Arabic letters.
 *
 * Each string takes its direction from its own content, and lines up with the layout around it.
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
    val align = when {
        textAlign != TextAlign.Unspecified -> textAlign
        LocalLayoutDirection.current == LayoutDirection.Rtl -> TextAlign.Right
        else -> TextAlign.Left
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = style.merge(
            TextStyle(
                color = color,
                textAlign = align,
                textDirection = TextDirection.Content,
                lineHeightStyle = UntrimmedLines,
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
