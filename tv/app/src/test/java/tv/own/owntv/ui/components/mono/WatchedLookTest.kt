package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchedLookTest {
    @Test fun finished_isAFullBar_whereverItStopped() {
        assertEquals(1f, watchedBar(finished = true, progress = 0.95f))
        // Marked watched by hand: no saved position, or one near the start.
        assertEquals(1f, watchedBar(finished = true, progress = null))
        assertEquals(1f, watchedBar(finished = true, progress = 0.1f))
    }

    @Test fun inProgress_isTheRealProgress() = assertEquals(0.94f, watchedBar(finished = false, progress = 0.94f))

    @Test fun notStarted_hasNoBar() {
        assertNull(watchedBar(finished = false, progress = null))
        assertNull(watchedBar(finished = false, progress = 0f))
    }
}
