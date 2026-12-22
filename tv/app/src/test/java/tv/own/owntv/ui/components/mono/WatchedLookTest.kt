package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchedLookTest {
    @Test fun finished_isDimmedWithTheCheck_andNoBar() =
        assertEquals(WatchedLook(dimmed = true, check = true, progress = null), watchedLook(finished = true, progress = 1f, focused = false))

    @Test fun finishedInFocus_isBright_andKeepsTheCheck() =
        assertEquals(WatchedLook(dimmed = false, check = true, progress = null), watchedLook(finished = true, progress = 1f, focused = true))

    @Test fun inProgress_isNeverDimmed() {
        for (focused in listOf(true, false)) {
            assertEquals(WatchedLook(dimmed = false, check = false, progress = 0.94f), watchedLook(finished = false, progress = 0.94f, focused = focused))
        }
    }

    @Test fun notStarted_showsNothing() {
        val nothing = WatchedLook(dimmed = false, check = false, progress = null)
        assertEquals(nothing, watchedLook(finished = false, progress = null, focused = false))
        assertEquals(nothing, watchedLook(finished = false, progress = 0f, focused = false))
    }
}
