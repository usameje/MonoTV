package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HubReadinessTest {
    @Test
    fun `epoch 0 stays unready and ignores done and reset`() = runBlocking {
        val readiness = HubReadiness()
        readiness.onEpoch(0L)
        readiness.markReset(0L)
        readiness.awaitReset(0L)
        HubPart.entries.forEach { readiness.markDone(it, 0L) }

        assertFalse(readiness.ready.first())
    }

    @Test
    fun `ready only when every part of the current epoch is done`() = runBlocking {
        val readiness = HubReadiness()
        readiness.onEpoch(1L)

        val parts = HubPart.entries
        parts.dropLast(1).forEach { part ->
            readiness.markDone(part, 1L)
            assertFalse(readiness.ready.first())
        }

        readiness.markDone(parts.last(), 1L)
        assertTrue(readiness.ready.first())
    }

    @Test
    fun `a late done of an older epoch is ignored`() = runBlocking {
        val readiness = HubReadiness()
        readiness.onEpoch(2L)
        HubPart.entries.forEach { readiness.markDone(it, 1L) }
        assertFalse(readiness.ready.first())

        HubPart.entries.forEach { readiness.markDone(it, 2L) }
        assertTrue(readiness.ready.first())

        // Stale completion from epoch 1 must not roll back epoch 2.
        readiness.markDone(HubPart.SLIDES, 1L)
        assertTrue(readiness.ready.first())
    }

    @Test
    fun `a new epoch closes readiness until every part finishes again`() = runBlocking {
        val readiness = HubReadiness()
        readiness.onEpoch(1L)
        HubPart.entries.forEach { readiness.markDone(it, 1L) }
        assertTrue(readiness.ready.first())

        readiness.onEpoch(2L)
        assertFalse(readiness.ready.first())

        HubPart.entries.dropLast(1).forEach { readiness.markDone(it, 2L) }
        assertFalse(readiness.ready.first())

        readiness.markDone(HubPart.entries.last(), 2L)
        assertTrue(readiness.ready.first())
    }

    @Test
    fun `awaitReset waits until markReset reaches the requested epoch`() = runBlocking {
        val readiness = HubReadiness()
        val resumed = CompletableDeferred<Unit>()
        val waiter = launch(start = CoroutineStart.UNDISPATCHED) {
            readiness.awaitReset(2L)
            resumed.complete(Unit)
        }

        assertFalse(resumed.isCompleted)
        readiness.markReset(1L)
        assertFalse(resumed.isCompleted)

        readiness.markReset(2L)
        waiter.join()
        assertTrue(resumed.isCompleted)
    }

    @Test
    fun `HubScope normalizes non-positive playlist ids`() {
        assertEquals(HubScope(1L, -1L), HubScope.of(1L, 0L))
        assertEquals(HubScope(1L, -1L), HubScope.of(1L, -1L))
        assertEquals(HubScope(1L, 7L), HubScope.of(1L, 7L))
    }
}
