package tv.own.owntv.ui.shared.search

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchStateHelpersTest {

    @Test
    fun visibleSearchSectionsFiltersAndPreservesFixedOrder() {
        val counts = SearchSectionCounts(channels = 3, movies = 0, series = 4, programmes = 2)
        assertEquals(9, counts.total)
        assertFalse(counts.isEmpty)
        assertEquals(
            listOf(SearchSectionKind.SERIES, SearchSectionKind.CHANNELS, SearchSectionKind.PROGRAMMES),
            visibleSearchSections(counts, emptySet()),
        )
        assertEquals(
            listOf(
                SearchSectionKind.SERIES,
                SearchSectionKind.MOVIES,
                SearchSectionKind.CHANNELS,
                SearchSectionKind.PROGRAMMES,
            ),
            visibleSearchSections(SearchSectionCounts(channels = 1, movies = 1, series = 1, programmes = 1), emptySet()),
        )
        assertEquals(
            listOf(SearchSectionKind.SERIES),
            visibleSearchSections(counts, setOf(SearchSectionKind.MOVIES, SearchSectionKind.SERIES)),
        )
    }

    @Test
    fun toggleAndResultKeysWorkAcrossAllKinds() {
        val s1 = toggleSearchFilter(emptySet(), SearchSectionKind.MOVIES)
        assertEquals(setOf(SearchSectionKind.MOVIES), s1)
        assertEquals(emptySet<SearchSectionKind>(), toggleSearchFilter(s1, SearchSectionKind.MOVIES))

        assertEquals("c12", searchResultKey(SearchSectionKind.CHANNELS, 12L))
        assertEquals("m34", searchResultKey(SearchSectionKind.MOVIES, 34L))
        assertEquals("s56", searchResultKey(SearchSectionKind.SERIES, 56L))
        assertEquals("p78-9", searchResultKey(SearchSectionKind.PROGRAMMES, 78L, 9L))

        assertEquals(SearchSectionKind.CHANNELS, sectionOfResultKey("c12"))
        assertEquals(SearchSectionKind.MOVIES, sectionOfResultKey("m34"))
        assertEquals(SearchSectionKind.SERIES, sectionOfResultKey("s56"))
        assertEquals(SearchSectionKind.PROGRAMMES, sectionOfResultKey("p78-9"))
        assertNull(sectionOfResultKey(null))
        assertNull(sectionOfResultKey("x1"))
    }

    @Test
    fun seeAllGridAndProgrammeProgressHelpers() {
        assertTrue(shouldShowSeeAll(totalCount = 21, singleFilterActive = false))
        assertFalse(shouldShowSeeAll(totalCount = 20, singleFilterActive = false))
        assertFalse(shouldShowSeeAll(totalCount = 45, singleFilterActive = true))

        assertEquals(0.5f, computeProgrammeProgress(1500L, 1000L, 2000L))
        assertNull(computeProgrammeProgress(900L, 1000L, 2000L))
        assertNull(computeProgrammeProgress(2100L, 1000L, 2000L))
        assertNull(computeProgrammeProgress(1500L, 2000L, 2000L))

        // At 1185dp - 96dp padding = 1089dp, 144dp posters + 16dp gap fit 6 columns.
        assertEquals(6, gridColumnsForWidth(availableWidthDp = 1089f, cardWidthDp = 144f, gapDp = 16f))
        assertEquals(1, gridColumnsForWidth(availableWidthDp = 100f, cardWidthDp = 144f, gapDp = 16f))
    }

    @Test
    fun formatSearchCountUsesWesternDigitsAndCleanSearchVodTitleStripsPrefixes() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("1,250", formatSearchCount(1250))
        } finally {
            Locale.setDefault(before)
        }

        assertEquals("باب الحارة", cleanSearchVodTitle(null, null, "AR-SHAM: باب الحارة", tmdbWins = true))
        assertEquals("NCIS: Los Angeles", cleanSearchVodTitle(null, "NCIS: Los Angeles", "EN| NCIS: Los Angeles", tmdbWins = false))
        assertEquals("Dune: Part Two", cleanSearchVodTitle("Dune: Part Two", "Dune 2", "4K-OSN+: Dune 2", tmdbWins = true))
    }
}
