package tv.own.owntv.player

import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Knows the clip a provider sends in place of a channel it does not have: a file of a fixed length, the same
 * for every such channel. A live channel has no length, so one file for several channels is no channel at all.
 *
 * One finite file alone proves nothing (some real channels are a loop), so it counts only once two channels got
 * the very same one; from then on the first of them is recognised too. Files and channels are kept as hashes,
 * never an address or a name, for [EXPIRY_MS]. Each opening asks the provider afresh: a channel that comes
 * back sends no such file, and nothing here is consulted for it.
 */
object SharedClips {
    /** A longer file is a film or a real loop, whoever gets it. */
    private const val MAX_BYTES = 64L * 1024 * 1024
    private const val MAX_CLIPS = 16
    private const val MAX_CHANNELS = 8
    const val EXPIRY_MS = 7L * 24 * 60 * 60 * 1000

    /** A channel as a clip remembers it: its own key and the address it was asked at, both hashed. */
    internal data class Receiver(val channel: String, val address: String)
    internal class Clip(val receivers: LinkedHashSet<Receiver> = LinkedHashSet(), var seenAt: Long = 0L)

    private val clips = LinkedHashMap<String, Clip>()
    private var save: (() -> Unit)? = null
    internal var clock: () -> Long = System::currentTimeMillis

    /** What a live answer turned out to be. */
    enum class Verdict { NOT_A_FILE, FIRST_SEEN, SHARED }

    /**
     * [channelKey] was answered with [length] bytes beginning with [head]. The key must be the channel's own and
     * stay the same between openings: an address with a token in it would make one channel look like two.
     */
    @Synchronized
    fun judge(channelKey: String?, address: String, length: Long, head: ByteArray): Verdict {
        if (channelKey == null || length !in 1..MAX_BYTES || head.isEmpty()) return Verdict.NOT_A_FILE
        val now = clock()
        clips.values.removeAll { now - it.seenAt >= EXPIRY_MS }
        val me = Receiver(hash(channelKey.toByteArray()), hash(address.toByteArray()))
        val clip = clips.getOrPut(hash(length.toString().toByteArray() + head)) { Clip() }
        // The same channel in two lists, under two ids but one address, is still one channel.
        val shared = clip.receivers.any { it.channel != me.channel && it.address != me.address }
        val known = clip.receivers.any { it.channel == me.channel }
        clip.seenAt = now
        if (!known && clip.receivers.size < MAX_CHANNELS) clip.receivers += me
        while (clips.size > MAX_CLIPS) clips.remove(clips.minBy { it.value.seenAt }.key)
        save?.invoke()
        return if (shared) Verdict.SHARED else Verdict.FIRST_SEEN
    }

    /** Loads what earlier runs learned and keeps every change. Called once, at start-up. */
    fun startPersisting(scope: CoroutineScope, read: suspend () -> String, write: suspend (String) -> Unit) {
        val writing = Mutex()
        val queued = AtomicBoolean()
        scope.launch {
            val stored = decode(runCatching { read() }.getOrDefault(""), clock())
            synchronized(this@SharedClips) {
                stored.forEach { (id, old) ->
                    val clip = clips.getOrPut(id) { old }
                    if (clip !== old) clip.receivers += old.receivers
                }
                save = {
                    if (queued.compareAndSet(false, true)) scope.launch {
                        writing.withLock { queued.set(false); runCatching { write(encode()) } }
                    }
                }
            }
        }
    }

    @Synchronized
    internal fun encode(): String = clips.entries.joinToString("\n") { (id, clip) ->
        "$id\t${clip.seenAt}\t" + clip.receivers.joinToString(",") { "${it.channel}:${it.address}" }
    }

    internal fun decode(text: String, now: Long): Map<String, Clip> = buildMap {
        text.lineSequence().forEach { line ->
            val parts = line.split('\t')
            val at = parts.getOrNull(1)?.toLongOrNull() ?: return@forEach
            if (parts.size != 3 || now - at >= EXPIRY_MS) return@forEach
            val receivers = parts[2].split(',').mapNotNull { r -> r.split(':').takeIf { it.size == 2 }?.let { Receiver(it[0], it[1]) } }
            if (receivers.isNotEmpty()) put(parts[0], Clip(LinkedHashSet(receivers), at))
        }
    }

    /** For tests: as if nothing had ever been learned. */
    @Synchronized
    internal fun forgetAll() { clips.clear(); save = null; clock = System::currentTimeMillis }

    private fun hash(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).take(HASH_BYTES).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

    private const val HASH_BYTES = 12
}
