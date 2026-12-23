package tv.own.owntv.core.live

/** A category in a list: its [name], and a [detail] shown as a badge beside it. */
data class CategoryLabel(val name: String, val detail: String? = null)

/** What [CategoryLabels] needs of a category. [playlist] is null while only one playlist is active. */
data class CategoryNameSource(val shown: String, val typedByUser: Boolean, val playlist: String?)

/**
 * Names for a category list. A name is cleaned as everywhere ([LiveNames]), and what stood in front of it
 * ([LiveName.front]) is always its detail. Where names still meet, the detail also gets what differs: the other
 * tags, else the playlist, else both, else a number in the list. One of them may be left without. A name the
 * user typed stays exactly as typed and has no detail. Rows are never merged.
 */
object CategoryLabels {

    /** [read] is the page's own cleaning: Movies and Series have another one than Live. */
    fun of(categories: List<CategoryNameSource>, read: (String) -> LiveName = LiveNames::read): List<CategoryLabel> {
        val names = categories.map { if (it.typedByUser) LiveName(it.shown, emptyList(), emptyList(), 0) else read(it.shown) }
        val details = names.mapTo(mutableListOf()) { it.front.joinToString(" ").ifEmpty { null } }
        for (same in names.indices.groupBy { names[it].name.trim().lowercase().replace(SPACES, " ") }.values) {
            if (same.size < 2) continue
            val found = detailsOf(same.map { names[it] }, same.map { categories[it].playlist })
            same.forEachIndexed { i, index -> details[index] = found[i] }
        }
        return names.mapIndexed { i, name -> CategoryLabel(name.name, details[i].takeUnless { categories[i].typedByUser }) }
    }

    private fun detailsOf(names: List<LiveName>, playlists: List<String?>): List<String?> {
        val fronts = names.map { it.front.joinToString(" ").ifEmpty { null } }
        val inAll = names.map { it.tags.toSet() }.reduce(Set<String>::intersect)
        val tagged = names.map { (it.front + (it.tags - inAll - it.front.toSet())).joinToString(" ").ifEmpty { null } }
        val telling = listOf(fronts, tagged, joined(fronts, playlists), joined(tagged, playlists))
        return telling.firstOrNull { it.toSet().size == it.size } ?: numbered(tagged)
    }

    private fun joined(first: List<String?>, second: List<String?>): List<String?> =
        first.zip(second) { a, b -> listOfNotNull(a, b).distinctBy(String::lowercase).joinToString(" · ").ifEmpty { null } }

    /** [details], those that still read the same with their number in the list. */
    private fun numbered(details: List<String?>): List<String?> = details.mapIndexed { i, detail ->
        if (details.count { it == detail } == 1) detail
        else listOfNotNull(detail, "(${details.take(i + 1).count { it == detail }})").joinToString(" ")
    }

    private val SPACES = Regex("""\s+""")
}
