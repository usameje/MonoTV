package tv.own.owntv.features.customize

import tv.own.owntv.core.customize.CategoryMove
import tv.own.owntv.core.customize.CustomizedCategory
import tv.own.owntv.core.customize.MoveKind
import tv.own.owntv.core.customize.placePinned

/**
 * Every category of a section in its saved order. The shown ones stand exactly as the browse screens have them, whose
 * [positions] count no hidden category; the hidden ones stand between them, near their place in the playlist.
 */
internal fun customizeOrder(entries: List<CustomizeCatRow>, positions: Map<String, Int>, alphabetical: Boolean): List<CustomizeCatRow> {
    val sorted = if (alphabetical) entries.sortedBy { it.displayName.lowercase() } else entries
    fun List<CustomizeCatRow>.withPinned(pinned: List<CustomizeCatRow>) = placePinned(this, pinned.map { it to positions.getValue(it.key) })
    val (visible, hidden) = sorted.partition { !it.hidden }
    val (pinned, rest) = visible.partition { it.key in positions }
    val (hiddenPinned, hiddenRest) = hidden.partition { it.key in positions }
    val natural = (sorted - hiddenPinned.toSet()).withIndex().filter { it.value in hiddenRest.toSet() }.map { it.value to it.index }
    return placePinned(rest.withPinned(pinned), natural).withPinned(hiddenPinned)
}

/** [stored] as the browse screens show it, favourites first, without the rows [filter] leaves out. */
internal fun customizeRows(stored: List<CustomizeCatRow>, filter: CustomizeVisibilityFilter): List<CustomizeCatRow> =
    stored.filter { filter.accepts(it.hidden) }.sortedByDescending { it.favourite }

/** What a move saves: the [order] its places are counted in, the categories [carried], and those whose place it leaves alone. */
internal class CustomizeMove(val order: List<String>, val carried: Set<String>, val untouched: Set<String> = emptySet())

/**
 * The rows from [lo] to [hi] of [customizeRows] moved [kind]-ward, or null when none can move. Shown categories move past
 * the shown ones alone, as on the browse screens. Hidden ones are moved only by themselves, and change no shown one's place.
 */
internal fun customizeMove(stored: List<CustomizeCatRow>, filter: CustomizeVisibilityFilter, lo: Int, hi: Int, kind: MoveKind): CustomizeMove? {
    val rows = customizeRows(stored, filter)
    if (lo !in rows.indices || hi !in lo..rows.lastIndex) return null
    val block = rows.subList(lo, hi + 1)
    val onlyHidden = block.all { it.hidden }
    val movable = if (onlyHidden) rows else rows.filter { !it.hidden }
    val within = if (onlyHidden) stored else stored.filter { !it.hidden }
    val first = movable.indexOf(block.first { onlyHidden || !it.hidden })
    val last = movable.indexOf(block.last { onlyHidden || !it.hidden })
    val move = CategoryMove(
        rows = movable.map { CustomizedCategory(key = it.key, displayName = it.displayName, favourite = it.favourite) },
        activeIndex = first,
        targetKey = movable[first].key,
        inOrder = within.map { it.key },
    ).blockMoved(first, last, kind) ?: return null
    val untouched = if (onlyHidden) stored.filter { !it.hidden }.map { it.key }.toSet() else emptySet()
    return CustomizeMove(move.keys, move.carried, untouched)
}
