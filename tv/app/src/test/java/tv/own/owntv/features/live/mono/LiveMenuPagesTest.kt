package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.categorylock.GUARDED_MENU_ACTIONS
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.mono.LiveMenuRow.*
import tv.own.owntv.ui.components.mono.PANEL_FIRST_PAGE_ROWS
import tv.own.owntv.ui.components.mono.PanelPages

class LiveMenuPagesTest {
    private val setUp = listOf(MATCH_GUIDE, TIME_OFFSET, RENAME)

    @Test
    fun aChannelCard() {
        assertEquals(
            PanelPages(listOf(WATCH, FAVORITE, DETAILS, RECORD), listOf(listOf(SCHEDULE, EXTERNAL), setUp, listOf(HIDE))),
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
        assertEquals(listOf(listOf(CATCHUP_JUMP, SCHEDULE, EXTERNAL), setUp + PLAYLIST, listOf(HIDE)), pages.more)
    }

    @Test
    fun theProgrammeOnNow_isWatchedFromItsStartOnTheSecondPage() {
        val pages = liveMenuPages(LiveMenuFacts(LiveMenuTime.NOW, hasProgramme = true, canReplay = true, catchup = true, inGuide = true))
        assertEquals(listOf(WATCH, FAVORITE, DETAILS, RECORD), pages.first)
        assertEquals(listOf(WATCH_FROM_START, CATCHUP_JUMP, SCHEDULE, EXTERNAL), pages.more[0])
        assertEquals(listOf(GO_TO_DAY) + setUp, pages.more[1])
    }

    @Test
    fun theRowsThatChangeAListAskFirst() {
        val keys = LiveMenuRow.entries.mapNotNull { row -> row.changeKey?.let { row to it } }.toMap()
        assertEquals(setOf(RENAME, HIDE, REMOVE_RECENT, MOVE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY), keys.keys)
        assertEquals(GUARDED_MENU_ACTIONS, keys.values.toSet())
    }

    @Test
    fun multiviewIsThereOnlyWhenItIsOn() {
        val on = liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true, multiviewOn = true))
        assertEquals(listOf(SCHEDULE, EXTERNAL, MULTIVIEW), on.more[0])
    }

    @Test
    fun aChannelIsMovedWhereTheListHasAnOrderOfItsOwn() {
        val moving = liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true, canMove = true))
        assertEquals(listOf(listOf(SCHEDULE, EXTERNAL), setUp, listOf(MOVE, MOVE_TO_CATEGORY), listOf(HIDE)), moving.more)
        val own = liveMenuPages(LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true, canMove = true, inOwnCategory = true))
        assertEquals(listOf(MOVE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY), own.more[2])
        assertEquals("the first page is as it was", moving.first, own.first)
        val ordered = listOf(LiveKey.Folder(1), LiveKey.Custom("custom:a"), LiveKey.Favorites, LiveKey.All, LiveKey.History, LiveKey.Catchup)
        assertEquals(listOf(true, true, true, false, false, false), ordered.map { it.hasOwnOrder })
    }

    @Test
    fun thePanelKnowsTheListItWasHeldIn() {
        val overlay = MonoLiveOverlayState()
        val channel = ChannelEntity(id = 1, sourceId = 1, remoteId = "1", name = "One", streamUrl = "")
        overlay.openOptions(channel, null, LiveKey.History)
        assertTrue(overlay.optionsInRecent)
        overlay.openOptions(channel, null, LiveKey.Favorites)
        assertEquals("nothing of the list before", false to LiveKey.Favorites, overlay.optionsInRecent to overlay.optionsList)
    }

    @Test
    fun removeFromRecentlyWatched_isOnlyInThatList() {
        val overlay = MonoLiveOverlayState()
        val channel = ChannelEntity(id = 1, sourceId = 1, remoteId = "1", name = "One", streamUrl = "")
        fun removable(place: LivePlace, chosen: LiveKey, homeRow: LiveKey? = null): Boolean {
            overlay.openOptions(channel, null, heldIn(place, chosen, homeRow))
            return overlay.optionsInRecent
        }
        // The cards and the guide are two views of the same place.
        assertTrue("in the list", removable(LivePlace.LIST, LiveKey.History))
        assertTrue("in Home's row", removable(LivePlace.HOME, LiveKey.All, homeRow = LiveKey.History))
        for (other in listOf(LiveKey.All, LiveKey.Favorites, LiveKey.Catchup, LiveKey.Folder(1), LiveKey.Custom("custom:a"))) {
            assertFalse("$other", removable(LivePlace.LIST, other))
            assertFalse("Home's row $other", removable(LivePlace.HOME, LiveKey.History, homeRow = other))
        }
        assertFalse("a search started there", removable(LivePlace.SEARCH, LiveKey.History, homeRow = LiveKey.History))
    }

    @Test
    fun removeFromRecentlyWatched_isInBothViews() {
        for (guide in listOf(false, true)) for (time in LiveMenuTime.entries) {
            val facts = LiveMenuFacts(time, hasProgramme = guide, inGuide = guide, inRecent = true)
            assertEquals(listOf(REMOVE_RECENT, HIDE), liveMenuPages(facts).more.last())
        }
    }

    @Test
    fun addingToMultiviewSaysWhatCameOfIt() {
        assertEquals(MultiviewAdd.ADDED, multiviewAdd(listOf(1, 2, 3), 4, tiles = 4))
        assertEquals(MultiviewAdd.FULL, multiviewAdd(listOf(1, 2), 4, tiles = 2))
        assertEquals("known before it is full", MultiviewAdd.ALREADY, multiviewAdd(listOf(1, 2), 2, tiles = 2))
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
            val pages = liveMenuPages(
                LiveMenuFacts(
                    time, programme, replay, catchup = true, inGuide = guide, severalPlaylists = true,
                    multiviewOn = true, canMove = true, inOwnCategory = true,
                ),
            )
            val all = pages.first + pages.more.flatten()
            assertEquals("no row twice", all.toSet().size, all.size)
            assertTrue(pages.first.size + 1 <= PANEL_FIRST_PAGE_ROWS)
            assertEquals(HIDE, all.last())
            assertEquals(guide, GO_TO_DAY in all)
            assertTrue(all.containsAll(listOf(WATCH, FAVORITE, RECORD, CATCHUP_JUMP, SCHEDULE, EXTERNAL, MULTIVIEW, PLAYLIST, MOVE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY) + setUp))
        }
    }
}
