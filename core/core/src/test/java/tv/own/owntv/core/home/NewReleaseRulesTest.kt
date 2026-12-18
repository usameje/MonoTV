package tv.own.owntv.core.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType

class NewReleaseRulesTest {

    // --- Release year fallback: year > releaseDate > parsedYear ---

    @Test
    fun effectiveYearPrefersExplicitYearOverReleaseDateAndParsedYear() {
        assertEquals(2025, effectiveReleaseYear(2025, "2024-05-01", 2023))
    }

    @Test
    fun effectiveYearFallsBackToReleaseDateWhenYearMissingOrInvalid() {
        assertEquals(2024, effectiveReleaseYear(null, "2024-11-20", 2021))
        assertEquals(2024, effectiveReleaseYear(0, " 2024 ", 2021))
    }

    @Test
    fun effectiveYearFallsBackToParsedYearWhenYearAndReleaseDateMissing() {
        assertEquals(2023, effectiveReleaseYear(null, null, 2023))
        assertEquals(2023, effectiveReleaseYear(null, "unknown", 2023))
        assertNull(effectiveReleaseYear(null, "abc", 1800))
    }

    // --- Cut-off: this year and last year ---

    @Test
    fun isNewReleaseKeepsCurrentAndPreviousYearOnly() {
        assertTrue(isNewRelease(2026, 2026))
        assertTrue(isNewRelease(2025, 2026))
        assertFalse(isNewRelease(2024, 2026))
        assertFalse(isNewRelease(2027, 2026))
        assertFalse(isNewRelease(null, 2026))
    }

    // --- Ordering and limit ---

    @Test
    fun selectNewMoviesOrdersByReleaseYearDescThenAddedAtDescAndCapsAt20() {
        val olderYearNewerAdd = movie(1, year = 2025, addedAt = 9_000L)
        val newerYearOlderAdd = movie(2, year = null, releaseDate = "2026-01-15", addedAt = 1_000L)
        val newerYearNewerAdd = movie(3, year = null, parsedYear = 2026, addedAt = 5_000L)
        val tooOld = movie(4, year = 2024, addedAt = 99_999L)
        val extra = (10L..35L).map { id -> movie(id, year = 2025, addedAt = id) }

        val selected = selectNewMovies(
            listOf(olderYearNewerAdd, newerYearOlderAdd, newerYearNewerAdd, tooOld) + extra,
            currentYear = 2026,
        )

        assertEquals(MAX_NEW_ROW_ITEMS, selected.size)
        assertEquals(listOf(3L, 2L, 1L), selected.take(3).map { it.id })
        assertFalse(selected.any { it.id == 4L })
    }

    @Test
    fun selectNewSeriesUsesSameReleaseYearAndAddedAtOrder() {
        val s1 = series(1, year = 2025, addedAt = 500L)
        val s2 = series(2, releaseDate = "2026-03-01", addedAt = 100L)
        val s3 = series(3, parsedYear = 2024, addedAt = 9_000L)

        val selected = selectNewSeries(listOf(s1, s2, s3), currentYear = 2026)

        assertEquals(listOf(2L, 1L), selected.map { it.id })
    }

    // --- Arabic rule ---

    @Test
    fun isArabicTitleMatchesProviderLanguageOrMainlyArabicLetters() {
        assertTrue(isArabicTitle("AR", "The Movie"))
        assertTrue(isArabicTitle("ar", "Title"))
        assertTrue(isArabicTitle(null, "الهيبة"))
        assertTrue(isArabicTitle(null, "", "مسلسل الاختيار"))
        assertTrue(isArabicTitle(null, "الفيل الأزرق 2"))
        assertFalse(isArabicTitle("EN", "Dune"))
        assertFalse(isArabicTitle(null, "Mission Impossible مترجم"))
        assertFalse(isArabicTitle(null, "2026"))
    }

    @Test
    fun selectNewArabicCombinesAndSortsMoviesAndSeries() {
        val mAr = movie(1, year = 2025, addedAt = 500L, canonicalTitle = "ولاد رزق", providerLanguage = null)
        val sAr = series(2, year = 2026, addedAt = 100L, canonicalTitle = "Al Hayba", providerLanguage = "AR")
        val mEn = movie(3, year = 2026, addedAt = 900L, canonicalTitle = "Dune", providerLanguage = "EN")
        val sOld = series(4, year = 2024, addedAt = 999L, canonicalTitle = "باب الحارة", providerLanguage = "AR")

        val selected = selectNewArabic(listOf(mAr, mEn), listOf(sAr, sOld), currentYear = 2026)

        assertEquals(listOf("series:2", "movie:1"), selected.map { it.stableKey })
    }

    // --- Hidden items, hidden categories, and kids rules ---

    @Test
    fun hiddenAndKidsRulesFilterMoviesAndSeriesConsistently() {
        val adultCat = CategoryEntity(id = 10L, sourceId = 1L, mediaType = MediaType.MOVIE, name = "Adults XXX", remoteId = "10")
        val normalCat = CategoryEntity(id = 11L, sourceId = 1L, mediaType = MediaType.MOVIE, name = "Action", remoteId = "11")
        val hiddenSeriesCat = CategoryEntity(id = 20L, sourceId = 1L, mediaType = MediaType.SERIES, name = "Hidden Cat", remoteId = "20")

        val adultMovie = movie(100, year = 2026, categoryId = 10L)
        val hiddenMovie = movie(101, year = 2026, categoryId = 11L, remoteId = "rm101")
        val visibleMovie = movie(102, year = 2026, categoryId = 11L, remoteId = "rm102")
        val hiddenCatSeries = series(200, year = 2026, categoryId = 20L)
        val visibleSeries = series(201, year = 2026, categoryId = 21L)

        val hiddenSeriesKey = CustomizeKeys.category(hiddenSeriesCat)
        val hidden = HomeHiddenState(
            live = SectionCustomizations(),
            movie = SectionCustomizations(hiddenItems = mapOf(CustomizeKeys.movie(hiddenMovie) to hiddenMovie.name)),
            series = SectionCustomizations(hiddenCategories = setOf(hiddenSeriesKey)),
            liveCats = emptySet(),
            movieCats = AdultCategoryClassifier.hiddenCategoryIds(listOf(adultCat, normalCat), emptySet(), isKidsProfile = true),
            seriesCats = AdultCategoryClassifier.hiddenCategoryIds(listOf(hiddenSeriesCat), setOf(hiddenSeriesKey), isKidsProfile = true),
        )

        val filteredMovies = listOf(adultMovie, hiddenMovie, visibleMovie).filterNot { hidden.hides(it) }
        val filteredSeries = listOf(hiddenCatSeries, visibleSeries).filterNot { hidden.hides(it) }

        assertEquals(listOf(102L), filteredMovies.map { it.id })
        assertEquals(listOf(201L), filteredSeries.map { it.id })
    }

    private fun movie(
        id: Long,
        year: Int? = null,
        releaseDate: String? = null,
        parsedYear: Int? = null,
        addedAt: Long? = null,
        canonicalTitle: String = "Movie $id",
        providerLanguage: String? = null,
        categoryId: Long? = null,
        remoteId: String? = null,
    ) = MovieEntity(
        id = id,
        sourceId = 1L,
        categoryId = categoryId,
        name = canonicalTitle,
        year = year,
        releaseDate = releaseDate,
        parsedYear = parsedYear,
        addedAt = addedAt,
        streamUrl = "http://example.com/m/$id",
        canonicalTitle = canonicalTitle,
        providerLanguage = providerLanguage,
        remoteId = remoteId,
    )

    private fun series(
        id: Long,
        year: Int? = null,
        releaseDate: String? = null,
        parsedYear: Int? = null,
        addedAt: Long? = null,
        canonicalTitle: String = "Series $id",
        providerLanguage: String? = null,
        categoryId: Long? = null,
    ) = SeriesEntity(
        id = id,
        sourceId = 1L,
        categoryId = categoryId,
        name = canonicalTitle,
        year = year,
        releaseDate = releaseDate,
        parsedYear = parsedYear,
        addedAt = addedAt,
        canonicalTitle = canonicalTitle,
        providerLanguage = providerLanguage,
    )
}
