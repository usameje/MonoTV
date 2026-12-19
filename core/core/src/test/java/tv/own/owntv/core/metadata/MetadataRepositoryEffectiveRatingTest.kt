package tv.own.owntv.core.metadata

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.catalog.ColonPrefixStore
import tv.own.owntv.core.catalog.NormRebuildStore
import tv.own.owntv.core.catalog.NormRow
import tv.own.owntv.core.catalog.NormTable
import tv.own.owntv.core.catalog.NormUpdate
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ImdbRatingEntity
import tv.own.owntv.core.database.entity.ImdbRatingStagingEntity
import tv.own.owntv.core.database.entity.MediaExternalIdEntity
import tv.own.owntv.core.database.entity.MediaImdbRatingProjection
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MetadataMatchEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.jellyfin.JellyfinClient
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

class MetadataRepositoryEffectiveRatingTest {
    private lateinit var tempDir: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("meta-repo-rating-test").toFile()
        context = TestContext(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `resolveSeries on cache miss persists metadata without enqueueing effective rating worker`() = runTest {
        val harness = createHarness()
        val series = SeriesEntity(
            id = 42L,
            sourceId = 1L,
            name = "Breaking Bad",
            remoteId = "s-42",
            rating = 10.0,
        )

        val resolved = harness.repo.resolveSeries(series)

        assertNotNull(resolved)
        assertEquals(1396, resolved?.tmdbId)
        assertEquals("tt0903747", resolved?.imdbId)
        assertTrue(harness.dao.externalIds.isNotEmpty())
        assertTrue(harness.scheduler.itemEnqueues.isEmpty())
        assertTrue(harness.scheduler.tmdbEnqueues.isEmpty())
    }

    @Test
    fun `resolveMovie on cache miss persists metadata without enqueueing effective rating worker`() = runTest {
        val harness = createHarness()
        val movie = MovieEntity(
            id = 99L,
            sourceId = 1L,
            name = "Inception",
            streamUrl = "https://example.test/movie/99.mp4",
            remoteId = "m-99",
            rating = 10.0,
        )

        val resolved = harness.repo.resolveMovie(movie)

        assertNotNull(resolved)
        assertEquals(27205, resolved?.tmdbId)
        assertEquals("tt1375666", resolved?.imdbId)
        assertTrue(harness.dao.externalIds.isNotEmpty())
        assertTrue(harness.scheduler.itemEnqueues.isEmpty())
        assertTrue(harness.scheduler.tmdbEnqueues.isEmpty())
    }

    @Test
    fun `resolveKnownSeries still enqueues effective rating refresh when match changes`() = runTest {
        val harness = createHarness()
        val series = SeriesEntity(
            id = 77L,
            sourceId = 1L,
            name = "Breaking Bad",
            remoteId = "s-77",
            rating = 9.5,
        )

        val resolved = harness.repo.resolveKnownSeries(series, tmdbId = 1396)

        assertNotNull(resolved)
        assertEquals(listOf(MediaType.SERIES to 77L), harness.scheduler.itemEnqueues)
        assertTrue(harness.scheduler.tmdbEnqueues.isEmpty())
    }

    private data class Harness(
        val repo: MetadataRepository,
        val dao: InMemoryMetadataDao,
        val scheduler: RecordingEffectiveRatingScheduler,
    )

    private suspend fun createHarness(): Harness {
        val prefs = emptySharedPreferences()
        val settings = SettingsRepository(context, LocaleStore(prefs, null))
        settings.setTmdbApiKey("test-key")
        val dao = InMemoryMetadataDao()
        val scheduler = RecordingEffectiveRatingScheduler(context)
        val repo = MetadataRepository(
            provider = StubMetadataProvider(),
            dao = dao,
            settings = settings,
            overrideStore = MetadataOverrideStore(context),
            profileDao = nullProxy(ProfileDao::class.java),
            sourceDao = nullProxy(SourceDao::class.java),
            jellyfin = JellyfinClient(context, OkHttpClient()),
            colonPrefixStore = NoOpColonPrefixStore(),
            normStore = NoOpNormStore(),
            effectiveRatingScheduler = scheduler,
        )
        return Harness(repo, dao, scheduler)
    }

    private class RecordingEffectiveRatingScheduler(context: Context) : EffectiveRatingScheduler(context) {
        val itemEnqueues = mutableListOf<Pair<MediaType, Long>>()
        val tmdbEnqueues = mutableListOf<Pair<MediaType, Int>>()

        override fun enqueueItem(mediaType: MediaType, itemId: Long) {
            itemEnqueues += mediaType to itemId
        }

        override fun enqueueTmdbId(mediaType: MediaType, tmdbId: Int) {
            tmdbEnqueues += mediaType to tmdbId
        }
    }

    private class StubMetadataProvider : MetadataProvider {
        override suspend fun trendingPage(type: MetadataType, page: Int): TrendingFeedPage? = null

        override suspend fun searchMovie(
            title: String,
            year: Int?,
            includeAdult: Boolean,
            languageOverride: String?,
        ): List<MetadataSearchResult> = listOf(
            MetadataSearchResult(27205, MetadataType.MOVIE, "Inception", "Inception", 2010, "Dream", null, 99.0),
        )

        override suspend fun searchTv(
            title: String,
            year: Int?,
            includeAdult: Boolean,
            languageOverride: String?,
        ): List<MetadataSearchResult> = listOf(
            MetadataSearchResult(1396, MetadataType.TV, "Breaking Bad", "Breaking Bad", 2008, "Chem", null, 99.0),
        )

        override suspend fun movieDetails(tmdbId: Int, originalLanguage: String?): MovieDetails =
            MovieDetails(
                tmdbId = tmdbId,
                imdbId = "tt1375666",
                title = "Inception",
                year = 2010,
                overview = "Dream",
                posterPath = "/poster.jpg",
                backdropPath = "/backdrop.jpg",
                rating = 8.4,
                genres = listOf("Sci-Fi"),
                cast = emptyList(),
                trailerKey = null,
                logoPath = null,
            )

        override suspend fun tvDetails(tmdbId: Int, originalLanguage: String?): MovieDetails =
            MovieDetails(
                tmdbId = tmdbId,
                imdbId = "tt0903747",
                title = "Breaking Bad",
                year = 2008,
                overview = "Chem",
                posterPath = "/poster.jpg",
                backdropPath = "/backdrop.jpg",
                rating = 8.9,
                genres = listOf("Drama"),
                cast = emptyList(),
                trailerKey = null,
                logoPath = null,
            )

        override suspend fun tvSeasonBundle(tvId: Int, seasons: List<Int>): List<SeasonEpisode>? = null
    }

    private class InMemoryMetadataDao : MetadataDao {
        val matches = LinkedHashMap<String, MetadataMatchEntity>()
        val caches = LinkedHashMap<String, MetadataCacheEntity>()
        val externalIds = LinkedHashMap<Triple<Long, String, String>, MediaExternalIdEntity>()

        override suspend fun upsertExternalIds(rows: List<MediaExternalIdEntity>) {
            rows.forEach { externalIds[Triple(it.sourceId, it.contentType, it.streamId)] = it }
        }

        override suspend fun externalIds(
            sourceId: Long,
            contentType: String,
            streamIds: List<String>,
        ): List<MediaExternalIdEntity> =
            streamIds.mapNotNull { externalIds[Triple(sourceId, contentType, it)] }

        override suspend fun deleteExternalIds(sourceId: Long, contentType: String, streamIds: List<String>) = Unit
        override suspend fun unresolvedExternalIds(olderThan: Long, limit: Int): List<MediaExternalIdEntity> = emptyList()
        override suspend fun saveResolvedImdbId(sourceId: Long, contentType: String, streamId: String, imdbId: Long, updatedAt: Long) = Unit
        override suspend fun markExternalIdAttempted(sourceId: Long, contentType: String, streamId: String, updatedAt: Long) = Unit
        override suspend fun imdbRatings(ids: List<Long>): List<ImdbRatingEntity> = emptyList()
        override suspend fun imdbRatingsForStreams(sourceId: Long, contentType: String, streamIds: List<String>): List<MediaImdbRatingProjection> = emptyList()
        override fun observeImdbRatingsForStreams(sourceId: Long, contentType: String, streamIds: List<String>): Flow<List<MediaImdbRatingProjection>> = flowOf(emptyList())
        override suspend fun insertImdbRatingBatch(rows: List<ImdbRatingStagingEntity>) = Unit
        override suspend fun clearImdbRatingStaging() = Unit
        override suspend fun clearImdbRatings() = Unit
        override suspend fun copyStagingRatingsToActive() = Unit
        override suspend fun getMatch(localKey: String): MetadataMatchEntity? = matches[localKey]
        override suspend fun getMatches(keys: List<String>): List<MetadataMatchEntity> = keys.mapNotNull { matches[it] }
        override suspend fun upsertMatch(match: MetadataMatchEntity) { matches[match.localKey] = match }
        override suspend fun upsertMatches(matches: List<MetadataMatchEntity>) { matches.forEach { this.matches[it.localKey] = it } }
        override suspend fun deleteMatch(localKey: String) { matches.remove(localKey) }
        override suspend fun getCache(key: String): MetadataCacheEntity? = caches[key]
        override suspend fun getCaches(keys: List<String>): List<MetadataCacheEntity> = keys.mapNotNull { caches[it] }
        override suspend fun upsertCache(entity: MetadataCacheEntity) { caches[entity.key] = entity }
        override suspend fun upsertCaches(entities: List<MetadataCacheEntity>) { entities.forEach { caches[it.key] = it } }
        override suspend fun deleteCache(key: String) { caches.remove(key) }
        override suspend fun clearCache() { caches.clear() }
        override suspend fun clearNegativeMatches() { matches.entries.removeAll { it.value.tmdbId == null } }
        override suspend fun clearNonEnglishMissingLogoCache() = Unit
        override suspend fun evictCacheOlderThan(cutoff: Long): Int = 0
        override suspend fun evictMatchesOlderThan(cutoff: Long): Int = 0
    }

    private class NoOpColonPrefixStore : ColonPrefixStore {
        override suspend fun getOrNull(sourceId: Long): Set<String>? = emptySet()
        override suspend fun set(sourceId: Long, prefixes: Set<String>) = Unit
        override suspend fun clear(sourceId: Long) = Unit
    }

    private class NoOpNormStore : NormRebuildStore {
        override suspend fun nextBatch(table: NormTable, afterId: Long, version: Int, limit: Int): List<NormRow> = emptyList()
        override suspend fun write(table: NormTable, changed: List<NormUpdate>, unchangedIds: List<Long>, version: Int) = Unit
        override suspend fun hasStale(version: Int): Boolean = false
        override suspend fun detectColonPrefixes(sourceId: Long): Set<String> = emptySet()
    }

    private class TestContext(private val dir: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = dir
        override fun getCacheDir(): File = dir
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = emptySharedPreferences()
    }

    private companion object {
        fun emptySharedPreferences(): SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> args?.getOrNull(1)
                "getBoolean" -> args?.getOrNull(1) ?: false
                "getInt" -> args?.getOrNull(1) ?: 0
                "getLong" -> args?.getOrNull(1) ?: 0L
                "getFloat" -> args?.getOrNull(1) ?: 0f
                "getAll" -> emptyMap<String, Any?>()
                "contains" -> false
                else -> null
            }
        } as SharedPreferences

        @Suppress("UNCHECKED_CAST")
        fun <T> nullProxy(clazz: Class<T>): T = Proxy.newProxyInstance(
            clazz.classLoader,
            arrayOf(clazz),
        ) { _, method, _ ->
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as T
    }
}
