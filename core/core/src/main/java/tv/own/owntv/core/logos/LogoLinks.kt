package tv.own.owntv.core.logos

import java.util.concurrent.ConcurrentHashMap

/** Small thread-safe memory with two halves: when the young one is full it becomes the old one. */
internal class HalvedMap<K : Any, V : Any>(private val half: Int) {
    @Volatile private var young = ConcurrentHashMap<K, V>()
    @Volatile private var old = ConcurrentHashMap<K, V>()

    operator fun get(key: K): V? = young[key] ?: old[key]?.also { set(key, it) }

    operator fun set(key: K, value: V) {
        if (young.size >= half) synchronized(this) {
            if (young.size >= half) { old = young; young = ConcurrentHashMap() }
        }
        young[key] = value
    }

    fun remove(key: K) { young.remove(key); old.remove(key) }
}

/**
 * What to try when a channel logo's link does not load. Logo links travel through the app as plain texts (cards,
 * player, panels), so the other sources of the same channel are remembered here, by its first link.
 */
object LogoLinks {
    private const val HALF = 8_192
    private val others = HalvedMap<String, List<String>>(HALF)
    private val restingUntil = HalvedMap<String, Long>(HALF)
    internal var clock: () -> Long = { System.nanoTime() / 1_000_000 }

    fun remember(first: String, rest: List<String>) {
        if (others[first] != rest) others[first] = rest
    }

    fun after(url: String): List<String> = others[url].orEmpty()

    /** Do not ask for [link] (a whole link, or a host for all of its links) for the next [ms]. */
    fun rest(link: String, ms: Long) { restingUntil[link] = clock() + ms }

    fun isResting(link: String): Boolean {
        val until = restingUntil[link] ?: return false
        if (clock() < until) return true
        restingUntil.remove(link)
        return false
    }
}
