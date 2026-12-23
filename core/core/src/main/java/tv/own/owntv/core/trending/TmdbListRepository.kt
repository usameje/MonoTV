package tv.own.owntv.core.trending

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TmdbList
import tv.own.owntv.core.metadata.TrendingCandidate
import tv.own.owntv.core.metadata.TrendingFeedPage
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.trending.TrendingScheduleStore.Companion.decode
import tv.own.owntv.core.trending.TrendingScheduleStore.Companion.encode

private val Context.tmdbListStore: DataStore<Preferences> by preferencesDataStore(name = "owntv_tmdb_lists")

/**
 * The [TmdbList]s on disk, downloaded once a day. Like [TrendingScheduleStore] not in Room: losing them
 * costs one download.
 */
class TmdbListStore(private val context: Context) {

    data class Stored(val fetchedAt: Long, val titles: List<TrendingCandidate>)

    suspend fun read(list: TmdbList): Stored? {
        val raw = context.tmdbListStore.data.first()[keyOf(list)] ?: return null
        return runCatching { decodeList(list, raw) }.getOrNull()
    }

    suspend fun write(list: TmdbList, value: Stored) {
        val encoded = encodeList(value)
        context.tmdbListStore.edit { it[keyOf(list)] = encoded }
    }

    private fun keyOf(list: TmdbList) = stringPreferencesKey(list.name)

    internal companion object {
        fun encodeList(value: Stored): String = JSONObject()
            .put("at", value.fetchedAt)
            // Only what matching needs: the cards take their texts and pictures from the catalog.
            .put("titles", JSONArray(value.titles.map { it.copy(overview = null, backdropPath = null).encode() }))
            .toString()

        fun decodeList(list: TmdbList, raw: String): Stored = JSONObject(raw).let {
            Stored(it.optLong("at", 0L), it.optJSONArray("titles").decode(list.type))
        }
    }
}

/** Finds the titles of the [TmdbList]s in the playlists, for the hub rows. */
class TmdbListRepository(
    private val store: TmdbListStore,
    private val provider: MetadataProvider,
    private val settings: SettingsRepository,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
) {
    private val fetching = Mutex()
    private var lastFailureAt = 0L

    /**
     * The ids the playlists [sourceIds] hold of each list for [mediaType], best rank first: at once from
     * the stored lists, and once more after a download when one was due. Titles in [blockedCategoryIds]
     * do not count, so another copy of the same title can.
     */
    fun matches(mediaType: MediaType, sourceIds: List<Long>, blockedCategoryIds: Set<Long>, limit: Int): Flow<Map<TmdbList, List<Long>>> = flow {
        val config = settings.metadataConfig()
        if (!config.enabled) return@flow emit(emptyMap())
        val lists = TmdbList.of(if (mediaType == MediaType.SERIES) MetadataType.TV else MetadataType.MOVIE)
        suspend fun match() = lists.associateWith { list ->
            matchIds(store.read(list)?.titles.orEmpty(), mediaType, config.resolvedLanguage, limit, blockedCategoryIds) { signatures ->
                sourceIds.flatMap { id ->
                    if (mediaType == MediaType.SERIES) seriesDao.trendingExact(id, signatures) else movieDao.trendingExact(id, signatures)
                }
            }
        }
        emit(match())
        if (refreshDue(lists)) emit(match())
    }

    /** Downloads the lists that are due. True when at least one was stored. */
    private suspend fun refreshDue(lists: List<TmdbList>): Boolean = fetching.withLock {
        var stored = false
        for (list in lists) {
            val now = System.currentTimeMillis()
            if (now - lastFailureAt in 0 until RETRY_AFTER_MS) break
            if (!isDue(store.read(list)?.fetchedAt, now)) continue
            val pages = ArrayList<TrendingFeedPage>(PAGES)
            for (number in 1..PAGES) {
                val page = provider.listPage(list, number, region()) ?: break
                pages += page
                if (number >= page.totalPages) break
            }
            if (pages.isEmpty()) {
                Log.w(TAG, "list ${list.name} failed")
                lastFailureAt = now
                break
            }
            store.write(list, TmdbListStore.Stored(now, TrendingFeedPage.merge(pages, limit = PAGES * PAGE_SIZE)))
            stored = true
        }
        stored
    }

    /** Whose cinemas and streaming services count: the device's country. */
    private fun region(): String = regionOf(Locale.getDefault().country)

    internal companion object {
        private const val TAG = "TmdbLists"

        /** Sixty titles: a playlist holds only some of them. */
        private const val PAGES = 3
        private const val PAGE_SIZE = 20
        private const val RETRY_AFTER_MS = 15L * 60 * 1000

        fun regionOf(country: String): String = country.uppercase(Locale.ROOT).takeIf { it.length == 2 && it.all(Char::isLetter) } ?: "US"

        /** A stored time after [now] means the clock was wrong then: fetch again. */
        fun isDue(fetchedAt: Long?, now: Long): Boolean =
            fetchedAt == null || now - fetchedAt !in 0 until TrendingScheduleStore.FETCH_INTERVAL_MS

        suspend fun matchIds(
            titles: List<TrendingCandidate>,
            mediaType: MediaType,
            language: String,
            limit: Int,
            blockedCategoryIds: Set<Long>,
            lookup: suspend (List<String>) -> List<tv.own.owntv.core.database.dao.TrendingCatalogRow>,
        ): List<Long> = TrendingMatcher.matchMedia(
            candidates = titles,
            mediaType = mediaType,
            preferredLanguage = language,
            limit = limit,
            exactLookup = { signatures -> lookup(signatures).filter { it.categoryId !in blockedCategoryIds } },
            // Several lists are matched each time a hub shows: exact titles only, no text search per title.
            ftsLookup = { _, _ -> emptyList() },
        ).selections.map { it.variant.item.id }
    }
}
