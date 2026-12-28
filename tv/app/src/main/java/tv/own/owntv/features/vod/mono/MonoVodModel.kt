package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.customize.CategoryMove
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.core.customize.CategoryRestorePlan
import tv.own.owntv.features.details.shared.TmdbName
import tv.own.owntv.features.live.KeyedPages
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.customize.MoveTarget
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.mono.FirstScreenGateMemory
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.features.home.ContinueCard

/** A title being reordered by hand. */
internal class MonoItemMove(val names: List<String>, val activeIndex: Int)

/** What decides the words of one title's header: the metadata mode and language, and the show's season count. */
internal class MonoHeaderTexts(
    val mode: MetadataMode,
    val language: String,
    val storedSeasons: Int?,
    /** The title's IMDb score, known only when it has no stored rating ([MonoVodModel.imdbRatings]). */
    val localImdbRating: Double?,
)

/** How one title shows on a card, whichever the type. */
internal class MonoCardTraits<T>(
    val id: (T) -> Long,
    val title: (T) -> String,
    val poster: (T) -> String?,
    val year: (T) -> String?,
    val rating: (T) -> Pair<Double?, RatingSource>,
    /** The provider's poster, for when TMDB has none cached or its picture does not load. */
    val posterFallback: (T) -> String?,
    val providerBackdrop: (T) -> String?,
    val art: (T) -> CachedArtwork?,
    val requestArtwork: (T) -> Unit,
    /** How far the title is watched; null when it was not started. */
    val mark: (T) -> PosterMark?,
)

/** The options menu's way back into the screen. */
internal class MonoMenuCallbacks(
    val toast: InAppToastState,
    val openDetails: () -> Unit,
    val playTrailer: (String, String) -> Unit,
    val moveToCategory: (String?, String?) -> Unit,
    val setTmdbName: () -> Unit,
    val dismiss: () -> Unit,
    /** Held on a Continue watching card. */
    val continueCard: Boolean = false,
    /** Held in the list that is open on the title's own tab: its place there can be changed. */
    val inList: Boolean = true,
)

/**
 * Everything the shared 2-level browse needs that differs between Movies and Series: the tab's view
 * model, its hub rows, and the parts only one of them has.
 */
internal interface MonoVodModel<T : Any> {
    val series: Boolean
    val mediaType: MediaType
    val allLabelRes: Int
    val moveTitleRes: Int
    val nav: MonoBrowseNav

    val pager: StateFlow<KeyedPages<T>>
    val railItems: StateFlow<List<LiveRailItem>>
    val selectedKey: StateFlow<LiveKey>
    val count: StateFlow<Int>
    val searchQuery: StateFlow<String>
    val sortMode: StateFlow<SortMode>
    val ratingFilter: StateFlow<RatingFilterOption>
    val metadataMode: StateFlow<MetadataMode>
    val cachedPosters: StateFlow<Map<Long, String>>
    val selected: StateFlow<T?>

    val slides: StateFlow<List<T>>
    val topRated: StateFlow<List<T>>
    val recent: StateFlow<List<T>>
    val tmdbRows: StateFlow<List<MonoTmdbRow<T>>>
    val continueItems: StateFlow<List<T>>
    /** "My List": the favourites, in their own order. */
    val favorites: StateFlow<List<T>>
    /** What each Continue watching card plays, by [id]. */
    val continueCards: StateFlow<Map<Long, ContinueCard>>
    val allCount: StateFlow<Int>
    val categoryCounts: StateFlow<Map<Long, Int>>
    val artwork: StateFlow<Map<Long, CachedArtwork>>
    /** The (profile, playlist) whose hub lists and cached artwork are ready, or null while loading. */
    val readyScope: StateFlow<HubScope?>
    /** Keeps this hub's first-screen gate open across tab switches, Details and playback. */
    val gateMemory: FirstScreenGateMemory
    val trailerKeys: StateFlow<Map<Long, String>>
    /** How far each started title is, by [id]. */
    val marks: StateFlow<Map<Long, PosterMark>>

    val moveState: Flow<MonoItemMove?>
    val categoryMoveState: StateFlow<CategoryMove?>
    val moveTargets: StateFlow<List<MoveTarget>>

    fun id(item: T): Long
    fun name(item: T): String
    fun title(item: T): String
    fun providerPoster(item: T): String?
    fun year(item: T): Int?
    fun rating(item: T): Pair<Double?, RatingSource>

    fun select(key: LiveKey)
    fun focused(item: T)
    fun open(item: T)
    fun setSort(mode: SortMode)
    fun showSort(temporary: SortMode?)
    /** The minimum rating of one visit to the grid; null ends the visit. Never saved, never changes the sort. */
    fun setSessionRatingFilter(option: RatingFilterOption?)
    fun refreshFavorites()
    fun setSearchQuery(query: String)
    /** The visible titles and a little after them: their cached TMDB posters are read (cache only). */
    fun postersWanted(items: List<T>)
    /** TMDB details asked for on demand, by local id. */
    val facts: StateFlow<Map<Long, MetadataCacheEntity>>
    /** Local ids whose first TMDB details lookup settled (found, missing, or failed). */
    val factsSettled: StateFlow<Set<Long>>
    /** IMDb scores of titles without a stored rating, by local id; there before their [facts]. */
    val imdbRatings: StateFlow<Map<Long, Double>>
    fun requestFacts(item: T)

    /** The seasons the playlist has of each show ([StoredSeasonCounts]); empty for films. */
    val seasonCounts: StateFlow<Map<Long, Int>>
    fun requestSeasonCounts(ids: List<Long>)
    fun focusFacts(item: T)
    fun providerBackdrop(item: T): String?

    /** Cache-only trailer lookup for a focused title. */
    suspend fun noteTrailer(item: T)

    fun createCustomCategory(name: String)
    fun moveToCategory(item: T, originKey: String, targetId: String, keepInOrigin: Boolean)
    suspend fun tmdbName(item: T): TmdbName
    fun setTmdbName(item: T, title: String, year: Int?)
    fun clearTmdbName(item: T)
    fun moveItem(from: Int, to: Int)
    fun commitMove()
    fun cancelMove()

    suspend fun categoryRestorePlan(key: LiveKey): CategoryRestorePlan
    fun hideCategory(key: LiveKey)
    fun setCategoryFavourite(key: LiveKey, favourite: Boolean)
    fun enterCategoryMoveMode(key: LiveKey)
    fun restoreCategory(key: LiveKey)
    fun moveCategory(from: Int, to: Int)
    fun commitCategoryMove()
    fun cancelCategoryMove()

    @Composable
    fun heroInfo(item: T, posterUrl: String?, texts: MonoHeaderTexts): MonoVodHeroInfo

    /** Level 1's panel content, from the cache and the provider's own data. */
    @Composable
    fun hubContent(item: T, art: CachedArtwork?, facts: MetadataCacheEntity?, texts: MonoHeaderTexts): HeroContent

    @Composable
    fun OptionsMenu(item: T, callbacks: MonoMenuCallbacks)

    /** Dialogs only this type has. */
    @Composable
    fun Extras() = Unit
}
