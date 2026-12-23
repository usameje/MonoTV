package tv.own.owntv.ui.components.mono

/** No page of a hold-OK panel holds more rows than this, "More options" included. */
internal const val PANEL_PAGE_ROWS = 5

/** The rows of a hold-OK panel: the first page and, behind "More options", the groups of the second one. */
internal data class PanelPages<T>(val first: List<T>, val more: List<List<T>> = emptyList()) {
    /** The first page ends in the "More options" row. */
    val hasMore: Boolean get() = more.isNotEmpty()

    fun <R> map(change: (T) -> R): PanelPages<R> = PanelPages(first.map(change), more.map { it.map(change) })
}

/** One row of the rules: [row] itself, or, with [parts], a row that opens them as a short panel in the same place. */
internal data class PanelRow<T>(val row: T, val parts: List<T> = emptyList())

/** The [parts] that apply joined under [row]: none, no row; one, that one directly. */
internal fun <T> joined(row: T, parts: List<T>): PanelRow<T>? = when (parts.size) {
    0 -> null
    1 -> PanelRow(parts.single())
    else -> PanelRow(row, parts)
}

/** Everything the pages can show, the joined rows' parts too. */
internal fun <T> PanelPages<PanelRow<T>>.all(): List<T> = (first + more.flatten()).flatMap { listOf(it.row) + it.parts }

/** The pages with the [actions] of their rows. */
internal fun <T> PanelPages<PanelRow<T>>.withActions(actions: Map<T, PanelAction>): PanelPages<PanelAction> =
    map { entry -> actions.getValue(entry.row).copy(parts = entry.parts.map(actions::getValue)) }

/**
 * Splits a panel's rows: [first] on the first page, [more] (groups, in order) on the second. What does not fit
 * into [PANEL_PAGE_ROWS] leads the second page; a second page of a single row is none, that row stands
 * on the first page.
 */
internal fun <T> panelPages(first: List<T>, more: List<List<T>>): PanelPages<T> {
    val groups = more.filter { it.isNotEmpty() }
    val all = first + groups.flatten()
    if (groups.sumOf { it.size } <= 1 && all.size <= PANEL_PAGE_ROWS) return PanelPages(all)
    val room = PANEL_PAGE_ROWS - 1
    return PanelPages(first.take(room), listOf(first.drop(room)).filter { it.isNotEmpty() } + groups)
}

/**
 * The page of a hold-OK panel on show and the row that has the focus on it (null: the "More options" row).
 * [joined] is the row whose parts are on show instead of the page.
 */
internal data class PanelPlace(val onMore: Boolean, val focus: String?, val joined: String? = null)

/** Where OK on "More options" and on a joined row, Back, and opening the panel lead. */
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

    /** OK on the joined row [row]: its [parts], on the first one. */
    fun join(place: PanelPlace, row: String, parts: List<String>): PanelPlace = place.copy(focus = parts.firstOrNull(), joined = row)

    /** Back: from a joined row's parts to that row, from the second page to "More options"; null closes the panel. */
    fun back(place: PanelPlace): PanelPlace? = when {
        place.joined != null -> place.copy(focus = place.joined, joined = null)
        place.onMore -> PanelPlace(onMore = false, focus = null)
        else -> null
    }

    /** The row to focus among the [rows] on show: the wanted one, else "More options" (null) when it is there, else the first. */
    fun focusOf(wanted: String?, rows: List<String>, hasMoreRow: Boolean): String? =
        wanted?.takeIf { it in rows } ?: if (hasMoreRow) null else rows.firstOrNull()
}
