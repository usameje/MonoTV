package tv.own.owntv.ui.shared.text

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Measured at this size, so whole pixels are thousandths of an em. */
private const val PROBE_PX = 1000f

/** What a word in letters as tall as capitals is centred by. */
private const val CAPITAL = "H"

/**
 * The label of a key with an icon before it, both on one centre line and centred together by what is drawn.
 *
 * [control] centres a line by its capitals. An Arabic word has none: one of low letters with a tail (مسح)
 * hangs around the baseline, one with a tall letter (حذف) stands on it, so no fixed shift fits both. Here the
 * text is placed by the middle of its ink ([inkMiddle]). [iconRoom] is the empty room inside the icon at each
 * side; it is not counted, so the drawn icon and the word are in the middle as one.
 */
@Composable
fun MonoKeyLabel(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    gap: Dp = 0.dp,
    iconRoom: Dp = 0.dp,
    icon: @Composable () -> Unit = {},
) {
    val typeface by LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal)
    val middle = remember(text, typeface) { inkMiddle(text, typeface as Typeface) }
    Layout(
        content = {
            Box { icon() }
            MonoText(
                text = text,
                style = style.control().copy(baselineShift = BaselineShift.None),
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val mark = measurables[0].measure(loose)
        val room = if (mark.width == 0) 0 else iconRoom.roundToPx()
        val before = if (mark.width == 0) 0 else mark.width - room + gap.roundToPx()
        val word = measurables[1].measure(
            if (loose.hasBoundedWidth) loose.copy(maxWidth = (loose.maxWidth - before).coerceAtLeast(0)) else loose,
        )
        val width = constraints.constrainWidth(before + word.width)
        val height = constraints.constrainHeight(maxOf(mark.height, word.height))
        val start = (width - before - word.width) / 2
        layout(width, height) {
            mark.placeRelative(start - room, (height - mark.height) / 2)
            val baseline = height / 2f + middle * style.fontSize.toPx()
            word.placeRelative(start + before, (baseline - word[FirstBaseline]).roundToInt())
        }
    }
}

/** How far over the baseline, in em, the middle of [text] is: of its ink in Arabic script, else of the capitals. */
private fun inkMiddle(text: String, typeface: Typeface): Float {
    val paint = Paint().apply { this.typeface = typeface; textSize = PROBE_PX }
    val measured = if (text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }) text else CAPITAL
    val ink = Rect().also { paint.getTextBounds(measured, 0, measured.length, it) }
    return -(ink.top + ink.bottom) / 2f / PROBE_PX
}
