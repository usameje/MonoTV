package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.categorylock.GUARDED_MENU_ACTIONS
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.mono.LiveMenuRow.*
import tv.own.owntv.ui.components.mono.PANEL_PAGE_ROWS
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.components.mono.all

class LiveMenuPagesTest {
    private fun row(row: LiveMenuRow, vararg parts: LiveMenuRow) = PanelRow(row, parts.toList())
    private fun rows(vararg rows: LiveMenuRow) = rows.map { PanelRow(it) }

    private val record = row(RECORD, RECORD_NOW, SCHEDULE)
    private val fixGuide = row(FIX_GUIDE, MATCH_GUIDE, TIME_OFFSET)
    private val card = LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = true)

    @Test
    fun aChannelCard() {
        assertEquals(
            PanelPages(rows(WATCH, FAVORITE, DETAILS) + record, listOf(rows(RENAME) + fixGuide, rows(HIDE))),
            liveMenuPages(card),
        )
    }

    @Test
    fun aChannelWithoutAProgrammeHasNoDetails() {
        assertEquals(rows(WATCH, FAVORITE) + record, liveMenuPages(card.copy(hasProgramme = false)).first)
    }

    @Test
    fun aChannelWithAnArchive_goesBackInTimeOnTheSecondPage() {
        assertEquals(rows(CATCHUP_JUMP), liveMenuPages(card.copy(catchup = true)).more.first())
        assertFalse(CATCHUP_JUMP in liveMenuPages(card).all())
    }

    @Test
    fun aProgrammesOwnAction_takesThePlaceOfWatch() {
        fun lead(time: LiveMenuTime, replay: Boolean) = liveMenuPages(card.copy(time = time, canReplay = replay)).first.map { it.row }
        assertEquals(listOf(REMIND, FAVORITE, DETAILS, RECORD), lead(LiveMenuTime.FUTURE, replay = false))
        assertEquals(listOf(WATCH_FROM_START, FAVORITE, DETAILS, RECORD), lead(LiveMenuTime.PAST, replay = true))
        assertEquals("nothing to play it from", WATCH, lead(LiveMenuTime.PAST, replay = false).first())
        assertEquals(WATCH, lead(LiveMenuTime.NOW, replay = true).first())
    }

    @Test
    fun aRecordingIsStoppedDirectly() {
        assertEquals(rows(WATCH, FAVORITE, DETAILS, STOP_RECORDING), liveMenuPages(card.copy(recording = true)).first)
    }

    @Test
    fun inRecentlyWatched_removeTakesThePlaceOfRecord() {
        val pages = liveMenuPages(card.copy(inRecent = true, catchup = true))
        assertEquals(rows(WATCH, FAVORITE, DETAILS, REMOVE_RECENT), pages.first)
        assertEquals("recording is not lost", rows(CATCHUP_JUMP) + record, pages.more.first())
        assertFalse("only there", REMOVE_RECENT in liveMenuPages(card).all())
    }

    @Test
    fun aChannelIsMovedWhereTheListHasAnOrderOfItsOwn() {
        assertEquals(row(MOVE, CHANGE_PLACE, MOVE_TO_CATEGORY), liveMenuPages(card.copy(canMove = true)).more[0][0])
        val own = liveMenuPages(card.copy(canMove = true, inOwnCategory = true))
        assertEquals(row(MOVE, CHANGE_PLACE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY), own.more[0][0])
        assertFalse(MOVE in liveMenuPages(card).all())
        val ordered = listOf(LiveKey.Folder(1), LiveKey.Custom("custom:a"), LiveKey.Favorites, LiveKey.All, LiveKey.History, LiveKey.Catchup)
        assertEquals(listOf(true, true, true, false, false, false), ordered.map { it.hasOwnOrder })
    }

    @Test
    fun theRowsThatChangeAListAskFirst() {
        val keys = LiveMenuRow.entries.mapNotNull { row -> row.changeKey?.let { row to it } }.toMap()
        assertEquals(setOf(RENAME, HIDE, REMOVE_RECENT, CHANGE_PLACE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY, MOVE_ROW), keys.keys)
        assertEquals(GUARDED_MENU_ACTIONS, keys.values.toSet())
    }

    @Test
    fun noPageHasMoreThanFiveRows_everyActionIsThereOnce_hideIsLast() {
        for (time in LiveMenuTime.entries) for (bits in 0 until 128) {
            fun bit(at: Int) = bits shr at and 1 == 1
            // Recently watched has no order of its own, and only the user's own categories have a way out.
            val recent = bit(0)
            val move = bit(1) && !recent
            val facts = LiveMenuFacts(
                time, hasProgramme = bit(2), canReplay = bit(3), catchup = bit(4), recording = bit(5),
                inRecent = recent, canMove = move, inOwnCategory = move && bit(6),
            )
            val pages = liveMenuPages(facts)
            val all = pages.all()
            assertEquals("no row twice", all.toSet().size, all.size)
            assertTrue("$facts", pages.first.size + (if (pages.hasMore) 1 else 0) <= PANEL_PAGE_ROWS)
            assertTrue("$facts", pages.more.flatten().size <= PANEL_PAGE_ROWS)
            assertEquals(HIDE, all.last())
            assertTrue(all.containsAll(listOf(FAVORITE, RENAME, MATCH_GUIDE, TIME_OFFSET)))
            assertEquals(bit(5), STOP_RECORDING in all)
            assertEquals(!bit(5), all.containsAll(listOf(RECORD_NOW, SCHEDULE)))
        }
    }

    @Test
    fun aFavouriteCategorysRowOnHome_movesTheCategoryToo() {
        val facts = LiveMenuFacts(LiveMenuTime.NONE, hasProgramme = false, canMove = true)
        assertFalse(MOVE_ROW in liveMenuPages(facts).all())
        assertTrue(MOVE_ROW in liveMenuPages(facts.copy(inFavouriteRow = true)).all())
        val overlay = MonoLiveOverlayState()
        val channel = ChannelEntity(id = 1, sourceId = 1, remoteId = "1", name = "One", streamUrl = "")
        overlay.openOptions(channel, null, LiveKey.Folder(1), favouriteRow = true)
        assertEquals(LiveKey.Folder(1), overlay.optionsFavouriteRow)
        overlay.openOptions(channel, null, LiveKey.Folder(2))
        assertEquals("nothing of the row before", null, overlay.optionsFavouriteRow)
    }

    @Test
    fun inAFavouriteRowOnHome_moveRowIsOnTheFirstPage_andRecordIsOnTheSecondPage() {
        val pages = liveMenuPages(card.copy(catchup = true, inFavouriteRow = true))
        assertEquals(rows(WATCH, FAVORITE, MOVE_ROW, DETAILS), pages.first)
        assertTrue("at most four rows before More options", pages.first.size <= PANEL_PAGE_ROWS - 1)
        assertEquals(rows(CATCHUP_JUMP) + record, pages.more.first())
        assertFalse(record in pages.first)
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
}
