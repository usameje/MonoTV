package tv.own.owntv.player

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener

/**
 * The stream connections one live engine has open, so a new stream never asks while an old one still holds
 * the provider's only session.
 *
 * Media3 drops the old stream by itself, but not before it asks for the new one, and not at all while its
 * player hangs. Here every request is known with the player and the tune it belongs to: the first request of
 * a new tune closes what is left of the others, and a player that was given up can never open one again.
 */
internal class LiveConnections(private val log: (String) -> Unit, private val nowMs: () -> Long) {

    /** One player's right to open connections. */
    class Owner {
        @Volatile var retired = false
            internal set
    }

    /** One opening of a channel; its first requests are logged, not each piece of a playlist. */
    class Load {
        private val said = java.util.concurrent.atomic.AtomicInteger()
        internal fun mayLog(): Boolean = said.incrementAndGet() <= LOGGED_REQUESTS
    }

    /** Travels with each request: whose it is. */
    class Tag(val owner: Owner, val load: Load)

    private val open = ConcurrentHashMap<Call, Tag>()
    private val changed = Object()

    val openCount: Int get() = open.size

    /**
     * [owner]'s player was given up: its connections close now, and it opens no other. Called on the main thread,
     * so it does not wait; the next request does.
     */
    fun retire(owner: Owner) {
        owner.retired = true
        close("the hung player's connection", waitMs = 0) { it.owner === owner }
    }

    /**
     * Called on the loading thread before a request goes out: closes every connection of another opening or
     * player, and waits a moment for their threads to let go. Cancelling closes the socket at once, so the
     * wait is short and its end is no reason to hold the new channel back.
     */
    fun closeOthers(mine: Tag) {
        if (mine.owner.retired) throw IOException("player given up")
        close("the old connection") { it.owner !== mine.owner || it.load !== mine.load }
    }

    private fun close(what: String, waitMs: Long = WAIT_MS, which: (Tag) -> Boolean) {
        val old = open.filterValues(which).keys
        if (old.isEmpty()) return
        val from = nowMs()
        old.forEach { it.cancel() }
        val until = System.nanoTime() + waitMs * 1_000_000
        synchronized(changed) {
            while (old.any { open.containsKey(it) }) {
                val left = (until - System.nanoTime()) / 1_000_000
                if (left <= 0) break
                changed.wait(left)
            }
        }
        val waiting = old.count { open.containsKey(it) }
        // Closed all the same, and waited for once: a hung player may never confirm, and that must not hold
        // back every later request as well.
        if (waitMs > 0) old.forEach { open.remove(it) }
        log("connection: closed $what count=${old.size} ms=${nowMs() - from}" + if (waiting > 0) " unconfirmed=$waiting" else "")
    }

    /** One per request, as OkHttp wants it. Requests without a [Tag] are not a stream's. */
    fun listenerFor(call: Call): EventListener {
        val tag = call.request().tag(Tag::class.java) ?: return EventListener.NONE
        val from = nowMs()
        return object : EventListener() {
            private var fresh = false

            override fun callStart(call: Call) { open[call] = tag }
            override fun connectStart(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy) { fresh = true }
            override fun connectionAcquired(call: Call, connection: Connection) {
                if (tag.load.mayLog()) log("connection: request sent ms=${nowMs() - from} socket=${if (fresh) "new" else "reused"} open=${open.size}")
            }

            override fun callEnd(call: Call) = ended(call)
            override fun callFailed(call: Call, ioe: IOException) = ended(call)

            private fun ended(call: Call) {
                open.remove(call)
                synchronized(changed) { changed.notifyAll() }
            }
        }
    }

    internal companion object {
        /** The most a channel change is held back by an old connection that does not confirm its end. */
        const val WAIT_MS = 150L
        const val LOGGED_REQUESTS = 3
    }
}
