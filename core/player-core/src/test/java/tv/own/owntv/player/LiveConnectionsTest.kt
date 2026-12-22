package tv.own.owntv.player

import java.io.IOException
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The old connection goes before the new one asks, and never holds a channel change up for long. */
class LiveConnectionsTest {
    private val log = mutableListOf<String>()
    private val connections = LiveConnections({ log += it }, { System.nanoTime() / 1_000_000 })
    private val client = OkHttpClient()

    /** A stream that is open and has not ended yet. */
    private fun open(tag: LiveConnections.Tag): Call = client.newCall(
        Request.Builder().url("http://north.invalid/").tag(LiveConnections.Tag::class.java, tag).build(),
    ).also { connections.listenerFor(it).callStart(it) }

    private fun ms(block: () -> Unit): Long { val from = System.nanoTime(); block(); return (System.nanoTime() - from) / 1_000_000 }

    @Test
    fun `an old connection that never confirms its end costs a moment at most`() {
        val owner = LiveConnections.Owner()
        val old = open(LiveConnections.Tag(owner, LiveConnections.Load()))
        val spent = ms { connections.closeOthers(LiveConnections.Tag(owner, LiveConnections.Load())) }
        assertTrue("closed all the same", old.isCanceled())
        assertTrue("$spent ms", spent in LiveConnections.WAIT_MS - 10..LiveConnections.WAIT_MS + 250)
        assertTrue(LiveConnections.WAIT_MS <= 150)
        val next = ms { connections.closeOthers(LiveConnections.Tag(owner, LiveConnections.Load())) }
        assertTrue("waited for once, not before every request: $next ms", next < LiveConnections.WAIT_MS)
    }

    @Test
    fun `one that ends is not waited for longer`() {
        val owner = LiveConnections.Owner()
        val old = LiveConnections.Tag(owner, LiveConnections.Load())
        val call = client.newCall(Request.Builder().url("http://north.invalid/").tag(LiveConnections.Tag::class.java, old).build())
        val listener = connections.listenerFor(call).also { it.callStart(call) }
        Thread { Thread.sleep(20); listener.callFailed(call, IOException()) }.start()
        connections.closeOthers(LiveConnections.Tag(owner, LiveConnections.Load()))
        assertEquals(0, connections.openCount)
    }

    @Test
    fun `the pieces of one stream do not close each other`() {
        val tag = LiveConnections.Tag(LiveConnections.Owner(), LiveConnections.Load())
        val piece = open(tag)
        connections.closeOthers(tag)
        assertFalse(piece.isCanceled())
    }

    @Test
    fun `a given-up player is closed without waiting and asks for nothing more`() {
        val owner = LiveConnections.Owner()
        val old = open(LiveConnections.Tag(owner, LiveConnections.Load()))
        assertTrue(ms { connections.retire(owner) } < LiveConnections.WAIT_MS)
        assertTrue(old.isCanceled())
        assertThrows(IOException::class.java) { connections.closeOthers(LiveConnections.Tag(owner, LiveConnections.Load())) }
    }
}
