package tv.own.owntv.core.metadata

import android.content.Context
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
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
}
