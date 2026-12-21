package tv.own.owntv.core.metadata

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbProviderTest {

    @Test
    fun detailsUrl_appendsTranslationsOnlyForNonEnglishLanguage() {
        assertEquals(
            "https://worker.example/3/movie/101" +
                "?append_to_response=credits,external_ids,videos,images,release_dates,translations" +
                "&include_image_language=ar,en,null" +
                "&include_video_language=ar,en,null" +
                "&language=ar",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example/",
                apiKey = null,
                language = "ar",
                type = MetadataType.MOVIE,
                tmdbId = 101,
            ),
        )

        assertEquals(
            "https://api.themoviedb.org/3/tv/202" +
                "?append_to_response=credits,external_ids,videos,images,content_ratings,translations" +
                "&include_image_language=ar,en,null" +
                "&include_video_language=ar,en,null" +
                "&language=ar-SA" +
                "&api_key=a%2Bb",
            TmdbProvider.buildDetailsUrl(
                baseUrl = TmdbProvider.TMDB_DIRECT_BASE,
                apiKey = "a+b",
                language = "ar-SA",
                type = MetadataType.TV,
                tmdbId = 202,
            ),
        )

        assertEquals(
            "https://worker.example/3/movie/101" +
                "?append_to_response=credits,external_ids,videos,images,release_dates" +
                "&include_image_language=en,null" +
                "&include_video_language=en,null" +
                "&language=en",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example",
                apiKey = null,
                language = "en",
                type = MetadataType.MOVIE,
                tmdbId = 101,
            ),
        )

        assertEquals(
            "https://worker.example/3/movie/101" +
                "?append_to_response=credits,external_ids,videos,images,release_dates" +
                "&include_image_language=en,null" +
                "&include_video_language=en,null" +
                "&language=en-US",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example",
                apiKey = null,
                language = "en-US",
                type = MetadataType.MOVIE,
                tmdbId = 101,
            ),
        )

        assertEquals(
            "https://worker.example/3/tv/202" +
                "?append_to_response=credits,external_ids,videos,images,content_ratings" +
                "&include_image_language=en,null" +
                "&include_video_language=en,null",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example",
                apiKey = null,
                language = "",
                type = MetadataType.TV,
                tmdbId = 202,
            ),
        )
    }

    @Test
    fun movieDetails_keepsLocalizedOverviewWhenPresent() {
        val body = detailsJson(
            id = 101,
            isTv = false,
            overview = "وصف عربي",
            translations = listOf(translationEntry("en", "US", "English US overview")),
        )

        val details = TmdbProvider.parseMovieDetails(body, "ar")
        assertNotNull(details)
        assertEquals("وصف عربي", details!!.overview)
    }

    @Test
    fun tvDetails_keepsLocalizedOverviewWhenPresent() {
        val body = detailsJson(
            id = 202,
            isTv = true,
            overview = "ملخص المسلسل بالعربية",
            translations = listOf(translationEntry("en", "US", "English US series overview")),
        )

        val details = TmdbProvider.parseTvDetails(body, "ar")
        assertNotNull(details)
        assertEquals("ملخص المسلسل بالعربية", details!!.overview)
    }

    @Test
    fun movieDetails_fallsBackToEnglishUsOverviewWhenLocalizedIsBlank() {
        val translations = listOf(
            translationEntry("fr", "FR", "Résumé français"),
            translationEntry("en", "GB", "English UK overview"),
            translationEntry("en", "US", "English US overview"),
        )

        for (blankOverview in listOf("", "   ", JSONObject.NULL)) {
            val body = detailsJson(
                id = 101,
                isTv = false,
                overview = blankOverview,
                translations = translations,
            )
            val details = TmdbProvider.parseMovieDetails(body, "ar")
            assertNotNull(details)
            assertEquals("English US overview", details!!.overview)
        }
    }

    @Test
    fun tvDetails_fallsBackToFirstNonBlankEnglishOverviewWhenUsMissingOrBlank() {
        val usBlankBody = detailsJson(
            id = 202,
            isTv = true,
            overview = "",
            translations = listOf(
                translationEntry("en", "US", "   "),
                translationEntry("en", "GB", "English UK overview"),
                translationEntry("en", "CA", "English CA overview"),
            ),
        )
        assertEquals("English UK overview", TmdbProvider.parseTvDetails(usBlankBody, "ar")!!.overview)

        val noUsBody = detailsJson(
            id = 203,
            isTv = true,
            overview = "",
            translations = listOf(
                translationEntry("en", "GB", ""),
                translationEntry("en", "CA", "English CA overview"),
            ),
        )
        assertEquals("English CA overview", TmdbProvider.parseTvDetails(noUsBody, "ar")!!.overview)
    }

    @Test
    fun details_missingTranslationsOrMissingEnglishReturnsNullGracefully() {
        val noTranslationsMovie = detailsJson(
            id = 101,
            isTv = false,
            overview = "",
            translations = null,
        )
        assertNull(TmdbProvider.parseMovieDetails(noTranslationsMovie, "ar")!!.overview)

        val noEnglishTv = detailsJson(
            id = 202,
            isTv = true,
            overview = "   ",
            translations = listOf(
                translationEntry("fr", "FR", "Résumé français"),
                JSONObject().put("iso_639_1", "en").put("iso_3166_1", "US"), // missing data object
                translationEntry("en", "GB", JSONObject.NULL),
            ),
        )
        assertNull(TmdbProvider.parseTvDetails(noEnglishTv, "ar")!!.overview)
    }

    private fun resolve(cfg: MetadataConfig, backoff: TmdbBackoff = TmdbBackoff()) =
        TmdbProvider.resolveEndpoint(cfg, backoff)

    @Test
    fun noKeyAtAll_isDisabledAndResolvesNoEndpoint() {
        val cfg = MetadataConfig(builtInKey = "")
        assertEquals(MetadataConfig.Tier.DISABLED, cfg.tier)
        assertFalse(cfg.enabled)
        assertNull(resolve(cfg))
    }

    @Test
    fun builtInKeyAlone_isUsedDirectlyWithTmdb() {
        val cfg = MetadataConfig(builtInKey = " built-in ")
        assertEquals(MetadataConfig.Tier.BUILT_IN, cfg.tier)
        assertTrue(cfg.enabled)
        val ep = resolve(cfg)!!
        assertEquals(TmdbProvider.TMDB_DIRECT_BASE, ep.baseUrl)
        assertEquals("built-in", ep.apiKey)
        assertEquals(TmdbBackoff.Source.BUILT_IN, ep.source)
    }

    @Test
    fun ownKeyWinsOverBuiltInKey() {
        val cfg = MetadataConfig(tmdbApiKey = " my-key ", builtInKey = "built-in")
        assertEquals(MetadataConfig.Tier.OWN_KEY, cfg.tier)
        val ep = resolve(cfg)!!
        assertEquals("my-key", ep.apiKey)
        assertEquals(TmdbBackoff.Source.OWN_KEY, ep.source)
        assertFalse(cfg.copy(mode = MetadataMode.PROVIDER).enabled)
    }

    @Test
    fun rejectedOwnKey_fallsBackToBuiltIn_untilItIsEdited() {
        val backoff = TmdbBackoff()
        val cfg = MetadataConfig(tmdbApiKey = "bad", builtInKey = "built-in")
        backoff.onFailure(TmdbBackoff.Source.OWN_KEY, "bad", 401)
        assertTrue(backoff.isRejected("bad"))
        assertEquals("built-in", resolve(cfg, backoff)!!.apiKey)
        assertEquals("fixed", resolve(cfg.copy(tmdbApiKey = "fixed"), backoff)!!.apiKey)
    }

    @Test
    fun rejectedOwnKeyWithoutBuiltIn_resolvesNothing() {
        val backoff = TmdbBackoff()
        backoff.onFailure(TmdbBackoff.Source.OWN_KEY, "bad", 403)
        assertNull(resolve(MetadataConfig(tmdbApiKey = "bad", builtInKey = ""), backoff))
    }

    @Test
    fun builtInKey401_pausesForSixHoursThenTriesAgain() {
        var now = 1_000L
        val backoff = TmdbBackoff { now }
        val cfg = MetadataConfig(builtInKey = "built-in")
        backoff.onFailure(TmdbBackoff.Source.BUILT_IN, "", 401)
        assertNull(resolve(cfg, backoff))
        now += TmdbBackoff.REJECTED_PAUSE_MS - 1
        assertNull(resolve(cfg, backoff))
        now += 2
        assertNotNull(resolve(cfg, backoff))
    }

    @Test
    fun rateLimit429_doublesThePauseUpToTheCapAndSuccessResetsIt() {
        var now = 0L
        val backoff = TmdbBackoff { now }
        val src = TmdbBackoff.Source.BUILT_IN
        backoff.onFailure(src, "", 429)
        now += TmdbBackoff.RATE_PAUSE_MS - 1
        assertTrue(backoff.isPaused(src))
        now += 1
        assertFalse(backoff.isPaused(src))
        backoff.onFailure(src, "", 429) // second hit: 2 minutes
        now += TmdbBackoff.RATE_PAUSE_MS * 2 - 1
        assertTrue(backoff.isPaused(src))
        repeat(12) { backoff.onFailure(src, "", 429) }
        now += TmdbBackoff.MAX_RATE_PAUSE_MS
        assertFalse(backoff.isPaused(src))
        backoff.onSuccess(src)
        backoff.onFailure(src, "", 429)
        now += TmdbBackoff.RATE_PAUSE_MS
        assertFalse(backoff.isPaused(src))
    }

    @Test
    fun otherFailures_doNotPause() {
        val backoff = TmdbBackoff()
        listOf(404, 500, 503).forEach { backoff.onFailure(TmdbBackoff.Source.BUILT_IN, "", it) }
        assertFalse(backoff.isPaused(TmdbBackoff.Source.BUILT_IN))
    }

    @Test
    fun detailsUrl_includesOriginalLanguageInImageAndVideoLanguagesAndDeduplicates() {
        assertEquals(
            "https://worker.example/3/movie/101" +
                "?append_to_response=credits,external_ids,videos,images,release_dates,translations" +
                "&include_image_language=ar,en,tr,null" +
                "&include_video_language=ar,tr,en,null" +
                "&language=ar",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example/",
                apiKey = null,
                language = "ar",
                type = MetadataType.MOVIE,
                tmdbId = 101,
                originalLanguage = "tr",
            ),
        )

        assertEquals(
            "https://worker.example/3/movie/101" +
                "?append_to_response=credits,external_ids,videos,images,release_dates" +
                "&include_image_language=en,tr,null" +
                "&include_video_language=en,tr,null" +
                "&language=en-US",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example",
                apiKey = null,
                language = "en-US",
                type = MetadataType.MOVIE,
                tmdbId = 101,
                originalLanguage = "tr",
            ),
        )

        assertEquals(
            "https://worker.example/3/tv/202" +
                "?append_to_response=credits,external_ids,videos,images,content_ratings" +
                "&include_image_language=en,ko,null" +
                "&include_video_language=ko,en,null",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example",
                apiKey = null,
                language = "",
                type = MetadataType.TV,
                tmdbId = 202,
                originalLanguage = "ko",
            ),
        )

        assertEquals(
            "https://worker.example/3/movie/101" +
                "?append_to_response=credits,external_ids,videos,images,release_dates,translations" +
                "&include_image_language=tr,en,null" +
                "&include_video_language=tr,en,null" +
                "&language=tr-TR",
            TmdbProvider.buildDetailsUrl(
                baseUrl = "https://worker.example",
                apiKey = null,
                language = "tr-TR",
                type = MetadataType.MOVIE,
                tmdbId = 101,
                originalLanguage = "tr",
            ),
        )
    }

    @Test
    fun buildImagesUrl_formatsMovieAndTvWithOptionalKey() {
        assertEquals(
            "https://worker.example/3/movie/101/images?include_image_language=tr",
            TmdbProvider.buildImagesUrl("https://worker.example/", null, MetadataType.MOVIE, 101, "tr"),
        )
        assertEquals(
            "https://api.themoviedb.org/3/tv/202/images?include_image_language=ko&api_key=a%2Bb",
            TmdbProvider.buildImagesUrl(TmdbProvider.TMDB_DIRECT_BASE, "a+b", MetadataType.TV, 202, "ko"),
        )
    }

    @Test
    fun parseResults_capturesOriginalLanguage() {
        val body = JSONObject().put(
            "results",
            JSONArray()
                .put(
                    JSONObject()
                        .put("id", 11)
                        .put("title", "Mortal World 2")
                        .put("original_title", "Ölümlü Dünya 2")
                        .put("original_language", "tr")
                        .put("release_date", "2023-12-01"),
                )
                .put(
                    JSONObject()
                        .put("id", 12)
                        .put("name", "Untitled")
                        .put("original_language", JSONObject.NULL),
                ),
        ).toString()

        val movies = TmdbProvider.parseResults(MetadataType.MOVIE, body, includeAdult = false)
        assertEquals(2, movies.size)
        assertEquals("tr", movies[0].originalLanguage)
        assertNull(movies[1].originalLanguage)
    }

    @Test
    fun parseDetails_picksOriginalLanguageLogoAndKeepsTextlessBackdrop() {
        val movieBody = JSONObject()
            .put("id", 101)
            .put("title", "Ölümlü Dünya 2")
            .put("original_language", "tr")
            .put("backdrop_path", "/tr_titled_backdrop.jpg")
            .put(
                "images",
                JSONObject()
                    .put(
                        "logos",
                        JSONArray()
                            .put(imageObj("/ru_logo.png", "ru", vote = 9.5, width = 1200))
                            .put(imageObj("/tr_logo.png", "tr", vote = 5.0, width = 800)),
                    )
                    .put(
                        "backdrops",
                        JSONArray()
                            .put(imageObj("/tr_titled_backdrop.jpg", "tr", vote = 9.5, width = 1920))
                            .put(imageObj("/textless_backdrop.jpg", JSONObject.NULL, vote = 4.0, width = 1280)),
                    ),
            )
            .toString()

        val movieDetails = TmdbProvider.parseMovieDetails(movieBody, "en")!!
        assertEquals("/tr_logo.png", movieDetails.logoPath)
        assertEquals("/textless_backdrop.jpg", movieDetails.backdropPath)
        assertEquals("tr", movieDetails.originalLanguage)

        val tvBody = JSONObject()
            .put("id", 202)
            .put("name", "Korean Show")
            .put("original_language", "ko")
            .put(
                "images",
                JSONObject().put(
                    "logos",
                    JSONArray()
                        .put(imageObj("/ru_logo.png", "ru", vote = 9.0, width = 1200))
                        .put(imageObj("/ko_logo.png", "ko", vote = 5.0, width = 800))
                        .put(imageObj("/en_logo.png", "en", vote = 4.0, width = 700)),
                ),
            )
            .toString()

        assertEquals("/en_logo.png", TmdbProvider.parseTvDetails(tvBody, "ar")!!.logoPath)

        val tvRuOnlyBody = JSONObject()
            .put("id", 203)
            .put("name", "Unknown Logo")
            .put("original_language", "ko")
            .put(
                "images",
                JSONObject().put(
                    "logos",
                    JSONArray().put(imageObj("/ru_logo.png", "ru", vote = 9.0, width = 1200)),
                ),
            )
            .toString()

        assertNull(TmdbProvider.parseTvDetails(tvRuOnlyBody, "ar")!!.logoPath)
    }

    @Test
    fun needsOriginalLanguageLogoFetch_checksAllGuardsAndParsesImagesPayload() {
        fun sampleDetails(logoPath: String?, originalLanguage: String?) = MovieDetails(
            tmdbId = 101,
            imdbId = null,
            title = "Sample",
            year = 2024,
            overview = null,
            posterPath = null,
            backdropPath = null,
            rating = null,
            genres = emptyList(),
            cast = emptyList(),
            trailerKey = null,
            logoPath = logoPath,
            originalLanguage = originalLanguage,
        )

        assertTrue(TmdbProvider.needsOriginalLanguageLogoFetch(null, "en-US", sampleDetails(null, "tr")))
        assertFalse(TmdbProvider.needsOriginalLanguageLogoFetch(null, "en-US", sampleDetails("/en.png", "tr")))
        assertFalse(TmdbProvider.needsOriginalLanguageLogoFetch(null, "en-US", sampleDetails(null, "en")))
        assertFalse(TmdbProvider.needsOriginalLanguageLogoFetch(null, "tr-TR", sampleDetails(null, "tr")))
        assertFalse(TmdbProvider.needsOriginalLanguageLogoFetch("tr", "en-US", sampleDetails(null, "tr")))
        assertFalse(TmdbProvider.needsOriginalLanguageLogoFetch(null, "en-US", sampleDetails(null, "xx")))

        val imagesJson = JSONObject().put(
            "logos",
            JSONArray()
                .put(imageObj("/ru.png", "ru", vote = 9.0, width = 1000))
                .put(imageObj("/tr.png", "tr", vote = 5.0, width = 800)),
        ).toString()
        assertEquals("/tr.png", TmdbProvider.parseLogoPathFromImagesPayload(imagesJson, "en", "tr"))
    }

    private fun imageObj(path: String, lang: Any?, vote: Double, width: Int): JSONObject =
        JSONObject()
            .put("file_path", path)
            .put("iso_639_1", lang ?: JSONObject.NULL)
            .put("vote_average", vote)
            .put("width", width)

    private fun detailsJson(
        id: Int,
        isTv: Boolean,
        overview: Any?,
        translations: List<JSONObject>?,
    ): String {
        val root = JSONObject()
            .put("id", id)
            .put(if (isTv) "name" else "title", "Sample Title")
            .put(if (isTv) "first_air_date" else "release_date", "2024-01-15")
            .put("overview", overview)
        if (translations != null) {
            root.put(
                "translations",
                JSONObject().put("translations", JSONArray(translations)),
            )
        }
        return root.toString()
    }

    private fun translationEntry(lang: String, country: String, overview: Any?): JSONObject =
        JSONObject()
            .put("iso_639_1", lang)
            .put("iso_3166_1", country)
            .put("data", JSONObject().put("overview", overview))
}
