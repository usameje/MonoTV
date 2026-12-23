package tv.own.owntv.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import tv.own.owntv.core.settings.LiveBuffer

/**
 * How much of a live channel must be buffered before its first picture.
 *
 * With [enabled] a channel starts at [LiveBuffer.FAST_START_MS] instead of [LiveBuffer.DEFAULT_START_MS]. Only
 * that first start is faster: resuming after a stall, a reconnect and the total buffer stay as they were. A
 * chosen "Pre-buffer" wins, and a channel that stalled within [EARLY_STALL_MS] of its first picture starts at
 * the default for the rest of the session ([LiveStreamQuirks.stallsEarly]).
 *
 * The load control keeps the default numbers and is asked per start, so one player serves both kinds of
 * channel. All calls on the main thread; the load control reads [fast] on the playback thread.
 */
@UnstableApi
internal class LiveStartBuffer(private val enabled: Boolean) {

    @Volatile private var fast = false
    private var key: String? = null
    private var firstReadyMs: Long? = null
    private var ownChangeMs: Long? = null

    /** A new channel, known by [key]. [preBuffer]: the user asked for one. */
    fun begin(key: String, preBuffer: Boolean) {
        this.key = key
        firstReadyMs = null
        ownChangeMs = null
        fast = enabled && !preBuffer && !LiveStreamQuirks.stallsEarly(key)
    }

    /** What the start of this channel waits for, on a player built to start at [builtMs]. */
    fun thresholdMs(builtMs: Int): Int = if (fast) minOf(builtMs, LiveBuffer.FAST_START_MS) else builtMs

    /** The channel is ready to play. Whatever opens it again from here on uses the default. */
    fun onReady(nowMs: Long) {
        if (firstReadyMs == null) { firstReadyMs = nowMs; ownChangeMs = null }
        fast = false
    }

    /** We changed the tracks or the surface (sound on for full screen): the short refill after it is no stall. */
    fun onOwnChange(nowMs: Long) { ownChangeMs = nowMs }

    /** It ran out of data after it had played. True when that was early enough to be remembered, once. */
    fun onStall(nowMs: Long): Boolean {
        val channel = key ?: return false
        val since = nowMs - (firstReadyMs ?: return false)
        if (!enabled || since > EARLY_STALL_MS || ownChangeMs?.let { nowMs - it <= OWN_CHANGE_MS } == true) return false
        if (LiveStreamQuirks.stallsEarly(channel)) return false
        LiveStreamQuirks.rememberEarlyStall(channel)
        return true
    }

    fun loadControl(lc: LiveBuffer.LoadControlMs, targetBytes: Int): LoadControl =
        if (!enabled) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(lc.minBufferMs, lc.maxBufferMs, lc.bufferForPlaybackMs, lc.bufferForPlaybackAfterRebufferMs)
                .setTargetBufferBytes(targetBytes)
                .build()
        } else {
            FastStart(lc, targetBytes)
        }

    /** The default control, which also lets a [fast] channel start on less. */
    private inner class FastStart(lc: LiveBuffer.LoadControlMs, targetBytes: Int) : DefaultLoadControl(
        // Every number twice: for a stream and for a local file, the same as the builder's plain setters do.
        DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
        lc.minBufferMs, lc.minBufferMs, lc.maxBufferMs, lc.maxBufferMs,
        lc.bufferForPlaybackMs, lc.bufferForPlaybackMs,
        lc.bufferForPlaybackAfterRebufferMs, lc.bufferForPlaybackAfterRebufferMs,
        targetBytes, false, false, 0, false,
    ) {
        override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
            super.shouldStartPlayback(parameters) ||
                (fast && !parameters.rebuffering && playoutMs(parameters) >= LiveBuffer.FAST_START_MS)

        private fun playoutMs(p: LoadControl.Parameters): Long =
            Util.getPlayoutDurationForMediaDuration(p.bufferedDurationUs, p.playbackSpeed) / 1000
    }

    companion object {
        const val EARLY_STALL_MS = 10_000L
        /** Turning the sound on refills for about 150 ms on the owner's TV. */
        const val OWN_CHANGE_MS = 1_000L
    }
}
