package tv.own.owntv.core.metadata

import android.content.Context
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.jellyfin.JellyfinClient
import tv.own.owntv.core.settings.SettingsRepository

/**
 * A row cached before runtime, age rating and vote count were stored: the path the Details page loads
 * through must come back with them, as the hub's and grid's does.
 */
class MetadataDetailsCompletenessTest {
    private lateinit var tempDir: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("meta-details-test").toFile()
        context = TestContext(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    /** An Xtream film whose playlist gives its TMDB id: resolved by that id, never by a search. */
    private val movie = MovieEntity(
        id = 7L,
        sourceId = 1L,
        name = "Inception (2010)",
        streamUrl = "https://example.test/movie/7.mp4",
        remoteId = "m-7",
        year = 2010,
        providerTmdbId = 27205,
    )

    @Test
    fun providerIdPath_storesRuntimeAndAgeRating() = runTest {
        val h = createHarness()

        val row = h.repo.resolveMovie(movie)

        assertEquals(110, row?.runtimeMin)
        assertEquals("PG-13", row?.certification)
        assertEquals(900, row?.voteCount)
    }

    @Test
    fun incompleteRowWithOldTrailers_costsOneFetchForFactsAndTrailers() = runTest {
        val h = createHarness()
        h.repo.resolveMovie(movie)
        h.makeStoredRowIncomplete()

        val row = h.repo.browseDetails(movie)!!
        val again = h.repo.completeDetails(row, withTrailers = true)

        assertEquals(1, h.provider.details)
        assertEquals(110, row.runtimeMin)
        assertEquals("k|en", row.trailerKey)
        assertNull(again)
    }

    @Test
    fun completeRow_makesNoRequest() = runTest {
        val h = createHarness()
        val first = h.repo.resolveMovie(movie)!!
        h.provider.details = 0

        h.repo.browseDetails(movie)

        assertNull(h.repo.completeDetails(first, withTrailers = true))
        assertEquals(0, h.provider.details)
    }

    @Test
    fun titleWithoutAgeRatingOrRuntime_isNeverAskedAgain() = runTest {
        val h = createHarness()
        h.repo.resolveMovie(movie)
        h.provider.runtime = null
        h.provider.certification = null
        h.makeStoredRowIncomplete(trailerKey = null)

        val row = h.repo.browseDetails(movie)!!
        h.repo.browseDetails(movie)
        h.repo.completeDetails(row, withTrailers = true)

        assertEquals(1, h.provider.details)
        assertNull(row.runtimeMin)
        assertEquals("", row.certification)
        assertEquals(900, row.voteCount)
    }

    @Test
    fun failedFetch_keepsTheStoredRowAndReportsNothing() = runTest {
        val h = createHarness()
        h.repo.resolveMovie(movie)
        h.makeStoredRowIncomplete()
        h.provider.fail = true

        val row = h.repo.browseDetails(movie)!!

        assertNull(row.voteCount)
        assertEquals("a,b", row.trailerKey)
        assertNull(h.repo.completeDetails(row, withTrailers = true))
    }

    @Test
    fun oldTrailerKeys_stayMarkedWhenTmdbNowListsNone() = runTest {
        val h = createHarness()
        h.repo.resolveMovie(movie)
        h.makeStoredRowIncomplete()
        h.provider.trailer = null

        val row = h.repo.browseDetails(movie)!!

        assertEquals("a|,b|", row.trailerKey)
        assertEquals(1, h.provider.details)
    }

    @Test
    fun storedDetails_neverAsksTheNetwork_andKeepsTheRules() = runTest {
        val h = createHarness()
        // Unseen: nothing, and no request.
        assertNull(h.repo.storedDetails(movie))
        assertEquals(0, h.provider.details)

        h.repo.resolveMovie(movie)
        h.provider.details = 0
        assertEquals("Inception", h.repo.storedDetails(movie)?.title)

        // An expired match has to be asked for again.
        val matches = h.dao.matches.toMap()
        h.dao.matches.replaceAll { _, m -> m.copy(updatedAt = 0L) }
        assertNull(h.repo.storedDetails(movie))
        h.dao.matches.putAll(matches)

        // Found for a grown-up's profile only: a Kids profile has a match of its own.
        val kids = h.repoFor(true)
        assertNull(kids.storedDetails(movie))
        // A known "no match" is not a stored title.
        h.dao.matches.replaceAll { _, m -> m.copy(tmdbId = null) }
        assertNull(h.repo.storedDetails(movie))
        assertEquals(0, h.provider.details)
    }

    /** TMDB as the tests need it; counts the details requests. */
    private class CountingProvider : StubMetadataProvider() {
        var details = 0
        var fail = false
        var runtime: Int? = 110
        var certification: String? = "PG-13"
        var trailer: String? = "k|en"

        override suspend fun movieDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? {
            details++
            if (fail) return null
            return super.movieDetails(tmdbId, originalLanguage)!!
                .copy(runtimeMin = runtime, certification = certification, voteCount = 900, trailerKey = trailer)
        }
    }

    private class Harness(val repoFor: (kids: Boolean) -> MetadataRepository, val dao: InMemoryMetadataDao, val provider: CountingProvider) {
        val repo = repoFor(false)

        /** The stored row as an older writer left it: no runtime or vote count, trailer keys without languages. */
        fun makeStoredRowIncomplete(trailerKey: String? = "a,b") {
            dao.caches.replaceAll { _, row -> row.copy(runtimeMin = null, voteCount = null, trailerKey = trailerKey) }
            provider.details = 0
        }
    }

    private suspend fun createHarness(): Harness {
        val prefs = emptySharedPreferences()
        val settings = SettingsRepository(context, LocaleStore(prefs, null))
        settings.setTmdbApiKey("test-key")
        val dao = InMemoryMetadataDao()
        val provider = CountingProvider()
        fun repo(kids: Boolean) = MetadataRepository(
            provider = provider,
            dao = dao,
            settings = settings,
            overrideStore = MetadataOverrideStore(context),
            profileDao = if (kids) kidsProfiles() else nullProxy(ProfileDao::class.java),
            sourceDao = nullProxy(SourceDao::class.java),
            jellyfin = JellyfinClient(context, OkHttpClient()),
            colonPrefixStore = NoOpColonPrefixStore(),
            normStore = NoOpNormStore(),
            effectiveRatingScheduler = RecordingEffectiveRatingScheduler(context),
        )
        return Harness(::repo, dao, provider)
    }

    private fun kidsProfiles(): ProfileDao = java.lang.reflect.Proxy.newProxyInstance(
        ProfileDao::class.java.classLoader, arrayOf(ProfileDao::class.java),
    ) { _, method, _ ->
        if (method.name == "getById") tv.own.owntv.core.database.entity.ProfileEntity(id = 1, name = "K", avatarColor = 0, isKids = true) else null
    } as ProfileDao
}
