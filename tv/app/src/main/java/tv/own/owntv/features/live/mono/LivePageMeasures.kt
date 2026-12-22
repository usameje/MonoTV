package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Immutable
import kotlin.math.floor

/** Where the pills begin, as a share of the page: the same in both views. */
internal const val TOP_PILLS = 0.35f

/** The hero's fixed heights in dp, from its top: the name, what is on, the bar, then the description. */
internal object LiveHeroMeasures {
    const val NAME = 40f
    const val UNDER_NAME = 4f
    const val AROUND_BAR = 6f
    const val BAR = 4f
    const val MOST_ABOUT = 2

    /**
     * How many description lines fit in [room] under the name and the programme, at a [line] height. They go
     * first when room is short.
     */
    fun aboutLines(room: Float, line: Float): Int {
        val fixed = NAME + UNDER_NAME + line + AROUND_BAR + BAR + AROUND_BAR
        return floor((room - fixed) / line).toInt().coerceIn(0, MOST_ABOUT)
    }
}

/**
 * How the card rows stand in a grid [room] tall: a row takes [row] and has [gap] after it, the first begins [top]
 * down, and a focused card grows by [growth]. All in one unit.
 */
@Immutable
internal data class CardRows(val room: Float, val row: Float, val gap: Float, val top: Float, val growth: Float) {
    private val step = row + gap

    /** How many whole rows stand on screen, the growth of the last one included. */
    val whole: Int = floor((room - top - growth + gap) / step).toInt().coerceAtLeast(1)

    /** The lowest place a focused row keeps; a part of the next row always lies under it, ready for the next key. */
    private val lowest: Float = top + (floor((room - top - 1f) / step).toInt().coerceIn(1, whole) - 1) * step

    /** The room under the list's end, so that its end too begins with a whole row. */
    val foot: Float = (room - top - whole * step + gap).coerceAtLeast(growth)

    /** How far the grid scrolls for a focused card at [offset]: only so far that the rows on screen are whole. */
    fun scrollFor(offset: Float): Float = when {
        offset < top -> offset - top
        offset > lowest -> offset - lowest
        else -> 0f
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal class CardRowsScrollSpec(private val rows: CardRows) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = rows.scrollFor(offset)
}

/**
 * The page colour over the preview, as places and strengths: [SIDE] from the start edge, [DOWN] from the top. The
 * two add up where the text stands; the end side of the hero stays open for the picture.
 */
internal object LiveScrim {
    val SIDE = listOf(0f to 0.92f, 0.44f to 0.82f, 0.60f to 0.55f, 0.78f to 0f)
    val DOWN = listOf(0f to 0.72f, 0.12f to 0.20f, 0.24f to 0.30f, TOP_PILLS to 0.90f, 0.43f to 0.97f, 0.50f to 1f, 1f to 1f)
}
