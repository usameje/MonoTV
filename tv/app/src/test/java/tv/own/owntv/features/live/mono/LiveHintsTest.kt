package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.vod.mono.hint
import tv.own.owntv.ui.components.mono.MonoHint

class LiveHintsTest {
    private fun programme(start: Long, stop: Long) =
        EpgProgrammeEntity(sourceId = 1, epgChannelId = "c", startMs = start, stopMs = stop, title = "p")

    @Test
    fun aProgrammeSaysWhatItsOkDoes() {
        val now = 1_000L
        assertEquals(MonoHint.WATCH, guideHint(programme(900, 1_100), now, archived = false))
        assertEquals(MonoHint.CATCH_UP, guideHint(programme(800, 900), now, archived = true))
        assertEquals("over, not in the archive", MonoHint.WATCH, guideHint(programme(800, 900), now, archived = false))
        assertEquals(MonoHint.REMIND, guideHint(programme(1_100, 1_200), now, archived = false))
        assertEquals("no programme", MonoHint.WATCH, guideHint(null, now, archived = false))
    }

    @Test
    fun onlyACategoryWithAMenuHasAHint() {
        assertEquals(MonoHint.OPEN, LiveRailItem(LiveKey.Folder(1), title = "News").hint)
        assertEquals(MonoHint.OPEN, LiveRailItem(LiveKey.Custom("1"), title = "Mine").hint)
        for (key in listOf(LiveKey.All, LiveKey.Favorites, LiveKey.History, LiveKey.Catchup)) {
            assertNull("$key", LiveRailItem(key, title = "").hint)
        }
    }

    @Test
    fun onlyTheUsersOwnListsSayHowTheyAreFilled() {
        assertEquals(R.string.live_empty_favorites, emptyListHint(LiveKey.Favorites))
        assertEquals(R.string.live_empty_history, emptyListHint(LiveKey.History))
        assertNull(emptyListHint(LiveKey.All))
        assertNull(emptyListHint(LiveKey.Folder(1)))
    }
}
