package tv.own.owntv.ui.shared.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** The genres are not shortened below this while a badge that may go is still on the line. */
internal val FACTS_FLEXIBLE_MIN = 56.dp

/** What one child of [HeroFactsRow] is: the dot in front of an item, or the item itself. */
internal data class FactsSlot(
    /** The item's place on the line; its leading dot has the same one. */
    val item: Int,
    /** The one item that is shortened. */
    val flexible: Boolean = false,
    /** Taken off the line, last first, when shortening the flexible item is not enough. */
    val droppable: Boolean = false,
    /** The gap in front of this child. */
    val gap: Dp = 0.dp,
)

private class FactsSlotModifier(val slot: FactsSlot) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = slot
    override fun equals(other: Any?) = other is FactsSlotModifier && other.slot == slot
    override fun hashCode() = slot.hashCode()
}

internal fun Modifier.factsSlot(slot: FactsSlot): Modifier = this.then(FactsSlotModifier(slot))

/** One item's width on the line with its dot and gaps; for the flexible item only the dot and gaps. */
internal data class FactsWidth(val width: Int, val droppable: Boolean = false)

/** What fits: the flexible item's width, and which items stay. */
internal data class FactsFit(val flexible: Int, val kept: List<Boolean>)

/**
 * Fits [items] in [available] pixels. The flexible item gives way first, down to [flexibleMin]; then the
 * droppable items leave from the end; the flexible item takes back what that frees. Everything else always
 * stays, so only when even that is too long does the flexible item go under its minimum.
 */
internal fun fitFacts(items: List<FactsWidth>, flexibleNatural: Int, available: Int, flexibleMin: Int): FactsFit {
    val kept = MutableList(items.size) { true }
    fun room() = available - items.indices.filter { kept[it] }.sumOf { items[it].width }
    val least = minOf(flexibleNatural, flexibleMin)
    while (room() < least) {
        val last = items.indices.lastOrNull { kept[it] && items[it].droppable } ?: break
        kept[last] = false
    }
    return FactsFit(room().coerceIn(0, flexibleNatural), kept)
}

/**
 * A hero's facts line: its children in reading order, centred on one line at least [minHeight] tall, fitted
 * by [fitFacts], from the start edge in both directions. Every child carries a [factsSlot]. An item that does not fit is not placed, nor is its dot.
 */
@Composable
internal fun HeroFactsRow(minHeight: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        fun Measurable.slot() = parentData as FactsSlot
        val loose = Constraints()
        val fixed = arrayOfNulls<Placeable>(measurables.size)
        var flexible: Measurable? = null
        measurables.forEachIndexed { i, m -> if (m.slot().flexible) flexible = m else fixed[i] = m.measure(loose) }
        val count = (measurables.maxOfOrNull { it.slot().item } ?: -1) + 1
        val items = List(count) { item ->
            val mine = measurables.indices.filter { measurables[it].slot().item == item }
            FactsWidth(
                width = mine.sumOf { measurables[it].slot().gap.roundToPx() + (fixed[it]?.width ?: 0) },
                droppable = mine.any { measurables[it].slot().droppable },
            )
        }
        val natural = flexible?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val fit = fitFacts(items, natural, available, FACTS_FLEXIBLE_MIN.roundToPx())
        val placeables = measurables.mapIndexed { i, m -> fixed[i] ?: m.measure(Constraints(maxWidth = fit.flexible)) }
        val shown = measurables.indices.filter { fit.kept[measurables[it].slot().item] }
        val width = shown.sumOf { measurables[it].slot().gap.roundToPx() + placeables[it].width }
        val height = max(minHeight.roundToPx(), shown.maxOfOrNull { placeables[it].height } ?: 0)
        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
            var x = 0
            shown.forEach { i ->
                x += measurables[i].slot().gap.roundToPx()
                placeables[i].placeRelative(x, (height - placeables[i].height) / 2)
                x += placeables[i].width
            }
        }
    }
}
