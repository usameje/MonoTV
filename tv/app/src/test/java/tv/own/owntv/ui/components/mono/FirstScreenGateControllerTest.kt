package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstScreenGateControllerTest {
    @Test
    fun opensOnlyWhenDataAndPicturesFinish() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        val picture = gate.beginPicture()
        gate.setDataReady(true)

        assertFalse(gate.evaluate(500))
        gate.finishPicture(picture)

        assertFalse(gate.evaluate(500))
        assertFalse(gate.evaluate(599))
        assertTrue(gate.evaluate(600))
        assertTrue(gate.isOpened)
    }

    @Test
    fun opensAtHardLimitEvenWhenDataIsNotReady() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.beginPicture()

        assertFalse(gate.evaluate(3_999))
        assertEquals(1L, gate.nextDelayMs(3_999))
        assertTrue(gate.evaluate(4_000))
        assertTrue(gate.isOpened)
    }

    @Test
    fun latePictureBeforeOpeningRestartsSettleDelay() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)

        assertFalse(gate.evaluate(0))
        val latePicture = gate.beginPicture()
        assertFalse(gate.evaluate(500))
        gate.finishPicture(latePicture)

        assertFalse(gate.evaluate(600))
        assertTrue(gate.evaluate(700))
    }

    @Test
    fun finalFailureCountsAsDone() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)
        val failed = gate.beginPicture()

        gate.finishPicture(failed)

        assertFalse(gate.evaluate(0))
        assertTrue(gate.evaluate(100))
    }

    @Test
    fun leavingCompositionCountsAsDone() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)
        val loaded = gate.beginPicture()
        val left = gate.beginPicture()

        gate.finishPicture(loaded)
        gate.finishPicture(left)

        assertEquals(0, gate.pendingCount)
        assertFalse(gate.evaluate(0))
        assertTrue(gate.evaluate(100))
    }

    @Test
    fun neverClosesAfterOpening() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)
        assertTrue(gate.evaluate(4_000))

        gate.setDataReady(false)
        val token = gate.beginPicture()

        assertEquals(FirstScreenGateController.NO_PICTURE_TOKEN, token)
        assertEquals(0, gate.pendingCount)
        assertTrue(gate.evaluate(4_001))
        assertTrue(gate.evaluate(20_000))
    }
}
