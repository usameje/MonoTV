package tv.own.owntv.player

import java.util.concurrent.ConcurrentHashMap

/**
 * Whether one load's provider refuses its own media segments: [LiveStreamQuirks.REFUSALS_BEFORE_HANDOFF]
 * different segments answered 403 while not one has ever arrived. Media3 can only ask for the same signed
 * address again, so such a load never plays on ExoPlayer; mpv reads the playlist afresh.
 *
 * Anything else is the normal reconnect's business: a 404 or 410 is a segment that has left the playlist,
 * and a refusal on a load that has delivered a segment or a picture is one bad moment, however many follow.
 */
internal data class SegmentRefusals(
    private val refused: MutableSet<String> = mutableSetOf(),
    @field:Volatile private var delivered: Boolean = false,
) {
    val count: Int get() = refused.size

    /** A media segment arrived, or a picture was shown: from now on this load proves nothing. */
    fun onDelivered() { delivered = true }

    /** A segment was refused. True when this one is new evidence. */
    fun onRefused(segmentUri: String, status: Int): Boolean =
        !delivered && status == HTTP_FORBIDDEN && refused.add(segmentUri)

    /** This load's provider refuses every segment. */
    val proved: Boolean get() = !delivered && refused.size >= LiveStreamQuirks.REFUSALS_BEFORE_HANDOFF

    private companion object {
        const val HTTP_FORBIDDEN = 403
    }
}

/**
 * Which channels open on mpv because their segments are refused to ExoPlayer ([SegmentRefusals]).
 *
 * For this run of the app only, and about one channel until two different ones were refused **and** then
 * really shown by mpv; only then it is about their provider. One bad moment used to send every channel of a
 * provider to mpv for a week, with no way back. Taught by [LiveTuneController] alone, so never by the
 * preview. Keyed by the channel's own address.
 */
object SegmentLessons {
    private val channels = ConcurrentHashMap.newKeySet<String>()
    /** Per provider, the refused channels mpv has shown a picture of. */
    private val shownOnMpv = ConcurrentHashMap<String, MutableSet<String>>()
    private val providers = ConcurrentHashMap.newKeySet<String>()

    private const val CHANNELS_TO_PROVE_PROVIDER = 2

    /** ExoPlayer was refused every segment of [url], and mpv takes over. False when already known. */
    fun remember(url: String): Boolean = channels.add(url)

    /** mpv shows a picture of [url]. True when that has just proved the lesson for the whole provider. */
    fun shownOnMpv(url: String): Boolean {
        if (url !in channels) return false
        val host = LiveStreamQuirks.hostKey(url)
        val shown = shownOnMpv.getOrPut(host) { ConcurrentHashMap.newKeySet() }
        shown += url
        return shown.size >= CHANNELS_TO_PROVE_PROVIDER && providers.add(host)
    }

    /** Whether [url] should open on mpv: its own lesson, or its provider's. */
    fun refuses(url: String): Boolean = url in channels || LiveStreamQuirks.hostKey(url) in providers

    /** mpv failed on [url]: its lesson goes, and its provider's with everything that proved it. False when there was none. */
    fun forget(url: String): Boolean {
        val known = refuses(url)
        val host = LiveStreamQuirks.hostKey(url)
        channels -= url
        providers -= host
        shownOnMpv -= host
        return known
    }

    internal fun clear() {
        channels.clear(); shownOnMpv.clear(); providers.clear()
    }
}
