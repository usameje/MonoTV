package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.categorylock.GUARDED_MENU_ACTIONS
import tv.own.owntv.features.live.mono.LiveMenuRow.*
import tv.own.owntv.ui.components.mono.PANEL_FIRST_PAGE_ROWS
import tv.own.owntv.ui.components.mono.PanelPages

class LiveMenuPagesTest {
    private val setUp = listOf(MATCH_GUIDE, TIME_OFFSET, RENAME)

    @Test
    fun aChannelCard() {
        assertEquals(
            PanelPages(listOf(WATCH, FAVORITE, DETAILS, RECORD), listOf(listOf(SCHEDULE, MULTIVIEW), setUp, listOf(HIDE))),
            liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true)),
        )
    }

    @Test
    fun aChannelInRecentlyWatched_canLeaveIt() {
        val pages = liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true, inRecent = true))
        assertEquals(listOf(REMOVE_RECENT, HIDE), pages.more.last())
        assertEquals("only there", listOf(HIDE), liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true)).more.last())
    }

    @Test
    fun aChannelWithoutAProgrammeHasNoDetails() {
        assertEquals(listOf(WATCH, FAVORITE, RECORD), liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = false)).first)
    }

    @Test
    fun aChannelWithAnArchiveAndSeveralPlaylists() {
        val pages = liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true, catchup = true, severalPlaylists = true))
        assertEquals(listOf(listOf(CATCHUP_JUMP, SCHEDULE, MULTIVIEW), setUp + PLAYLIST, listOf(HIDE)), pages.more)
    }

    @Test
    fun theProgrammeOnNow_isWatchedFromItsStartOnTheSecondPage() {
        val pages = liveMenuPages(LiveMenuFacts(LiveMenuTime.NOW, hasProgramme = true, canReplay = true, catchup = true, inGuide = true))
        assertEquals(listOf(WATCH, FAVORITE, DETAILS, RECORD), pages.first)
        assertEquals(listOf(WATCH_FROM_START, CATCHUP_JUMP, SCHEDULE, MULTIVIEW), pages.more[0])
        assertEquals(listOf(GO_TO_DAY) + setUp, pages.more[1])
    }

    @Test
    fun hideAndRenameAreTheRowsThatChangeTheList() {
        val keys = LiveMenuRow.entries.mapNotNull { row -> row.changeKey?.let { row to it } }.toMap()
        assertEquals(mapOf(RENAME to "rename", HIDE to "hide"), keys)
        assertTrue(GUARDED_MENU_ACTIONS.containsAll(keys.values))
    }

    @Test
    fun anUpcomingProgramme_remindsFirst() {
        val pages = liveMenuPages(LiveMenuFacts(LiveMenuTime.FUTURE, hasProgramme = true, inGuide = true))
        assertEquals(listOf(REMIND, WATCH, DETAILS, RECORD), pages.first)
        assertEquals("the favourite gives up its place", FAVORITE, pages.more[0][0])
    }

    @Test
    fun aPastProgramme_playsFromItsStartFirst_whenItCan() {
        val archived = LiveMenuFacts(LiveMenuTime.PAST, hasProgramme = true, canReplay = true, catchup = true, inGuide = true)
        assertEquals(listOf(WATCH_FROM_START, WATCH, DETAILS, RECORD), liveMenuPages(archived).first)
        val gone = liveMenuPages(archived.copy(canReplay = false, catchup = false))
        assertEquals(listOf(WATCH, FAVORITE, DETAILS, RECORD), gone.first)
    }

    @Test
    fun everyActionIsThereOnce_theFirstPageIsShort_hideIsLast() {
        val yesNo = listOf(true, false)
        for (time in LiveMenuTime.entries) for (replay in yesNo) for (guide in yesNo) for (programme in yesNo) {
            val pages = liveMenuPages(LiveMenuFacts(time, programme, replay, catchup = true, inGuide = guide, severalPlaylists = true))
            val all = pages.first + pages.more.flatten()
            assertEquals("no row twice", all.toSet().size, all.size)
            assertTrue(pages.first.size + 1 <= PANEL_FIRST_PAGE_ROWS)
            assertEquals(HIDE, all.last())
            assertEquals(guide, GO_TO_DAY in all)
            assertTrue(all.containsAll(listOf(WATCH, FAVORITE, RECORD, CATCHUP_JUMP, SCHEDULE, MULTIVIEW, PLAYLIST) + setUp))
        }
    }
}
