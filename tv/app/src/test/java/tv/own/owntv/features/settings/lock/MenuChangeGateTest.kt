package tv.own.owntv.features.settings.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.categorylock.GUARDED_MENU_ACTIONS
import tv.own.owntv.core.categorylock.MenuChangeGuard
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.guardedBy

class MenuChangeGateTest {
    private var ask: MenuChangeGuard.Ask? = MenuChangeGuard.Ask(profileId = 1, pin = "stored", epoch = 0)
    private var stillValid = true
    private var runs = 0
    private val gate = MenuChangeGate({ ask }, { stillValid })

    private fun click(key: String) = MenuAction(key, key) { runs++ }.guardedBy(gate).onClick()

    @Test
    fun nothingToConfirm_runsAtOnce() {
        ask = null
        click("hide")
        assertEquals(1, runs)
        assertNull(gate.pending)
    }

    @Test
    fun hideAndRename_waitForTheConfirmation_andRunOnce() {
        for (key in listOf("hide", "rename")) {
            runs = 0
            click(key)
            assertEquals("$key waits", 0, runs)
            assertNotNull(gate.pending)
            gate.unlocked()
            gate.unlocked()
            assertEquals("$key ran once", 1, runs)
        }
    }

    @Test
    fun cancelled_changesNothing() {
        click("hide")
        gate.dismiss()
        gate.unlocked()
        assertEquals(0, runs)
    }

    @Test
    fun noLongerValid_changesNothing() {
        stillValid = false
        click("rename")
        gate.unlocked()
        assertEquals(0, runs)
        assertNull(gate.pending)
    }

    @Test
    fun everyOtherAction_neverWaits() {
        for (key in listOf("favourite", "mark_watched", "play_trailer")) click(key)
        gate.guarding(null) { runs++ }()
        assertEquals(4, runs)
        assertEquals(emptySet<String>(), setOf("favourite", "mark_watched", "play_trailer") intersect GUARDED_MENU_ACTIONS)
    }
}
