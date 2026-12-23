package tv.own.owntv.features.live

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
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
            synchronized(cache) {
                cache.putAll(read + loaded.filter { it.id !in read }.associate { it.id to null })
                found.value = HashMap(cache)
            }
        }
    }

    /** Forget every resolved title: the guide data or the offset moved underneath them. */
    fun clear() {
        synchronized(cache) { cache.clear() }
        found.value = emptyMap()
    }

    private companion object {
        /** Big enough for a large category plus the overlays, small enough not to grow with the catalogue. */
        const val MAX_NOW_PLAYING = 2_000
    }
}
