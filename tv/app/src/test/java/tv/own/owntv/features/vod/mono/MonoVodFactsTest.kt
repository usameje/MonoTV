package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Test

class MonoVodFactsTest {

    @Test
    fun cardImages_tmdbFirstWithProviderAsFallback() {
        assertEquals("tmdb" to "own", monoCardImages("own", "tmdb"))
        assertEquals("own" to null, monoCardImages("own", null))
        assertEquals("own" to null, monoCardImages("own", "  "))
        assertEquals("tmdb" to null, monoCardImages(null, "tmdb"))
        assertEquals("tmdb" to null, monoCardImages("  ", "tmdb"))
        assertEquals(null to null, monoCardImages("", ""))
    }

    @Test
    fun titleFacts_keepOneOrderAndSkipWhatIsUnknown() {
        assertEquals(
            TitleFacts(listOf("2025", "1h 52m", "Drama, Crime"), genresIndex = 2),
            titleFacts("2025", "1h 52m", listOf("Drama", "Crime", "Thriller"), ", "),
        )
        assertEquals(
            TitleFacts(listOf("2025", "1h 52m", "40m left", "Drama"), genresIndex = 3),
            titleFacts("2025", "1h 52m", listOf("Drama"), ", ", timeLeft = "40m left"),
        )
        assertEquals(TitleFacts(listOf("2025"), genresIndex = null), titleFacts("2025", null, listOf(" "), ", "))
        assertEquals(TitleFacts(listOf("Drama"), genresIndex = 0), titleFacts(null, " ", listOf("Drama"), ", "))
    }

    @Test
    fun titleFacts_genresAreOneItemInTheLanguagesOwnList() {
        assertEquals(listOf("2025", "مغامرة، حركة"), titleFacts("2025", null, listOf("مغامرة", "حركة"), "، ").line)
    }

    @Test
    fun titleKey_joinsLanguageCopiesOfOneFilm() {
        assertEquals(monoTitleKey(693134, "Dune: Part Two", 2024, "a"), monoTitleKey(693134, "Dune Part Two", null, "b"))
        assertEquals(monoTitleKey(null, "Prisoners", 2013, "a"), monoTitleKey(0, "prisoners", 2013, "b"))
    }
}
