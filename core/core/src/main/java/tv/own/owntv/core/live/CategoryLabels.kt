package tv.own.owntv.core.live

/** A category in a list: its [name], and a [detail] shown after it when another one has the same name. */
data class CategoryLabel(val name: String, val detail: String? = null)

/** What [CategoryLabels] needs of a category. [playlist] is null while only one playlist is active. */
data class CategoryNameSource(val shown: String, val typedByUser: Boolean, val playlist: String?)

/**
 * Names for a category list in which no two rows read the same. A name is cleaned as everywhere, or left
 * exactly as the user typed it; where names meet, each keeps its name and gets a detail: what the cleaning
 * took off, else the playlist, else both, else its number in the list. Rows are never merged.
 */
object CategoryLabels {

    fun of(categories: List<CategoryNameSource>): List<CategoryLabel> {
        val parsed = categories.map { if (it.typedByUser) ProviderName(it.shown, emptyList(), null) else ProviderTags.parse(it.shown) }
        val details = arrayOfNulls<String>(categories.size)
        for (same in categories.indices.groupBy { parsed[it].name.trim().lowercase().replace(SPACES, " ") }.values) {
            if (same.size < 2) continue
            same.forEachIndexed { number, index -> details[index] = "(${number + 1})" }
            fun country(i: Int) = parsed[i].country
            fun removed(i: Int) = (listOfNotNull(parsed[i].country) + parsed[i].tags).joinToString(" ").ifEmpty { null }
            fun playlist(i: Int) = categories[i].playlist
            fun both(i: Int) = listOfNotNull(removed(i), playlist(i)).joinToString(" · ").ifEmpty { null }
            val telling = listOf(::country, ::removed, ::playlist, ::both).firstOrNull { detail ->
                same.map(detail).let { it.toSet().size == it.size }
            } ?: continue
            same.forEach { details[it] = telling(it) }
        }
        return parsed.mapIndexed { i, name -> CategoryLabel(name.name, details[i]) }
    }

    private val SPACES = Regex("""\s+""")
}
