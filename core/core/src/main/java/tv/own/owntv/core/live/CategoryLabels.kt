package tv.own.owntv.core.live

/** A category in a list: its [name], and a [detail] shown after it when another one has the same name. */
data class CategoryLabel(val name: String, val detail: String? = null)

/** What [CategoryLabels] needs of a category. [playlist] is null while only one playlist is active. */
data class CategoryNameSource(val shown: String, val typedByUser: Boolean, val playlist: String?)

/**
 * Names for a category list in which no two rows read the same. A name is cleaned as everywhere
 * ([LiveNames]), or left exactly as the user typed it. Where names meet, each keeps its name and gets a
 * detail holding only what differs: country and tags, else the playlist, else both, else a number in the
 * list. One of them may be left without. Rows are never merged.
 */
object CategoryLabels {

    fun of(categories: List<CategoryNameSource>): List<CategoryLabel> {
        val names = categories.map { if (it.typedByUser) LiveName(it.shown, emptyList(), emptyList(), 0) else LiveNames.read(it.shown) }
        return of(names, categories.map { it.playlist })
    }

    /** The same for names already read; [playlists] has one entry for each of them. */
    fun of(names: List<LiveName>, playlists: List<String?>): List<CategoryLabel> {
        val details = arrayOfNulls<String>(names.size)
        for (same in names.indices.groupBy { names[it].name.trim().lowercase().replace(SPACES, " ") }.values) {
            if (same.size < 2) continue
            val found = detailsOf(same.map { names[it] }, same.map { playlists[it] })
            same.forEachIndexed { i, index -> details[index] = found[i] }
        }
        return names.mapIndexed { i, name -> CategoryLabel(name.name, details[i]) }
    }

    private fun detailsOf(names: List<LiveName>, playlists: List<String?>): List<String?> {
        val countries = names.map { it.countries.joinToString(" ").ifEmpty { null } }
        val inAll = names.map { it.tags.toSet() }.reduce(Set<String>::intersect)
        val tags = names.map { (it.tags - inAll).joinToString(" ").ifEmpty { null } }
        val removed = joined(countries.takeIf { it.toSet().size > 1 }, tags, " ")
        val telling = listOf(countries, tags, removed, playlists, joined(removed, playlists, " · "))
        return telling.firstOrNull { it.toSet().size == it.size } ?: numbered(removed)
    }

    private fun joined(first: List<String?>?, second: List<String?>, separator: String): List<String?> =
        if (first == null) second
        else first.zip(second) { a, b -> listOfNotNull(a, b).joinToString(separator).ifEmpty { null } }

    /** [details], those that still read the same with their number in the list. */
    private fun numbered(details: List<String?>): List<String?> = details.mapIndexed { i, detail ->
        if (details.count { it == detail } == 1) detail
        else listOfNotNull(detail, "(${details.take(i + 1).count { it == detail }})").joinToString(" ")
    }

    private val SPACES = Regex("""\s+""")
}
