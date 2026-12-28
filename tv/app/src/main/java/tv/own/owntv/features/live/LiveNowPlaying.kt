package tv.own.owntv.features.live

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.SHORT_GUIDE_KEPT_MS
import tv.own.owntv.core.parser.XtEpgEntry

/**
 * The programme on air per channel id, shared by the Live list and the in-player overlays; [lookup] reads
 * the stored guide for a batch of channels.
 *
 * Bounded and least-recently-used: any screen may add to it, and none of them prunes on another's
 * behalf. An earlier version had each caller drop everything outside its own list, which made the
 * Live list and the channel-list overlay evict each other's work every time one opened.
 */
internal class LiveNowPlaying(
    private val scope: CoroutineScope,
    private val lookup: suspend (List<ChannelEntity>) -> Map<Long, XtEpgEntry>,
) {
    private val cache = object : LinkedHashMap<Long, XtEpgEntry?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, XtEpgEntry?>?) = size > MAX_NOW_PLAYING
    }

    /**
     * Channels that were asked about and have no guide are held here as null, so they are not asked
     * again on every append; what the screens read leaves that sentinel out.
     */
    private val found = MutableStateFlow<Map<Long, XtEpgEntry?>>(emptyMap())

    val titles: StateFlow<Map<Long, String>> = found
        .map { all -> buildMap { all.forEach { (id, p) -> if (p != null) put(id, p.title) } } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** [titles] with the programme's start and stop, for the Stage rows' time left and progress. */
    val programmes: StateFlow<Map<Long, XtEpgEntry>> = found
        .map { all -> buildMap { all.forEach { (id, p) -> if (p != null) put(id, p) } } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * Reads only what is missing for [loaded]. A programme that has ended counts as missing: otherwise a
     * list kept open (the in-player channel list) shows it for good.
     */
    fun ensure(loaded: List<ChannelEntity>) {
        if (loaded.isEmpty()) return
        val known = synchronized(cache) { HashMap(cache) }
        val nowMs = System.currentTimeMillis()
        refresh(loaded.filter { ch -> ch.id !in known || known[ch.id]?.let { it.stopMs <= nowMs } == true })
    }

    /** When a channel's guide last had nothing on air, so its provider is not asked at every look. */
    private val nothingAt = ConcurrentHashMap<Long, Long>()

    /**
     * Whether to ask for the programme on air on [channelId]: not while one is known (one that has ended is
     * not), nor for a few minutes after the answer was nothing.
     */
    fun shouldAsk(channelId: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (synchronized(cache) { cache[channelId] }?.let { it.stopMs > nowMs } == true) return false
        return nothingAt[channelId]?.let { nowMs - it >= SHORT_GUIDE_KEPT_MS } != false
    }

    fun foundNothing(channelId: Long, nowMs: Long = System.currentTimeMillis()) {
        nothingAt[channelId] = nowMs
    }

    /**
     * Records a freshly resolved programme for [channelId] (e.g. from `LiveViewModel.nowNext` or
     * provider short-EPG) so `On now` cards immediately reflect it even if an earlier batch query
     * cached `null` before short-EPG finished.
     */
    fun put(channelId: Long, entry: XtEpgEntry) {
        if (entry.title.isBlank()) return
        synchronized(cache) {
            cache[channelId] = entry
            found.value = HashMap(cache)
        }
    }

    /**
     * Reads [loaded] again because the programmes have turned over: called on the minute boundary.
     *
     * Each call runs on its own: the Live list and an overlay over it tick on the same minute, and
     * a shared job let the second call cancel the first, so only one of the two lists turned over.
     */
    fun refresh(loaded: List<ChannelEntity>) {
        if (loaded.isEmpty()) return
        scope.launch {
            val read = runCatching { lookup(loaded) }.getOrDefault(emptyMap())
            val nowMs = System.currentTimeMillis()
            synchronized(cache) {
                for (ch in loaded) {
                    val fetched = read[ch.id]
                    if (fetched != null) {
                        cache[ch.id] = fetched
                    } else {
                        val existing = cache[ch.id]
                        if (existing == null || existing.stopMs <= nowMs) {
                            cache[ch.id] = null
                        }
                    }
                }
                found.value = HashMap(cache)
            }
        }
    }

    /** Forget every resolved title: the guide data or the offset moved underneath them. */
    fun clear() {
        synchronized(cache) { cache.clear() }
        nothingAt.clear()
        found.value = emptyMap()
    }

    private companion object {
        /** Big enough for a large category plus the overlays, small enough not to grow with the catalogue. */
        const val MAX_NOW_PLAYING = 2_000
    }
}
