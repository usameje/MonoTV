package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.mono.splitPanelActions

class MonoVodFactsTest {

    @Test
    fun cardImages_providerFirstWithTmdbAsFallback() {
        assertEquals("own" to "tmdb", monoCardImages("own", "tmdb"))
        assertEquals("own" to null, monoCardImages("own", null))
        assertEquals("tmdb" to null, monoCardImages(null, "tmdb"))
        assertEquals("tmdb" to null, monoCardImages("  ", "tmdb"))
        assertEquals(null to null, monoCardImages("", ""))
    }

    @Test
    fun heroFacts_keepOrderAndSkipWhatIsUnknown() {
        assertEquals(
            listOf("Drama, Crime", "1h 52m", "2025"),
            monoHeroFacts(listOf("Drama", "Crime", "Thriller"), "1h 52m", "2025", ", "),
        )
        assertEquals(listOf("2025"), monoHeroFacts(emptyList(), null, "2025", ", "))
    }

    @Test
    fun heroFacts_joinGenresWithTheLanguagesSeparator() {
        assertEquals(
            listOf("مغامرة، حركة", "2025"),
            monoHeroFacts(listOf("مغامرة", "حركة"), null, "2025", "، "),
        )
    }

    @Test
    fun heroFacts_genresAreTheItemThatShrinks_onlyWhenThereAreGenres() {
        assertEquals(0, monoHeroGenresIndex(listOf("Drama")))
        assertEquals(null, monoHeroGenresIndex(emptyList()))
        assertEquals(null, monoHeroGenresIndex(listOf(" ")))
    }

    @Test
    fun sidePanel_showsFourActionsAndKeepsTheRestBehindMore() {
        val actions = listOf("play_trailer", "favourite", "download", "hide", "tmdb_details", "delete_subtitles")
            .map { MenuAction(it, it) {} }

        val (primary, more) = splitPanelActions(actions, disabled = setOf("delete_subtitles"))

        assertEquals(listOf("tmdb_details", "favourite", "hide"), primary.map { it.key })
        assertEquals(listOf("play_trailer", "download"), more.map { it.key })
    }

    @Test
    fun titleKey_joinsLanguageCopiesOfOneFilm() {
        assertEquals(monoTitleKey(693134, "Dune: Part Two", 2024, "a"), monoTitleKey(693134, "Dune Part Two", null, "b"))
        assertEquals(monoTitleKey(null, "Prisoners", 2013, "a"), monoTitleKey(0, "prisoners", 2013, "b"))
    }
}
