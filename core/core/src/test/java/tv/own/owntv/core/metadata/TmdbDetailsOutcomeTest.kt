package tv.own.owntv.core.metadata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.network.HttpClient
import java.io.IOException

class TmdbDetailsOutcomeTest {

    private fun endpoint(language: String = "en-US") = TmdbProvider.Endpoint(
        baseUrl = "https://api.themoviedb.org",
        apiKey = "test-key",
        language = language,
        source = TmdbBackoff.Source.BUILT_IN,
    )

    @Test
    fun parseMovieAndTvDetails_extractOriginalTitleAndAdultFlag() {
        val movieJson = JSONObject()
            .put("id", 247735)
            .put("title", "Localized Movie")
            .put("original_title", "أغمض عينيك")
            .put("release_date", "2024-03-01")
            .put("adult", true)
            .toString()
        val movie = TmdbProvider.parseMovieDetails(movieJson, "en")!!
        assertEquals("أغمض عينيك", movie.originalTitle)
        assertTrue(movie.adult)
        assertEquals(2024, movie.year)

        val tvJson = JSONObject()
            .put("id", 1396)
            .put("name", "الوافد")
            .put("original_name", "Breaking Bad")
            .put("first_air_date", "2008-01-20")
            .put("adult", false)
            .toString()
        val tv = TmdbProvider.parseTvDetails(tvJson, "ar")!!
        assertEquals("Breaking Bad", tv.originalTitle)
        assertFalse(tv.adult)
        assertEquals(2008, tv.year)
    }

    @Test
    fun executeFetch_distinguishes404FromTransportErrorsAndBackoff() = runTest {
        val backoff = TmdbBackoff()
        val ep = endpoint()

        val notFound = TmdbProvider.executeFetch(ep, "https://example/404", "movie", backoff) {
            throw HttpClient.HttpStatusException(404, "Not Found")
        }
        assertEquals(TmdbProvider.FetchResult.NotFound, notFound)
        assertFalse(backoff.isPaused(TmdbBackoff.Source.BUILT_IN))

        val ioFail = TmdbProvider.executeFetch(ep, "https://example/io", "movie", backoff) {
            throw IOException("timeout")
        }
        assertEquals(TmdbProvider.FetchResult.TransportFailure, ioFail)
        assertFalse(backoff.isPaused(TmdbBackoff.Source.BUILT_IN))

        val rateLimit = TmdbProvider.executeFetch(ep, "https://example/429", "movie", backoff) {
            throw HttpClient.HttpStatusException(429, "Too Many Requests")
        }
        assertEquals(TmdbProvider.FetchResult.TransportFailure, rateLimit)
        assertTrue(backoff.isPaused(TmdbBackoff.Source.BUILT_IN))

        var cancelled = false
        try {
            TmdbProvider.executeFetch(ep, "https://example/cancel", "movie", TmdbBackoff()) {
                throw CancellationException("job cancelled")
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun fetchDetailsOutcome_returnsTransportFailureWhenEndpointPausedOrNull() = runTest {
        val outcome = TmdbProvider.fetchDetailsOutcome(
            ep = null,
            type = MetadataType.MOVIE,
            tmdbId = 1584720,
            originalLanguage = null,
        ) { _, _, _ -> error("Should not fetch when endpoint is null") }
        assertEquals(DetailsOutcome.TransportFailure, outcome)
    }

    @Test
    fun fetchDetailsOutcome_appliesOriginalLanguageLogoFallbackAndIsolatesLogoErrors() = runTest {
        val primaryJson = JSONObject()
            .put("id", 1584720)
            .put("title", "Recep İvedik 8")
            .put("original_title", "Recep İvedik 8")
            .put("original_language", "tr")
            .put("release_date", "2026-01-01")
            .toString()
        val imagesJson = JSONObject().put(
            "logos",
            JSONArray().put(
                JSONObject()
                    .put("file_path", "/tr_logo.png")
                    .put("iso_639_1", "tr")
                    .put("vote_average", 8.0)
                    .put("width", 1000),
            ),
        ).toString()

        // 1. Logo fallback succeeds on direct ID (originalLanguage hint was null).
        val okOutcome = TmdbProvider.fetchDetailsOutcome(endpoint("en-US"), MetadataType.MOVIE, 1584720, null) { _, url, _ ->
            if (url.contains("/images")) TmdbProvider.FetchResult.Ok(imagesJson)
            else TmdbProvider.FetchResult.Ok(primaryJson)
        }
        assertTrue(okOutcome is DetailsOutcome.Found)
        assertEquals("/tr_logo.png", (okOutcome as DetailsOutcome.Found).details.logoPath)

        // 2. Secondary /images transport failure does NOT downgrade Found to TransportFailure.
        val logoFailOutcome = TmdbProvider.fetchDetailsOutcome(endpoint("en-US"), MetadataType.MOVIE, 1584720, null) { _, url, _ ->
            if (url.contains("/images")) TmdbProvider.FetchResult.TransportFailure
            else TmdbProvider.FetchResult.Ok(primaryJson)
        }
        assertTrue(logoFailOutcome is DetailsOutcome.Found)
        assertNull((logoFailOutcome as DetailsOutcome.Found).details.logoPath)

        // 3. CancellationException in /images still propagates.
        var cancelled = false
        try {
            TmdbProvider.fetchDetailsOutcome(endpoint("en-US"), MetadataType.MOVIE, 1584720, null) { _, url, _ ->
                if (url.contains("/images")) throw CancellationException("cancelled")
                else TmdbProvider.FetchResult.Ok(primaryJson)
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun parseMovieAndTvDetails_extractsDeduplicatedTranslatedTitles() {
        val translations = JSONObject().put(
            "translations",
            JSONArray()
                .put(JSONObject().put("iso_639_1", "en").put("data", JSONObject().put("title", "On Tab").put("name", "Show EN")))
                .put(JSONObject().put("iso_639_1", "ar").put("data", JSONObject().put("title", "رجب").put("name", "عرض")))
                .put(JSONObject().put("iso_639_1", "en").put("data", JSONObject().put("title", "On Tab").put("name", "Show EN")))
                .put(JSONObject().put("iso_639_1", "fr").put("data", JSONObject().put("title", "").put("name", JSONObject.NULL))),
        )
        val movieJson = JSONObject()
            .put("id", 1584720)
            .put("title", "Recep İvedik 8 - Bölüm 1: Veresiye")
            .put("translations", translations)
            .toString()
        assertEquals(listOf("On Tab", "رجب"), TmdbProvider.parseMovieDetails(movieJson, "tr")!!.translatedTitles)

        val tvJson = JSONObject()
            .put("id", 1396)
            .put("name", "Breaking Bad")
            .put("translations", translations)
            .toString()
        assertEquals(listOf("Show EN", "عرض"), TmdbProvider.parseTvDetails(tvJson, "tr")!!.translatedTitles)
    }
}
