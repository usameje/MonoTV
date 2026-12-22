package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.vod.mono.canBeManaged
import tv.own.owntv.features.vod.mono.categoryHint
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
        fun hints(key: LiveKey) = LiveRailItem(key, title = "").let { categoryHint(it.canBeManaged) to categoryHint(it.hasLiveMenu) }
        val hold = MonoHint.OPEN
        for (key in listOf(LiveKey.Folder(1), LiveKey.Custom("1"))) assertEquals("$key", hold to hold, hints(key))
        // On Live the built-in lists that can be sorted have a menu too; films and series have none for them.
        for (key in listOf(LiveKey.All, LiveKey.Catchup)) assertEquals("$key", null to hold, hints(key))
        for (key in listOf(LiveKey.Favorites, LiveKey.History)) assertEquals("$key", null to null, hints(key))
    }

    @Test
    fun onlyTheUsersOwnListsSayHowTheyAreFilled() {
        assertEquals(R.string.live_empty_favorites, emptyListHint(LiveKey.Favorites))
        assertEquals(R.string.live_empty_history, emptyListHint(LiveKey.History))
        assertNull(emptyListHint(LiveKey.All))
        assertNull(emptyListHint(LiveKey.Folder(1)))
    }
}
