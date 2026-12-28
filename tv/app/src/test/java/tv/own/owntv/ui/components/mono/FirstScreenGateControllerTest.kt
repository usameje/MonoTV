package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstScreenGateControllerTest {
    @Test
    fun opensOnlyWhenDataAndPicturesFinish() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.onContent(0)
        val picture = gate.beginPicture()
        gate.setDataReady(true)

        assertFalse(gate.evaluate(500))
        assertEquals(3_500L, gate.nextDelayMs(500))
        gate.finishPicture(picture)

        assertFalse(gate.evaluate(500))
        assertEquals(100L, gate.nextDelayMs(500))
        assertFalse(gate.evaluate(599))
        assertEquals(1L, gate.nextDelayMs(599))
        assertTrue(gate.evaluate(600))
        assertTrue(gate.isOpened)
        assertNull(gate.nextDelayMs(600))
    }

    @Test
    fun opensAtHardLimitEvenWhenDataIsNotReady() {
        val gate = FirstScreenGateController()
        gate.onShown(1_000)
        gate.beginPicture()

        assertFalse(gate.evaluate(10_999))
        assertEquals(1L, gate.nextDelayMs(10_999))
        assertTrue(gate.evaluate(11_000))
        assertTrue(gate.isOpened)
        assertEquals(0, gate.pendingCount)
    }

    /** The first open after an install: the lists alone took almost the whole limit, and the page opened on empty pictures. */
    @Test
    fun picturesHaveTheirOwnLimitAfterSlowLists() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        assertFalse(gate.evaluate(3_900))
        gate.onContent(3_900)
        val picture = gate.beginPicture()
        gate.setDataReady(true)
        assertFalse(gate.evaluate(4_000))
        assertFalse(gate.evaluate(5_400))
        gate.finishPicture(picture)
        assertFalse(gate.evaluate(5_400))
        assertTrue(gate.evaluate(5_500))
    }

    @Test
    fun aSlowPictureServerHoldsThePageForFourSeconds() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.onContent(3_000)
        gate.setDataReady(true)
        gate.beginPicture()
        assertFalse(gate.evaluate(6_999))
        assertTrue(gate.evaluate(7_000))
    }

    @Test
    fun latePictureBeforeOpeningRestartsSettleDelay() {
        val gate = FirstScreenGateController()
        var wakes = 0
        gate.onChanged = { wakes += 1 }
        gate.onShown(0)
        gate.setDataReady(true)
        assertEquals(1, wakes)

        assertFalse(gate.evaluate(0))
        assertFalse(gate.evaluate(50))
        val latePicture = gate.beginPicture()
        assertEquals(2, wakes)
        assertFalse(gate.evaluate(500))
        gate.finishPicture(latePicture)
        assertEquals(3, wakes)

        assertFalse(gate.evaluate(600))
        assertFalse(gate.evaluate(699))
        assertTrue(gate.evaluate(700))
    }

    @Test
    fun dataBecomingUnreadyDuringSettleRestartsSettleDelay() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)
        assertFalse(gate.evaluate(0))
        assertFalse(gate.evaluate(80))

        gate.setDataReady(false)
        assertFalse(gate.evaluate(120))
        gate.setDataReady(true)

        assertFalse(gate.evaluate(120))
        assertFalse(gate.evaluate(219))
        assertTrue(gate.evaluate(220))
    }

    @Test
    fun finalFailureCountsAsDone() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)
        val failed = FirstScreenGatePicture(gate).apply { begin() }

        assertEquals(1, gate.pendingCount)
        failed.done()
        failed.done()

        assertEquals(0, gate.pendingCount)
        assertFalse(gate.evaluate(0))
        assertTrue(gate.evaluate(100))
    }

    @Test
    fun leavingCompositionAndAbandonedRegistrationNeverLeak() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.setDataReady(true)
        val loaded = FirstScreenGatePicture(gate).apply { begin() }
        val left = FirstScreenGatePicture(gate).apply { begin() }
        // Created during a composition that was abandoned before commit: begin() never runs.
        FirstScreenGatePicture(gate)
        // Completed before commit: begin() is ignored.
        FirstScreenGatePicture(gate).apply {
            done()
            begin()
        }

        assertEquals(2, gate.pendingCount)
        loaded.done()
        left.done()

        assertEquals(0, gate.pendingCount)
        assertFalse(gate.evaluate(0))
        assertTrue(gate.evaluate(100))
    }

    @Test
    fun neverClosesAfterOpening() {
        val gate = FirstScreenGateController()
        gate.onShown(0)
        gate.onContent(0)
        gate.setDataReady(true)
        assertTrue(gate.evaluate(4_000))

        gate.setDataReady(false)
        val token = gate.beginPicture()

        assertEquals(FirstScreenGateController.NO_PICTURE_TOKEN, token)
        assertEquals(0, gate.pendingCount)
        assertTrue(gate.evaluate(4_001))
        assertTrue(gate.evaluate(20_000))
    }

    @Test
    fun listenerWakesOnceWhenLastPendingPictureFinishes() {
        val gate = FirstScreenGateController()
        var wakes = 0
        gate.onChanged = { wakes += 1 }
        gate.onShown(0)
        val first = gate.beginPicture()
        val second = gate.beginPicture()
        assertEquals(0, wakes)

        gate.setDataReady(true)
        assertEquals(1, wakes)
        gate.finishPicture(first)
        assertEquals(1, wakes)
        gate.finishPicture(second)
        assertEquals(2, wakes)
    }

    @Test
    fun memoryKeepsOpenedPagesWithinScopeAndResetsOnNewProfileOrPlaylist() {
        val memory = FirstScreenGateMemory()
        val scopeA = 1L to 10L
        val scopeB = 2L to 10L

        assertFalse(memory.isOpened(scopeA, FirstScreenGatePage.FOR_YOU))
        memory.markOpened(scopeA, FirstScreenGatePage.FOR_YOU)
        memory.markOpened(scopeA, FirstScreenGatePage.MOVIES)

        assertTrue(memory.isOpened(scopeA, FirstScreenGatePage.FOR_YOU))
        assertTrue(memory.isOpened(scopeA, FirstScreenGatePage.MOVIES))
        assertFalse(memory.isOpened(scopeA, FirstScreenGatePage.SERIES))

        // Another profile or playlist starts closed, and switching back starts closed too.
        assertFalse(memory.isOpened(scopeB, FirstScreenGatePage.FOR_YOU))
        memory.markOpened(scopeB, FirstScreenGatePage.FOR_YOU)
        assertTrue(memory.isOpened(scopeB, FirstScreenGatePage.FOR_YOU))
        assertFalse(memory.isOpened(scopeA, FirstScreenGatePage.FOR_YOU))
    }
}
