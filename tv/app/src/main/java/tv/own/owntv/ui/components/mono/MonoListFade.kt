package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How tall a list's soft edge is. */
internal val LIST_FADE = 24.dp

/** The page colour comes in over this much scrolling, so the fade never switches on. */
private val FADE_IN = 16.dp

/** A focused card's border and growth, kept out of the fade. */
internal val FOCUS_ROOM = 6.dp

/** The least of a next row that says what it is (its title and the top of its cards), and from where on all of it shows. */
private val PEEK_LEAST = 72.dp
private val PEEK_ALL = 96.dp

/** One soft edge: the page colour is full at [edge] and gone at [end], both from the list's top; [alpha] is its strength. */
internal data class EdgeFade(val edge: Float, val end: Float, val alpha: Float)

/**
 * Over the top of a list that is [scrolled] this far: nothing of it shows in the first [clear], and it comes in
 * softly over [fade]. A focused row ([focusedTop]) stays out of it.
 */
internal fun topFade(clear: Float, fade: Float, scrolled: Float, fadeIn: Float, focusedTop: Float?): EdgeFade {
    val end = (clear + fade).coerceAtMost(focusedTop ?: Float.MAX_VALUE).coerceAtLeast(0f)
    return EdgeFade(edge = clear.coerceAtMost(end), end = end, alpha = (scrolled / fadeIn).coerceIn(0f, 1f))
}

/** Over the bottom of a list [viewport] tall with [left] still to scroll. A focused row ([focusedBottom]) stays out of it. */
internal fun bottomFade(viewport: Float, fade: Float, left: Float, fadeIn: Float, focusedBottom: Float?): EdgeFade {
    val end = (viewport - fade).coerceAtLeast(focusedBottom ?: 0f).coerceAtMost(viewport)
    return EdgeFade(edge = viewport, end = end, alpha = (left / fadeIn).coerceIn(0f, 1f))
}

/**
 * Where a page of [rows] (their edges, top to bottom) stops being drawn in a [viewport]: at its end when the last
 * row fits or shows a useful part, else above that row. A row coming in opens from [least] to [all], never at once.
 */
internal fun rowsCut(rows: List<ClosedFloatingPointRange<Float>>, viewport: Float, least: Float, all: Float): Float {
    val last = rows.lastOrNull() ?: return viewport
    if (rows.size < 2 || last.endInclusive <= viewport) return viewport
    val shown = viewport - last.start
    return last.start + shown * ((shown - least) / (all - least)).coerceIn(0f, 1f)
}

/**
 * Soft edges of a card grid, one gradient over the whole grid at each end, never one per card. [color] is the
 * page behind it. [clearTop] adds the soft edge at the top, with that much room free of cards. [focused] is the
 * card with the focus.
 */
internal fun Modifier.softGridEdges(state: LazyGridState, color: Color, clearTop: Dp? = null, focused: () -> Int?): Modifier = drawWithCache {
    val fade = SoftEdge(color)
    onDrawWithContent {
        drawContent()
        val info = state.layoutInfo
        val items = info.visibleItemsInfo
        val last = items.lastOrNull() ?: return@onDrawWithContent
        val room = FOCUS_ROOM.toPx()
        val card = focused()?.let { at -> items.firstOrNull { it.index == at } }
        val cardTop = card?.let { (it.offset.y - info.viewportStartOffset).toFloat() }
        if (clearTop != null) {
            val scrolled = if (state.firstVisibleItemIndex > 0) Float.MAX_VALUE else state.firstVisibleItemScrollOffset.toFloat()
            fade.draw(this, topFade(clearTop.toPx(), LIST_FADE.toPx(), scrolled, FADE_IN.toPx(), cardTop?.minus(room)))
        }
        val left = if (last.index < info.totalItemsCount - 1) Float.MAX_VALUE else {
            (items.maxOf { it.offset.y + it.size.height } + info.afterContentPadding - info.viewportEndOffset).toFloat()
        }
        fade.draw(this, bottomFade(size.height, LIST_FADE.toPx(), left, FADE_IN.toPx(), card?.let { cardTop!! + it.size.height + room }))
    }
}

/**
 * The lower end of a page of rows above the hint bar's strip: a next row shows a useful part, softly faded out,
 * or nothing at all. The row with the focus stands at the top and is never touched. Only while [active].
 */
internal fun Modifier.softRowsEnd(layout: () -> LazyListLayoutInfo, color: Color, active: () -> Boolean): Modifier = drawWithCache {
    val fade = SoftEdge(color)
    onDrawWithContent {
        if (!active()) return@onDrawWithContent drawContent()
        val info = layout()
        val rows = info.visibleItemsInfo.map { (it.offset - info.viewportStartOffset).toFloat().let { top -> top..top + it.size } }
        val cut = rowsCut(rows, size.height, PEEK_LEAST.toPx(), PEEK_ALL.toPx())
        clipRect(bottom = cut) { this@onDrawWithContent.drawContent() }
        val peek = rows.lastOrNull()?.takeIf { rows.size > 1 && it.endInclusive > size.height } ?: return@onDrawWithContent
        if (cut > peek.start) fade.draw(this, bottomFade(cut, LIST_FADE.toPx(), left = 1f, fadeIn = 1f, focusedBottom = peek.start))
    }
}

/** The lower end of a list of rows: what shows of the next one under [whole], the end of the last whole row, goes softly. */
internal fun Modifier.softListFoot(state: LazyListState, color: Color, whole: () -> Float): Modifier = drawWithCache {
    val fade = SoftEdge(color)
    onDrawWithContent {
        drawContent()
        val left = if (state.canScrollForward) Float.MAX_VALUE else 0f
        fade.draw(this, bottomFade(size.height, LIST_FADE.toPx(), left, FADE_IN.toPx(), focusedBottom = whole()))
    }
}

/** The gradient, made once and stretched to where it is wanted. */
private class SoftEdge(private val color: Color) {
    private val down = Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), startY = 0f, endY = 1f)

    fun draw(scope: DrawScope, fade: EdgeFade) = with(scope) {
        if (fade.alpha <= 0f) return@with
        val top = fade.end > fade.edge
        // What lies between the list's own edge and the soft part has the page colour alone.
        if (top && fade.edge > 0f) drawRect(color, size = Size(size.width, fade.edge), alpha = fade.alpha)
        val height = fade.end - fade.edge
        if (height == 0f) return@with
        withTransform({
            translate(top = fade.edge)
            scale(1f, height, Offset.Zero)
        }) { drawRect(down, size = Size(size.width, 1f), alpha = fade.alpha) }
    }
}
