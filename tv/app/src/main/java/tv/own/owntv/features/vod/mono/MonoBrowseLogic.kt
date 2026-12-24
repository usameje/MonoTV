package tv.own.owntv.features.vod.mono

import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.details.titleRating
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.HeroLines
import tv.own.owntv.ui.components.mono.hintRoom
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.theme.MonoSpacing

/**
 * The loaded items behind the grid's visible indices. The grid's last layout can outlive the list it was
 * measured for (leaving Favorites by unfavouriting a title shrinks it), so indices at or past [itemCount] are dropped
 * instead of peeked, which would throw `IndexOutOfBoundsException`.
 */
internal fun <T : Any> visibleLoadedItems(indices: List<Int>, itemCount: Int, peek: (Int) -> T?): List<T> =
    indices.filter { it in 0 until itemCount }.mapNotNull(peek)

/** How many rows after the visible ones have their cached TMDB posters read, so scrolling shows no late swap. */
private const val POSTER_ROWS_AHEAD = 2

/**
 * The visible grid indices plus the [rows] rows of [columns] after the last one. The extra indices may be past
 * the loaded part: [visibleLoadedItems] peeks only what is loaded and never asks the pager for a page.
 */
internal fun indicesWithRowsAfter(visible: List<Int>, columns: Int, rows: Int = POSTER_ROWS_AHEAD): List<Int> {
    val last = visible.maxOrNull() ?: return emptyList()
    return visible + ((last + 1)..(last + columns.coerceAtLeast(1) * rows))
}

/** The most TMDB posters one list keeps in memory. */
private const val MAX_CACHED_POSTERS = 500

/**
 * [cache] as it stays before [keep]'s new entries are added: whole while it is small, else only the entries of
 * [keep] (the titles being read now), so that a title on screen never flips back to the provider's picture.
 */
internal fun trimmedPosters(cache: Map<Long, String>, keep: Set<Long>, max: Int = MAX_CACHED_POSTERS): Map<Long, String> =
    if (cache.size > max) cache.filterKeys { it in keep } else cache

/**
 * A title's poster on the Details page and its similar titles: in both modes that use TMDB ([MetadataMode.enrich])
 * TMDB's first, the provider's as the fallback; only [MetadataMode.PROVIDER] keeps the provider's first (TMDB's
 * still fills in when it has none). Only the poster follows this rule.
 */
internal fun detailsPoster(mode: MetadataMode, provider: String?, tmdb: String?): String? {
    val own = provider?.takeIf { it.isNotBlank() }
    val other = tmdb?.takeIf { it.isNotBlank() }
    return if (mode.enrich) other ?: own else own ?: other
}

/** The grid's columns and its card size, in dp. */
internal data class GridFit(val columns: Int, val cardWidth: Float) {
    /** The hub card's 2:3 shape. */
    val cardHeight: Float get() = cardWidth * CardSizes.gridPosterHeight.value / CardSizes.gridPosterWidth.value
}

/**
 * Cards that fill [available] (the width inside the start and end padding) edge to edge, [gap] apart:
 * the column count whose card comes closest to the [wanted] width, then the card width
 * (available − gaps) / columns, so no strip is left on the end side.
 */
internal fun gridFit(available: Float, wanted: Float, gap: Float): GridFit {
    val columns = ((available + gap) / (wanted + gap)).roundToInt().coerceAtLeast(1)
    return GridFit(columns, (available - gap * (columns - 1)) / columns)
}

/**
 * The grid column whose card centre is nearest [x] (a pill's centre), all in window pixels. The grid spans
 * [gridLeft] to [gridLeft] + [gridWidth], its [cardWidth] cards start [startPad] from its start edge, [gap] apart;
 * in RTL the first column is on the right.
 */
internal fun gridColumnUnder(x: Float, gridLeft: Float, gridWidth: Float, startPad: Float, cardWidth: Float, gap: Float, columns: Int, rtl: Boolean): Int {
    if (columns <= 1) return 0
    val fromStart = if (rtl) gridLeft + gridWidth - x else x - gridLeft
    val column = ((fromStart - startPad - cardWidth / 2f) / (cardWidth + gap)).roundToInt()
    return column.coerceIn(0, columns - 1)
}

/** The card in [column] of the first grid row on screen (the last card when that row is short), or null with no cards. */
internal fun cardBelowIndex(firstVisibleIndex: Int, column: Int, columns: Int, itemCount: Int): Int? {
    if (itemCount <= 0 || columns <= 0) return null
    val rowStart = firstVisibleIndex.coerceAtLeast(0) / columns * columns
    return (rowStart + column).coerceAtMost(itemCount - 1)
}

/**
 * What Level 2 puts under the hero text, in dp: the one pill row (as tall as its tallest pill, the
 * category pill with its count badge: a meta line with [MonoSpacing.xs] above and below, in [MonoSpacing.sm]
 * padding), [MonoSpacing.xl] to the cards, one row of [cardHeight] cards with the focused one's growth under
 * it, and the hint bar's strip ([hintRoom]) down to the screen's edge.
 */
internal fun gridBelowHeroDp(lines: HeroLines, cardHeight: Float): Float {
    val spacing = MonoSpacing()
    val pills = max(lines.button, lines.meta + 2 * spacing.xs.value) + 2 * spacing.sm.value
    val card = cardHeight * (1 + (CardSizes.FOCUS_SCALE - 1) / 2)
    return pills + spacing.xl.value + card + hintRoom(lines.meta)
}

/** The sort the grid runs with: a "See all" visit borrows one without saving it (the view model holds the borrowed one). */
internal fun effectiveSort(saved: SortMode, temporary: SortMode?): SortMode = temporary ?: saved

/** The borrowed sort of the hub row whose "See all" was opened; null keeps the saved one. */
internal fun seeAllSort(rowKey: String?): SortMode? = when (rowKey) {
    HUB_ROW_TOP_RATED -> SortMode.RATING
    HUB_ROW_RECENT -> SortMode.DATE_ADDED
    else -> null
}

/**
 * A card's score and where it came from: the effective rating under the source stored with it,
 * else the provider's own.
 */
internal fun monoCardRating(effectiveRatingX10: Int?, storedSource: String, rawRating: Double?): Pair<Double?, RatingSource> =
    titleRating(effectiveRatingX10, storedSource, localImdbRating = null, rawRating, tmdbRating = null, MetadataMode.PROVIDER)

/** Where focus goes back to after Details or the player, by where the title was opened from. */
internal fun detailsRestore(rowKey: String, inGrid: Boolean, id: Long, cardKey: Any, gridIndex: Int): MonoVodRestore = when {
    rowKey == "hero" -> MonoVodRestore.Hero
    inGrid -> MonoVodRestore.Grid(id, gridIndex)
    else -> MonoVodRestore.Hub(rowKey, cardKey)
}

/** A place in the grid's whole list; [loaded] when the title there is loaded, so that its card can take focus. */
internal data class GridPlace(val index: Int, val loaded: Boolean)

/**
 * Where [target] is now. A long list holds only a part in memory: [loadedIds], with [before] titles ahead of it
 * and [total] in all. When the title is not among them the place it had counts: with a title loaded there it is
 * gone, and that one is the nearest; with none it still has to be read. Null while the list is empty.
 */
internal fun gridPlace(target: MonoVodRestore.Grid, loadedIds: List<Long>, before: Int, total: Int): GridPlace? {
    if (total <= 0) return null
    val at = loadedIds.indexOf(target.cardId)
    if (at >= 0) return GridPlace(before + at, loaded = true)
    val near = target.index.coerceIn(0, total - 1)
    return GridPlace(near, loaded = near - before in loadedIds.indices)
}

/**
 * The hub/grid level of one tab and where focus returns. It lives in the view model, so it survives
 * the shell swapping the detached details window over the browse screen.
 */
internal class MonoBrowseNav {
    private val _level = MutableStateFlow<MonoBrowseLevel>(MonoBrowseLevel.Hub)
    val level: StateFlow<MonoBrowseLevel> = _level.asStateFlow()

    private val _restore = MutableStateFlow<MonoVodRestore?>(null)
    val restore: StateFlow<MonoVodRestore?> = _restore.asStateFlow()

    private var visits = 0

    fun setRestore(target: MonoVodRestore?) {
        _restore.value = target
    }

    fun open(key: LiveKey, rowKey: String, cardKey: Any) {
        _restore.value = MonoVodRestore.Hub(rowKey, cardKey)
        _level.value = MonoBrowseLevel.Grid(key, rowKey, cardKey, ++visits)
    }

    /** Another category picked inside the grid. */
    fun moveTo(key: LiveKey) {
        _restore.value = null
        val visit = ++visits
        _level.update { if (it is MonoBrowseLevel.Grid) it.copy(key = key, visit = visit) else it }
    }

    fun close() {
        val grid = _level.value as? MonoBrowseLevel.Grid ?: return
        _restore.value = MonoVodRestore.Hub(grid.returnRowKey ?: HUB_ROW_CATEGORIES, grid.returnCardKey)
        _level.value = MonoBrowseLevel.Hub
    }
}
