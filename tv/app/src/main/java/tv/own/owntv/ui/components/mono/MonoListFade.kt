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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** How tall a list's soft edge is. */
internal val LIST_FADE = 24.dp

/** The page colour comes in over this much scrolling, so the fade never switches on. */
private val FADE_IN = 16.dp

/** A focused card's border and growth, kept out of the fade. */
internal val FOCUS_ROOM = 6.dp

/** Left free beside a list, whose first and last cards stand at its very edge: more than a card grows there. */
private val SIDE_ROOM = 16.dp

/** The least of a next row that says what it is (its title and the top of its cards), and from where on all of it shows. */
private val PEEK_LEAST = 72.dp
internal val PEEK_ALL = 96.dp

/** How much of a grid's next row must show to be of use ([least]), and from where on all there is room for shows ([all]). */
internal class Peek(val least: Dp, val all: Dp)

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
 * From where on a next row shows, in a page of [rows] whose focused row comes to rest [lead] under the top of a
 * [viewport]: [least], or the part left of the last row then when that is not all of its title and card tops. A
 * page at rest shows nothing of such a row rather than its title alone, and it still opens step by step.
 */
internal fun peekFrom(rows: List<ClosedFloatingPointRange<Float>>, viewport: Float, lead: Float, least: Float, all: Float): Float {
    val last = rows.lastOrNull() ?: return least
    return rows.dropLast(1).map { viewport - lead - (last.start - it.start) }.filter { it > least && it < all }.maxOrNull() ?: least
}

/**
 * Soft edges of a card grid, one gradient over the whole grid at each end, never one per card. [color] is the
 * page behind it. [clearTop] adds the soft edge at the top, with that much room free of cards. [focused] is the
 * card with the focus. With a [peek] a next row shows a useful part or nothing ([rowsCut]).
 */
internal fun Modifier.softGridEdges(
    state: LazyGridState,
    color: Color,
    clearTop: Dp? = null,
    peek: Peek? = null,
    focused: () -> Int?,
): Modifier = drawWithCache {
    val fade = SoftEdge(color)
    onDrawWithContent {
        val info = state.layoutInfo
        val items = info.visibleItemsInfo
        val last = items.lastOrNull() ?: return@onDrawWithContent drawContent()
        val room = FOCUS_ROOM.toPx()
        val card = focused()?.let { at -> items.firstOrNull { it.index == at } }
        val cardTop = card?.let { (it.offset.y - info.viewportStartOffset).toFloat() }
        val cardEnd = card?.let { cardTop!! + it.size.height + room }
        val cut = if (peek == null) size.height else {
            val ends = listOf(items.first(), last).distinctBy { it.offset.y }
                .map { (it.offset.y - info.viewportStartOffset).toFloat().let { top -> top..top + it.size.height } }
            rowsCut(ends, size.height, peek.least.toPx(), peek.all.toPx()).coerceAtLeast(cardEnd ?: 0f).coerceAtMost(size.height)
        }
        endAt(cut) { this@onDrawWithContent.drawContent() }
        if (clearTop != null) {
            val scrolled = if (state.firstVisibleItemIndex > 0) Float.MAX_VALUE else state.firstVisibleItemScrollOffset.toFloat()
            fade.draw(this, topFade(clearTop.toPx(), LIST_FADE.toPx(), scrolled, FADE_IN.toPx(), cardTop?.minus(room)), SIDE_ROOM.toPx())
        }
        val left = if (last.index < info.totalItemsCount - 1) Float.MAX_VALUE else {
            (items.maxOf { it.offset.y + it.size.height } + info.afterContentPadding - info.viewportEndOffset).toFloat()
        }
        // Where the next row is left out, the rows above it end whole.
        val lastTop = (last.offset.y - info.viewportStartOffset).toFloat()
        val peeking = lastTop + last.size.height > size.height && cut > lastTop
        if (peek == null) fade.draw(this, bottomFade(size.height, LIST_FADE.toPx(), left, FADE_IN.toPx(), cardEnd), SIDE_ROOM.toPx())
        else if (peeking) fade.draw(this, bottomFade(cut, LIST_FADE.toPx(), left, FADE_IN.toPx(), maxOf(cardEnd ?: 0f, lastTop)), SIDE_ROOM.toPx())
    }
}

/**
 * The lower end of a page of rows above the hint bar's strip: a next row shows a useful part, softly faded out,
 * or nothing at all. The row with the focus stands at the top and is never touched. Only while [active]. [rest] is
 * the list's height once it stands still, when that is not its height now.
 */
internal fun Modifier.softRowsEnd(
    layout: () -> LazyListLayoutInfo,
    color: Color,
    rest: Dp = Dp.Unspecified,
    active: () -> Boolean,
): Modifier = drawWithCache {
    val fade = SoftEdge(color)
    onDrawWithContent {
        if (!active()) return@onDrawWithContent drawContent()
        val info = layout()
        val rows = info.visibleItemsInfo.map { (it.offset - info.viewportStartOffset).toFloat().let { top -> top..top + it.size } }
        val still = if (rest == Dp.Unspecified) size.height else rest.toPx()
        val all = PEEK_ALL.toPx()
        val from = peekFrom(rows, still, info.beforeContentPadding.toFloat(), PEEK_LEAST.toPx(), all)
        val cut = rowsCut(rows, size.height, from, from + all - PEEK_LEAST.toPx())
        endAt(cut) { this@onDrawWithContent.drawContent() }
        val peek = rows.lastOrNull()?.takeIf { rows.size > 1 && it.endInclusive > size.height } ?: return@onDrawWithContent
        if (cut > peek.start) fade.draw(this, bottomFade(cut, LIST_FADE.toPx(), left = 1f, fadeIn = 1f, focusedBottom = peek.start), SIDE_ROOM.toPx())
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

/**
 * Both ends of a row of cards that runs on to the side, in either reading direction. [focused] is the card with
 * the focus, and stays out of the fade with the room it grows into.
 */
internal fun Modifier.softRowEdges(state: LazyListState, color: Color, focused: () -> Int?): Modifier = drawWithCache {
    val fade = SoftEdge(color)
    onDrawWithContent {
        drawContent()
        val info = state.layoutInfo
        val at = focused()
        val card = info.visibleItemsInfo.firstOrNull { it.index == at }
        val from = card?.let { (it.offset - info.viewportStartOffset).toFloat() }
        val room = FOCUS_ROOM.toPx()
        val scrolled = if (state.firstVisibleItemIndex > 0) Float.MAX_VALUE else state.firstVisibleItemScrollOffset.toFloat()
        fade.drawSide(this, topFade(clear = 0f, LIST_FADE.toPx(), scrolled, FADE_IN.toPx(), from?.minus(room)))
        val left = info.visibleItemsInfo.lastOrNull()?.let { last ->
            if (last.index < info.totalItemsCount - 1) Float.MAX_VALUE
            else (last.offset + last.size + info.afterContentPadding - info.viewportEndOffset).toFloat()
        } ?: 0f
        fade.drawSide(this, bottomFade(size.width, LIST_FADE.toPx(), left, FADE_IN.toPx(), from?.let { it + card.size + room }))
    }
}

/** Draws nothing below [cut]; at the sides a focused card's border and growth stay whole. */
private inline fun DrawScope.endAt(cut: Float, draw: () -> Unit) {
    val side = SIDE_ROOM.toPx()
    clipRect(left = -side, right = size.width + side, bottom = cut) { draw() }
}

/** The gradient, made once and stretched to where it is wanted. */
private class SoftEdge(private val color: Color) {
    private val down = Brush.verticalGradient(listOf(color, color.copy(alpha = 0f)), startY = 0f, endY = 1f)
    private val along = Brush.horizontalGradient(listOf(color, color.copy(alpha = 0f)), startX = 0f, endX = 1f)

    /** The same on a row: [fade] is measured from the row's start, which is its right in a right-to-left layout. */
    fun drawSide(scope: DrawScope, fade: EdgeFade) = with(scope) {
        val width = fade.end - fade.edge
        if (fade.alpha <= 0f || width == 0f) return@with
        val rtl = layoutDirection == LayoutDirection.Rtl
        withTransform({
            translate(left = if (rtl) size.width - fade.edge else fade.edge)
            scale(if (rtl) -width else width, 1f, Offset.Zero)
        }) { drawRect(along, size = Size(1f, size.height), alpha = fade.alpha) }
    }

    /** [side] is how far past the list it goes on both sides, over what [endAt] lets stick out there. */
    fun draw(scope: DrawScope, fade: EdgeFade, side: Float = 0f) = with(scope) {
        if (fade.alpha <= 0f) return@with
        val width = size.width + side * 2
        val top = fade.end > fade.edge
        // What lies between the list's own edge and the soft part has the page colour alone.
        if (top && fade.edge > 0f) drawRect(color, Offset(-side, 0f), Size(width, fade.edge), alpha = fade.alpha)
        val height = fade.end - fade.edge
        if (height == 0f) return@with
        withTransform({
            translate(top = fade.edge)
            scale(1f, height, Offset.Zero)
        }) { drawRect(down, Offset(-side, 0f), Size(width, 1f), alpha = fade.alpha) }
    }
}
