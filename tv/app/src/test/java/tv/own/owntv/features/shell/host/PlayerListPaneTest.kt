package tv.own.owntv.features.shell.host

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.features.shell.host.PlayerListMove.AWAY
import tv.own.owntv.features.shell.host.PlayerListMove.BACK
import tv.own.owntv.features.shell.host.PlayerListMove.TOWARD
import tv.own.owntv.features.shell.host.PlayerListPane.CATEGORIES
import tv.own.owntv.features.shell.host.PlayerListPane.CHANNELS
import tv.own.owntv.features.shell.host.PlayerListPane.CLOSED

class PlayerListPaneTest {
    @Test
    fun `the first press opens the channels and the second puts the categories in their place`() {
        assertEquals(CHANNELS, CLOSED.after(TOWARD))
        assertEquals(CATEGORIES, CHANNELS.after(TOWARD))
        assertEquals(CATEGORIES, CATEGORIES.after(TOWARD))
    }

    @Test
    fun `the opposite arrow and Back return the same way, then close`() {
        for (move in listOf(AWAY, BACK)) {
            assertEquals(CHANNELS, CATEGORIES.after(move))
            assertEquals(CLOSED, CHANNELS.after(move))
            assertEquals(CLOSED, CLOSED.after(move))
        }
    }
}
