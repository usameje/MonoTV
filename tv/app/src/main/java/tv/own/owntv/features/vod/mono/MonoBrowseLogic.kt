package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.metadata.EffectiveRatingSource
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.shared.components.RatingSource

/**
 * The loaded items behind the grid's visible indices. The grid's last layout can outlive the list it was
 * measured for (leaving Favorites by unfavouriting a title shrinks it), so indices at or past [itemCount] are dropped
 * instead of peeked, which would throw `IndexOutOfBoundsException`.
 */
internal fun <T : Any> visibleLoadedItems(indices: List<Int>, itemCount: Int, peek: (Int) -> T?): List<T> =
    indices.filter { it in 0 until itemCount }.mapNotNull(peek)

/**
 * Height of the Level 2 focus info header: the title, the rating badge line (a facts line plus its 4dp), the
 * facts line and [overviewLines] full overview lines, with the gaps between them and a 6dp margin so no
 * glyph (Arabic dots and descenders) is ever cut. It depends on the type and the font scale, never on the title shown.
 */
internal fun focusInfoHeightDp(
    titleLine: Float,
    metaLine: Float,
    bodyLine: Float,
    overviewLines: Int,
    gaps: Float,
): Float {
    val overview = if (overviewLines > 0) overviewLines * bodyLine else 0f
    val usedGaps = if (overviewLines > 0) gaps else gaps - 12f.coerceAtMost(gaps)
    return titleLine + metaLine + 4f + metaLine + overview + usedGaps + 6f
}

/** Overview lines the focus info header shows: 2, then 1 on large fonts, none on the largest (the clip is the backstop). */
internal fun focusInfoOverviewLines(fontScale: Float): Int = when {
    fontScale <= 1.15f -> 2
    fontScale <= 1.5f -> 1
    else -> 0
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
internal fun monoCardRating(effectiveRatingX10: Int?, storedSource: String, rawRating: Double?): Pair<Double?, RatingSource> {
    val effective = monoValidRating(effectiveRatingX10, null)
        ?: return monoValidRating(null, rawRating) to RatingSource.PROVIDER
    val source = when (storedSource) {
        EffectiveRatingSource.IMDB.name -> RatingSource.IMDB
        EffectiveRatingSource.TMDB.name -> RatingSource.TMDB
        else -> RatingSource.PROVIDER
    }
    return effective to source
}

/** Where focus goes back to after Details or the player, by where the title was opened from. */
internal fun detailsRestore(rowKey: String, inGrid: Boolean, id: Long, cardKey: Any): MonoVodRestore = when {
    rowKey == "hero" -> MonoVodRestore.Hero
    inGrid -> MonoVodRestore.Grid(id)
    else -> MonoVodRestore.Hub(rowKey, cardKey)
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

    fun setRestore(target: MonoVodRestore?) {
        _restore.value = target
    }

    fun open(key: LiveKey, rowKey: String, cardKey: Any) {
        _restore.value = MonoVodRestore.Hub(rowKey, cardKey)
        _level.value = MonoBrowseLevel.Grid(key, rowKey, cardKey)
    }

    /** Another category picked inside the grid. */
    fun moveTo(key: LiveKey) {
        _restore.value = null
        _level.update { if (it is MonoBrowseLevel.Grid) it.copy(key = key) else it }
    }

    fun close() {
        val grid = _level.value as? MonoBrowseLevel.Grid ?: return
        _restore.value = MonoVodRestore.Hub(grid.returnRowKey ?: HUB_ROW_CATEGORIES, grid.returnCardKey)
        _level.value = MonoBrowseLevel.Hub
    }
}
