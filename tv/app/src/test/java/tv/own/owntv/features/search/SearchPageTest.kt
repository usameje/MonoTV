package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.dao.ChannelSearchResult
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.library.ChannelCard

class SearchPageTest {

    private val channel = ChannelEntity(id = 7, sourceId = 1, name = "North News", streamUrl = "")
    private val later = EpgProgrammeEntity(id = 3, sourceId = 1, epgChannelId = "n", startMs = 1_000, stopMs = 2_000, title = "Harbour")
    private val results = SearchResults(
        channels = listOf(ChannelSearchResult(channel, null)),
        movies = listOf(MovieEntity(id = 7, sourceId = 1, name = "Harbour", streamUrl = "")),
        programmes = listOf(ProgrammeSearchResult(later, channel)),
    )

    @Test
    fun aShortTextIsNoSearch() {
        assertEquals(SearchStage.START, searchStage("", null))
        assertEquals(SearchStage.START, searchStage(" h ", FoundResults("ha", results)))
    }

    @Test
    fun olderResultsStayUntilTheNewOnesAreThere() {
        assertEquals(SearchStage.LOADING, searchStage("ha", null))
        assertEquals(SearchStage.RESULTS, searchStage("har", FoundResults("ha", results)))
        assertEquals(SearchStage.LOADING, searchStage("har", FoundResults("ha", SearchResults())))
        assertEquals(SearchStage.EMPTY, searchStage("har ", FoundResults("har", SearchResults())))
    }

    @Test
    fun onlyKindsWithResultsHaveARowAndAPill() {
        assertEquals(listOf(SearchKind.MOVIES to 1, SearchKind.LIVE to 1, SearchKind.TV_SHOWS to 1), results.kindCounts())
        assertEquals(SearchKind.LIVE, results.kindOnShow(SearchKind.LIVE))
        assertNull(results.kindOnShow(SearchKind.SERIES))
    }

    @Test
    fun everyCardHasItsOwnKey() {
        val all = results.copy(series = listOf(SeriesEntity(id = 7, sourceId = 1, name = "Harbour Lights")))
        val keys = SearchKind.entries.flatMap { all.cardsOf(it, emptyMap()) }.map { it.key }
        assertEquals(4, keys.toSet().size)
    }

    @Test
    fun aChannelShowsWhatIsOnNow() {
        val card = results.cardsOf(SearchKind.LIVE, mapOf(7L to XtEpgEntry("Morning", null, 10, 20))).single().card as ChannelCard
        assertEquals("Morning", card.programme?.title)
    }

    @Test
    fun okPlaysAChannelButNotForAProgrammeStillToCome() {
        assertTrue(ChannelCard(channel).isOn(0))
        assertFalse(ChannelCard(channel, later).isOn(999))
        assertTrue(ChannelCard(channel, later).isOn(1_000))
    }
}
