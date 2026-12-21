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
 * measured for (a switch to Favorites or History shrinks it), so indices at or past [itemCount] are dropped
 * instead of peeked, which would throw `IndexOutOfBoundsException`.
 */
internal fun <T : Any> visibleLoadedItems(indices: List<Int>, itemCount: Int, peek: (Int) -> T?): List<T> =
    indices.filter { it in 0 until itemCount }.mapNotNull(peek)

/**
 * How many overview lines the Level 2 header can show in [budgetDp] of height (what is left under the tab bar
 * and above the toolbar). Eyebrow, title or logo and the facts line take about 82dp, each overview line
 * about 22dp more. [MonoText] paints unclipped, so a line that does not fit would draw over the toolbar.
 */
internal fun gridHeaderOverviewLines(budgetDp: Float): Int = when {
    budgetDp >= 124f -> 2
    budgetDp >= 100f -> 1
    else -> 0
}

/** The sort the grid runs with: a "See all" visit borrows one without saving it. */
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
        _level.value = MonoBrowseLevel.Grid(key, rowKey, cardKey, seeAllSort(rowKey).takeIf { key == LiveKey.All })
    }

    /** Another category picked inside the grid; the borrowed sort ends with the "See all" list. */
    fun moveTo(key: LiveKey) {
        _restore.value = null
        _level.update { if (it is MonoBrowseLevel.Grid) it.copy(key = key, temporarySort = null) else it }
    }

    /** The user chose a sort or a filter: it replaces the borrowed one. */
    fun dropTemporarySort() {
        _level.update { if (it is MonoBrowseLevel.Grid) it.copy(temporarySort = null) else it }
    }

    fun close() {
        val grid = _level.value as? MonoBrowseLevel.Grid ?: return
        _restore.value = MonoVodRestore.Hub(grid.returnRowKey ?: HUB_ROW_CATEGORIES, grid.returnCardKey)
        _level.value = MonoBrowseLevel.Hub
    }
}
