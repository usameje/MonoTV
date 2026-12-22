package tv.own.owntv.features.details.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.HeroLines
import tv.own.owntv.ui.components.mono.heroTextHeight
import tv.own.owntv.ui.shared.theme.MonoSpacing

class SeriesEpisodeRulesTest {
    private fun ep(season: Int, number: Int) = EpisodeEntity(
        id = season * 1_000L + number, seriesId = 1, seasonNumber = season, episodeNumber = number, name = "e", streamUrl = "u",
    )

    private val show = listOf(ep(0, 1), ep(2, 2), ep(2, 1), ep(1, 1), ep(1, 2), ep(1, 3))

    @Test fun seasons_inBothOrders_specialsLast() {
        assertEquals(listOf(1, 2, 0), seasonsInOrder(show, descending = false))
        assertEquals(listOf(2, 1, 0), seasonsInOrder(show, descending = true))
    }

    @Test fun strip_isOneSeason_ordered_withoutHidden() {
        assertEquals(listOf(1, 2, 3), stripEpisodes(show, 1, false, emptySet()).map { it.episodeNumber })
        assertEquals(listOf(3, 1), stripEpisodes(show, 1, true, setOf(ep(1, 2).id)).map { it.episodeNumber })
    }

    @Test fun nextUp_isTheShowsWhenHere_elseFirstUnwatched_elseFirst() {
        val strip = stripEpisodes(show, 1, descending = true, hidden = emptySet())
        assertEquals(ep(1, 3), seasonNextUp(strip, ep(1, 3).id, setOf(ep(1, 1).id)))
        // The show goes on in season 2: season 1 offers its first unwatched, in watching order.
        assertEquals(ep(1, 2), seasonNextUp(strip, ep(2, 1).id, setOf(ep(1, 1).id)))
        assertEquals(ep(1, 1), seasonNextUp(strip, ep(2, 1).id, strip.map { it.id }.toSet()))
        assertNull(seasonNextUp(emptyList(), null, emptySet()))
    }

    @Test fun focusAfterAnEpisodeIsHidden_goesToTheNextOne_elseThePrevious() {
        assertEquals(3L, episodeAfterLost(listOf(1, 2, 3, 4), lost = 2, now = listOf(1, 3, 4)))
        // "Mark watched up to here" hides several at once.
        assertEquals(4L, episodeAfterLost(listOf(1, 2, 3, 4), lost = 2, now = listOf(4)))
        assertEquals(3L, episodeAfterLost(listOf(1, 2, 3, 4), lost = 4, now = listOf(1, 2, 3)))
        assertNull(episodeAfterLost(listOf(1), lost = 1, now = emptyList()))
    }

    /**
     * The compact header, the season row and the whole strip must be on screen together. 1080p TV: 540 dp at
     * scale 1, and the new interface draws at 0.9 × the UI zoom.
     */
    @Test fun headerSeasonRowAndStripFitTogether() {
        for (zoom in listOf(0.9f, 1f, 1.1f)) for (font in listOf(1f, 1.2f, 1.4f)) {
            val screen = 540f / (zoom * 0.9f)
            val needed = firstViewHeight(font)
            assertTrue("zoom=$zoom font=$font needs $needed of $screen", needed <= screen)
        }
    }

    private fun firstViewHeight(font: Float): Float {
        val s = MonoSpacing()
        val lines = HeroLines(24 * font, 30 * font, 21 * font, 20 * font, 20 * font, 21 * font, 21 * font)
        val header = s.tvSafeVertical.value + heroTextHeight(lines, 56f, 2) + 2f + s.lg.value
        val seasonRow = lines.button + s.sm.value * 2
        // The focused card grows half its lift past its lower edge.
        val strip = s.md.value + CardSizes.landscapeHeight.value * (1 + (CardSizes.FOCUS_SCALE - 1) / 2)
        return header + seasonRow + strip
    }
}
