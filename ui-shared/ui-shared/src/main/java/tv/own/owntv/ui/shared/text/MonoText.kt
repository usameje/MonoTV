package tv.own.owntv.ui.shared.text

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Keeps the whole line height on the first and last lines and puts the spare room under the baseline,
 * where Readex Pro's Arabic descenders need it: 0.47 em, against the font's own 0.25.
 */
private val DescenderRoom = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None)

private val ControlLineHeight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

/**
 * Readex Pro's capitals sit about 0.035 em under the middle of its trimmed line box. At TV sizes (13-14sp,
 * 2x) that is a pixel, and a pixel is what a label next to an icon shows. Compose rounds a smaller shift
 * away, so the lift is 0.08 em, measured in ControlCenteringTest.
 */
private val ControlBaselineShift = BaselineShift(0.08f)

/**
 * The style of a single-line control label (button, key, chip, tab): no font padding, and the line box
 * trimmed to the font's own ascent and descent with the line centred in it, so a label sits on the same
 * centre line as an icon beside it. [DescenderRoom] stays the default for running text.
 */
fun TextStyle.control(): TextStyle = merge(
    TextStyle(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = ControlLineHeight,
        baselineShift = ControlBaselineShift,
    ),
)

/**
 * The style of the text in a single-line input. A text field cuts at its line box, which Compose trims to the
 * font's own ascent and descent; Arabic tails reach lower. This box has the same room above and below the
 * letters, so they stay centred and nothing is cut (SingleLineInputTest).
 */
fun TextStyle.singleLineInput(): TextStyle = merge(
    TextStyle(
        lineHeight = 1.8.em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    ),
)

// Bidi isolate marks: what is between them keeps its own order inside the line.
private const val ISOLATE = '\u2068'
private const val RTL_ISOLATE = '\u2067'
private const val END_ISOLATE = '\u2069'

/**
 * [text] as one piece in its own direction. One made only of isolated parts, like a time range, has none: the
 * first-strong mark looks past them and would run it from left to right, so in a right-to-left layout ([rtl])
 * it is told to run with the page.
 */
private fun inOnePiece(text: String, rtl: Boolean): String =
    "${if (rtl && text.isOnlyIsolatedParts()) RTL_ISOLATE else ISOLATE}$text$END_ISOLATE"

/** There are isolated parts, and no letter outside of them. */
private fun String.isOnlyIsolatedParts(): Boolean {
    var depth = 0
    var parts = false
    for (c in this) when {
        c in '\u2066'..'\u2068' -> { depth++; parts = true }
        c == END_ISOLATE -> if (depth > 0) depth--
        depth == 0 && c.isLetter() -> return false
    }
    return parts
}

/**
 * The text of MonoTV's new UI. It is [BasicText], not tv-material's `Text`, which draws through an
 * offscreen layer that cuts off Arabic letters.
 *
 * It lines up with the layout: right in a right-to-left one, left otherwise, on every line and whatever
 * language it is in. The string itself still reads in its own direction. Do not force [TextAlign.Left] or
 * [TextAlign.Right]: Android cuts letters off a truncated line aligned against its paragraph's direction.
 *
 * Text ending in an ellipsis is not clipped: Arabic reaches below a tight line, and Compose would cut a
 * truncated block at its last line.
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
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    textDirection: TextDirection? = null,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    val unclipped = overflow == TextOverflow.Ellipsis
    val resolvedDirection = textDirection ?: if (rtl) TextDirection.Rtl else TextDirection.Ltr
    val merged = style.merge(
        TextStyle(
            color = color,
            textAlign = textAlign,
            textDirection = resolvedDirection,
            lineHeightStyle = style.lineHeightStyle ?: DescenderRoom,
        ),
    )
    BasicText(
        text = if (resolvedDirection == TextDirection.Content) text else inOnePiece(text, resolvedDirection == TextDirection.Rtl),
        // BasicText treats color as draw-only and skips onTextLayout when only color changes (e.g.
        // on D-pad focus), so pass merged.color/brush explicitly when painting the unclipped paragraph.
        modifier = if (!unclipped) {
            modifier
        } else {
            modifier.drawWithContent {
                val mp = laidOut?.multiParagraph ?: return@drawWithContent
                val brush = merged.brush
                if (brush != null) {
                    mp.paint(drawContext.canvas, brush, merged.alpha, merged.shadow, merged.textDecoration, merged.drawStyle)
                } else {
                    mp.paint(drawContext.canvas, merged.color, merged.shadow, merged.textDecoration, merged.drawStyle)
                }
            }
        },
        style = merged,
        onTextLayout = if (unclipped || onTextLayout != null) {
            { result ->
                if (unclipped) laidOut = result
                onTextLayout?.invoke(result)
            }
        } else {
            null
        },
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
