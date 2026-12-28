package tv.own.owntv.features.customize

import tv.own.owntv.core.model.MediaType

internal val HIDDEN_SECTIONS = listOf(MediaType.LIVE, MediaType.MOVIE, MediaType.SERIES)

/** Something this profile hides: a [category] of [type], or one channel, film or series. */
data class HiddenRow(val type: MediaType, val key: String, val name: String, val category: Boolean) {
    /** A category and an item never share a line. */
    val line: String get() = listOf(if (category) CATEGORY else ITEM, type.name, key).joinToString(":")
}

/** What a section hides: its categories in their order, then the single items by name. */
internal fun hiddenRows(type: MediaType, categories: List<CustomizeCatRow>, items: Map<String, String>): List<HiddenRow> =
    categories.filter { it.hidden }.map { HiddenRow(type, it.key, it.displayName, category = true) } +
        items.map { (key, label) -> HiddenRow(type, key, label.ifBlank { key }, category = false) }.sortedBy { it.name.lowercase() }

private const val CATEGORY = "cat"
private const val ITEM = "item"
