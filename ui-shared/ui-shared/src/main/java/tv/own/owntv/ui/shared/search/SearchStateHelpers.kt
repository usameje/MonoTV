package tv.own.owntv.ui.shared.search

import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.formatCount
import tv.own.owntv.ui.shared.format.westernDigits

/** Result sections in fixed Mono Search display order. */
enum class SearchSectionKind {
    SERIES,
    MOVIES,
    CHANNELS,
    PROGRAMMES,
}

/** Counts per result group returned for the current search query or curated list. */
data class SearchSectionCounts(
    val channels: Int = 0,
    val movies: Int = 0,
    val series: Int = 0,
    val programmes: Int = 0,
) {
    val total: Int get() = channels + movies + series + programmes
    val isEmpty: Boolean get() = total == 0

    fun countOf(kind: SearchSectionKind): Int = when (kind) {
        SearchSectionKind.CHANNELS -> channels
        SearchSectionKind.MOVIES -> movies
        SearchSectionKind.SERIES -> series
        SearchSectionKind.PROGRAMMES -> programmes
    }
}

/** Non-empty sections to show in fixed order for the active [selected] filter set (empty = all). */
fun visibleSearchSections(
    counts: SearchSectionCounts,
    selected: Set<SearchSectionKind>,
): List<SearchSectionKind> = SearchSectionKind.entries.filter { kind ->
    counts.countOf(kind) > 0 && (selected.isEmpty() || kind in selected)
}

/** Toggles [target] in or out of the active search filter set. */
fun toggleSearchFilter(
    selected: Set<SearchSectionKind>,
    target: SearchSectionKind,
): Set<SearchSectionKind> = if (target in selected) selected - target else selected + target

/** Bundle-safe, stable key shared across result rows and focus restoration. */
fun searchResultKey(kind: SearchSectionKind, id: Long, secondaryId: Long = 0L): String = when (kind) {
    SearchSectionKind.CHANNELS -> "c$id"
    SearchSectionKind.MOVIES -> "m$id"
    SearchSectionKind.SERIES -> "s$id"
    SearchSectionKind.PROGRAMMES -> "p$id-$secondaryId"
}

/** Parses the section from a [searchResultKey] value, or returns null when unrecognized. */
fun sectionOfResultKey(key: String?): SearchSectionKind? = when {
    key.isNullOrEmpty() -> null
    key.startsWith('c') -> SearchSectionKind.CHANNELS
    key.startsWith('m') -> SearchSectionKind.MOVIES
    key.startsWith('s') -> SearchSectionKind.SERIES
    key.startsWith('p') -> SearchSectionKind.PROGRAMMES
    else -> null
}

/** Grouped rows cap at [rowCap] items and show a trailing "See all" card when more exist. */
fun shouldShowSeeAll(
    totalCount: Int,
    singleFilterActive: Boolean,
    rowCap: Int = 20,
): Boolean = !singleFilterActive && totalCount > rowCap

/** Formats a result or filter count with Western digits in every locale. */
fun formatSearchCount(count: Int): String = formatCount(count).westernDigits()

/** Live programme progress in `[0, 1]`, or null when outside `[startMs, stopMs]` or invalid. */
fun computeProgrammeProgress(nowMs: Long, startMs: Long, stopMs: Long): Float? {
    if (stopMs <= startMs || nowMs < startMs || nowMs > stopMs) return null
    return ((nowMs - startMs).toFloat() / (stopMs - startMs)).coerceIn(0f, 1f)
}

/** Column count for a single-kind Search grid within [availableWidthDp]. */
fun gridColumnsForWidth(
    availableWidthDp: Float,
    cardWidthDp: Float,
    gapDp: Float,
    minColumns: Int = 1,
): Int {
    if (availableWidthDp <= 0f || cardWidthDp <= 0f) return minColumns
    val step = cardWidthDp + gapDp.coerceAtLeast(0f)
    return ((availableWidthDp + gapDp.coerceAtLeast(0f)) / step).toInt().coerceAtLeast(minColumns)
}

/**
 * Resolves the clean display title for a movie or series search card, stripping raw provider prefixes
 * like `AR-SHAM:` or `|EN|` while keeping legitimate titles such as `NCIS: Los Angeles`.
 */
fun cleanSearchVodTitle(
    tmdbTitle: String?,
    cleanedProviderTitle: String?,
    rawName: String,
    tmdbWins: Boolean,
): String = resolveDetailsTitle(tmdbTitle, cleanedProviderTitle, rawName, tmdbWins)
