package tv.own.owntv.features.live

import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/**
 * Whether the list for [key] shows its headings: only in the provider's order, where they stand before what
 * they name. Any other list leaves them out.
 */
internal fun showsHeadings(key: LiveKey, query: String, sort: SortMode): Boolean =
    query.isBlank() && sort == SortMode.PLAYLIST && (key is LiveKey.Folder || key == LiveKey.All)

/**
 * The entries the list for [key] must leave out because they are headings it does not show. A category whose
 * own [name] is the heading's text does not say it twice.
 */
internal fun headingsLeftOut(headings: Map<Long, ChannelHeading>, key: LiveKey, query: String, sort: SortMode, name: String? = null): Set<Long> = when {
    showsHeadings(key, query, sort) ->
        if (key !is LiveKey.Folder || name == null) emptySet()
        else headings.filterValues { it.categoryId == key.id && it.repeats(name) }.keys
    key is LiveKey.Folder -> headings.filterValues { it.categoryId == key.id }.keys
    else -> headings.keys
}

/** The heading keeps the provider's whole text and the category's name is cleaned, so either form counts. */
private fun ChannelHeading.repeats(name: String): Boolean = title.saysTheSameAs(name) || LiveNames.read(title).name.saysTheSameAs(name)

/** Equal letters and digits, whatever stands between them and however they are written. */
private fun String.saysTheSameAs(other: String): Boolean {
    fun letters(text: String) = text.filter(Char::isLetterOrDigit).lowercase()
    return letters(this).let { it.isNotEmpty() && it == letters(other) }
}

/** The channel counts without the headings among them; those in [hiddenCategories] are not in All's count. */
internal fun Map<LiveKey, Int>.withoutHeadings(headings: Map<Long, ChannelHeading>, hiddenCategories: Set<Long>): Map<LiveKey, Int> {
    if (headings.isEmpty()) return this
    val perCategory = headings.values.groupingBy { it.categoryId }.eachCount()
    val inAll = perCategory.filterKeys { it !in hiddenCategories }.values.sum()
    return mapValues { (key, count) ->
        when (key) {
            is LiveKey.Folder -> count - (perCategory[key.id] ?: 0)
            LiveKey.All -> count - inAll
            else -> count
        }.coerceAtLeast(0)
    }
}

/**
 * The row focus lands on when it is sent to [index]: that one, or past headings the next channel in
 * [direction] (1 down, -1 up). Null when there is none that way.
 */
internal fun channelRowFrom(index: Int, direction: Int, count: Int, isHeading: (Int) -> Boolean): Int? {
    var row = index
    while (row in 0 until count) {
        if (!isHeading(row)) return row
        row += direction
    }
    return null
}

/** [channelRowFrom] for a jump: the nearest channel at or after [index], else the nearest before it. */
internal fun nearestChannelRow(index: Int, count: Int, isHeading: (Int) -> Boolean): Int? =
    if (count <= 0) null
    else index.coerceIn(0, count - 1).let { channelRowFrom(it, 1, count, isHeading) ?: channelRowFrom(it, -1, count, isHeading) }
