package tv.own.owntv.core.categorylock

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackAccessTest {

    @Test
    fun theProfileComesFirstThenTheLock() = runBlocking {
        assertEquals(PlaybackAccess.ALLOWED, playbackAccess({ true }, { false }))
        assertEquals(PlaybackAccess.LOCKED, playbackAccess({ true }, { true }))
        assertEquals(PlaybackAccess.NOT_FOR_PROFILE, playbackAccess({ false }, { true }))
        assertEquals(PlaybackAccess.NOT_FOR_PROFILE, playbackAccess({ false }, { error("the lock is not read") }))
    }

    @Test
    fun aMenuActionOnASealedCategoryOnlyAsksForThePin() {
        val log = mutableListOf<String>()
        SealedCategoryAction.HIDE.guarded(sealed = true, askPin = { log += "pin for $it" }) { log += "hidden" }
        assertEquals(listOf("pin for HIDE"), log)
        SealedCategoryAction.HIDE.guarded(sealed = false, askPin = { log += "pin" }) { log += "hidden" }
        assertEquals(listOf("pin for HIDE", "hidden"), log)
    }
}
