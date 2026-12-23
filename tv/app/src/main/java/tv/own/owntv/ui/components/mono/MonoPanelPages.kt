package tv.own.owntv.ui.components.mono

/** A hold-OK panel's first page never holds more rows than this, "More options" included. */
internal const val PANEL_FIRST_PAGE_ROWS = 5

/** The rows of a hold-OK panel: the first page and, behind "More options", the groups of the second one. */
internal data class PanelPages<T>(val first: List<T>, val more: List<List<T>> = emptyList()) {
    /** The first page ends in the "More options" row. */
    val hasMore: Boolean get() = more.isNotEmpty()

    fun <R> map(change: (T) -> R): PanelPages<R> = PanelPages(first.map(change), more.map { it.map(change) })
}

/**
 * Splits a panel's rows: [first] on the first page, [more] (groups, in order) on the second. What does not fit
 * into [PANEL_FIRST_PAGE_ROWS] leads the second page; a second page of a single row is none, that row stands
 * on the first page.
 */
internal fun <T> panelPages(first: List<T>, more: List<List<T>>): PanelPages<T> {
    val groups = more.filter { it.isNotEmpty() }
    val all = first + groups.flatten()
    if (groups.sumOf { it.size } <= 1 && all.size <= PANEL_FIRST_PAGE_ROWS) return PanelPages(all)
    val room = PANEL_FIRST_PAGE_ROWS - 1
    return PanelPages(first.take(room), listOf(first.drop(room)).filter { it.isNotEmpty() } + groups)
}

/** The page of a hold-OK panel on show and the row that has the focus on it (null: the "More options" row). */
internal data class PanelPlace(val onMore: Boolean, val focus: String?)

/** Where OK on "More options", Back, and opening the panel lead. */
internal object PanelSteps {
    /** The panel opens on its first row, or on [startKey], also when that is on the second page. */
    fun <T> open(pages: PanelPages<T>, startKey: String?, key: (T) -> String): PanelPlace {
        val inMore = startKey != null && pages.more.any { group -> group.any { key(it) == startKey } }
        return if (inMore) PanelPlace(onMore = true, startKey) else {
            PanelPlace(onMore = false, startKey?.takeIf { wanted -> pages.first.any { key(it) == wanted } } ?: pages.first.firstOrNull()?.let(key))
        }
    }

    /** OK on "More options": the second page, on its first row that works. */
    fun <T> more(pages: PanelPages<T>, key: (T) -> String, enabled: (T) -> Boolean = { true }): PanelPlace =
        PanelPlace(onMore = true, pages.more.flatten().let { rows -> rows.firstOrNull(enabled) ?: rows.firstOrNull() }?.let(key))

    /** Back: from the second page to "More options"; null closes the panel. */
    fun back(place: PanelPlace): PanelPlace? = if (place.onMore) PanelPlace(onMore = false, focus = null) else null
}
