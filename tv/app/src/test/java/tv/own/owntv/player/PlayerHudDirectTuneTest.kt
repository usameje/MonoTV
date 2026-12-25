package tv.own.owntv.player

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHudDirectTuneTest {

    @Test
    fun digitsAccumulateAndAutoSubmitAtMaxLength() {
        val state = DirectTuneState()
        val keys = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five)
        assertEquals(MAX_DIRECT_TUNE_DIGITS, keys.size)

        for (i in 0 until 4) {
            assertTrue(state.onKeyEvent(keys[i], KeyEventType.KeyDown))
            assertTrue(state.onKeyEvent(keys[i], KeyEventType.KeyUp))
            assertNull(state.submissionRequest)
        }
        assertEquals("1234", state.digitBuffer)
        assertEquals(TuneOsd.Entry("1234"), state.tuneOsd)
        assertTrue(state.digitsActive)

        val prevTick = state.submissionTick
        assertTrue(state.onKeyEvent(keys[4], KeyEventType.KeyDown))
        assertEquals("", state.digitBuffer)
        assertFalse(state.digitsActive)
        assertEquals(12345, state.submissionRequest)
        assertEquals(prevTick + 1, state.submissionTick)
        assertEquals(TuneOsd.Entry("12345"), state.tuneOsd)
    }

    @Test
    fun enterCenterAndNumpadEnterSubmitImmediatelyWhenDigitsActive() {
        for (submitKey in listOf(Key.Enter, Key.DirectionCenter, Key.NumPadEnter)) {
            val state = DirectTuneState()
            assertFalse(state.onKeyEvent(submitKey, KeyEventType.KeyDown))

            state.onKeyEvent(Key.Four, KeyEventType.KeyDown)
            state.onKeyEvent(Key.Four, KeyEventType.KeyUp)
            state.onKeyEvent(Key.Two, KeyEventType.KeyDown)
            state.onKeyEvent(Key.Two, KeyEventType.KeyUp)

            val prevTick = state.submissionTick
            assertTrue(state.onKeyEvent(submitKey, KeyEventType.KeyDown))
            assertEquals("", state.digitBuffer)
            assertEquals(42, state.submissionRequest)
            assertEquals(prevTick + 1, state.submissionTick)
        }
    }

    @Test
    fun heldKeyDedupIgnoresRepeatDownUntilKeyUpOrClear() {
        val state = DirectTuneState()
        assertTrue(state.onKeyEvent(Key.Seven, KeyEventType.KeyDown))
        assertEquals("7", state.digitBuffer)

        // Held repeat KeyDown is consumed but does not append another digit.
        assertTrue(state.onKeyEvent(Key.Seven, KeyEventType.KeyDown))
        assertEquals("7", state.digitBuffer)

        // KeyUp releases the key so a second press appends.
        assertTrue(state.onKeyEvent(Key.Seven, KeyEventType.KeyUp))
        assertTrue(state.onKeyEvent(Key.Seven, KeyEventType.KeyDown))
        assertEquals("77", state.digitBuffer)

        // Clearing heldDigitKeys (as submission finally does) unsticks a key whose KeyUp was lost.
        state.heldDigitKeys.clear()
        assertTrue(state.onKeyEvent(Key.Seven, KeyEventType.KeyDown))
        assertEquals("777", state.digitBuffer)
    }

    @Test
    fun lookupInFlightConsumesDigitPressesWithoutAppending() {
        val state = DirectTuneState()
        state.lookupInFlight = true
        assertTrue(state.onKeyEvent(Key.Three, KeyEventType.KeyDown))
        assertEquals("", state.digitBuffer)
        assertNull(state.tuneOsd)
    }

    @Test
    fun timeoutSubmitsBufferedDigits() {
        val state = DirectTuneState()
        state.onKeyEvent(Key.One, KeyEventType.KeyDown)
        state.onKeyEvent(Key.Zero, KeyEventType.KeyDown)
        val prevTick = state.submissionTick

        state.onTimeout()

        assertEquals("", state.digitBuffer)
        assertEquals(10, state.submissionRequest)
        assertEquals(prevTick + 1, state.submissionTick)
    }

    @Test
    fun cancelClearsEntrySubmissionOsdAndHeldKeys() {
        val state = DirectTuneState()
        state.onKeyEvent(Key.Nine, KeyEventType.KeyDown)
        state.submissionRequest = 9
        val prevSubTick = state.submissionTick
        val prevOsdTick = state.tuneOsdTick

        state.cancel()

        assertEquals("", state.digitBuffer)
        assertNull(state.submissionRequest)
        assertNull(state.tuneOsd)
        assertTrue(state.heldDigitKeys.isEmpty())
        assertEquals(prevSubTick + 1, state.submissionTick)
        assertEquals(prevOsdTick + 1, state.tuneOsdTick)
    }

    @Test
    fun contextKeyChangeDropsPendingEntryButPreservesTunedFeedback() {
        val state = DirectTuneState()
        val info = DirectTuneChannelInfo(number = 7, name = "News")
        state.applyResult(7, DirectTuneResult.Found(info), "nf", "amb", "fail")
        assertEquals(TuneOsd.Tuned(info), state.tuneOsd)

        // Switching channel after a successful tune must not wipe the Tuned OSD feedback.
        state.onContextKeyChanged()
        assertEquals(TuneOsd.Tuned(info), state.tuneOsd)

        // Pending entry digits ARE dropped together with TuneOsd.Entry.
        state.onKeyEvent(Key.Five, KeyEventType.KeyDown)
        assertEquals(TuneOsd.Entry("5"), state.tuneOsd)
        state.onContextKeyChanged()
        assertEquals("", state.digitBuffer)
        assertNull(state.submissionRequest)
        assertNull(state.tuneOsd)
        assertTrue(state.heldDigitKeys.isEmpty())
    }

    @Test
    fun applyResultMapsAllOutcomes() {
        val state = DirectTuneState()
        val info = DirectTuneChannelInfo(number = 12, name = "Sports")

        state.applyResult(12, DirectTuneResult.Found(info), "not found", "multi", "failed")
        assertEquals(TuneOsd.Tuned(info), state.tuneOsd)

        state.applyResult(12, DirectTuneResult.NotFound(12), "not found", "multi", "failed")
        assertEquals(TuneOsd.Message("12", "not found"), state.tuneOsd)

        state.applyResult(12, DirectTuneResult.Ambiguous(12, 2), "not found", "multi", "failed")
        assertEquals(TuneOsd.Message("12", "multi"), state.tuneOsd)

        state.applyResult(12, DirectTuneResult.Failed(12), "not found", "multi", "failed")
        assertEquals(TuneOsd.Message("12", "failed"), state.tuneOsd)

        state.applyResult(12, DirectTuneResult.Cancelled, "not found", "multi", "failed")
        assertNull(state.tuneOsd)
    }
}
