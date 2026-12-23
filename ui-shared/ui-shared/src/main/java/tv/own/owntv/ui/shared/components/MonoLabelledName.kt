package tv.own.owntv.ui.shared.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt
import tv.own.owntv.ui.shared.text.MonoText

private val LABEL_GAP = 8.dp

/**
 * A name with its [label] as one [MonoTechBadge] right after the name's last line, in the interface's reading
 * direction: on the left of the name in Arabic. The badge is never cut. Its room is taken off every line of the
 * name, which wraps to [maxLines] and is cut after that. A label too long to share a line stands under the name.
 */
@Composable
fun MonoLabelledName(text: String, label: String?, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = 2) {
    // Set while the text is measured, read right after it in the same pass.
    val lines = remember { arrayOfNulls<TextLayoutResult>(1) }
    Layout(
        modifier = modifier,
        content = {
            MonoText(text, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { lines[0] = it })
            if (!label.isNullOrBlank()) MonoTechBadge(label)
        },
    ) { measurables, constraints ->
        val room = constraints.maxWidth
        val loose = Constraints(maxWidth = room)
        val gap = LABEL_GAP.roundToPx()
        val badge = measurables.getOrNull(1)?.measure(loose)
        val beside = badge != null && (room == Constraints.Infinity || badge.width + gap <= room / 2)
        val name = measurables[0].measure(if (beside && room != Constraints.Infinity) Constraints(maxWidth = room - badge.width - gap) else loose)
        val shown = lines[0]
        val last = (shown?.lineCount ?: 1) - 1
        val lineEnd = when {
            shown == null -> name.width
            layoutDirection == LayoutDirection.Rtl -> ceil(name.width - shown.getLineLeft(last)).toInt()
            else -> ceil(shown.getLineRight(last)).toInt()
        }.coerceIn(0, name.width)
        val badgeX = if (beside) lineEnd + gap else 0
        val badgeY = when {
            badge == null -> 0
            !beside || shown == null -> name.height + gap / 2
            else -> ((shown.getLineTop(last) + shown.getLineBottom(last)) / 2f - badge.height / 2f).roundToInt()
        }
        // A badge is a little taller than its line: what stands out over a single line moves the name down.
        val down = (-badgeY).coerceAtLeast(0)
        val width = maxOf(name.width, badge?.let { badgeX + it.width } ?: 0).coerceIn(constraints.minWidth, room)
        val height = maxOf(name.height, badge?.let { badgeY + it.height } ?: 0) + down
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            name.placeRelative(0, down)
            badge?.placeRelative(badgeX, badgeY + down)
        }
    }
}
