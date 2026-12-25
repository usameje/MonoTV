package tv.own.owntv.player

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.stalker.ReconnectUrlProvider
import tv.own.owntv.player.MpvFailurePolicy.STREAM_RECONNECT_OPTIONS
import tv.own.owntv.player.MpvFailurePolicy.streamLavfOptionsFor
import tv.own.owntv.player.MpvTimings.MPV_READ_TIMEOUT_MS

internal class MpvLiveProbes(
    private val streamingHttp: StreamingHttpClient,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val currentUrl: () -> String?,
    private val isLiveContent: () -> Boolean,
    private val loadGeneration: () -> Int,
    private val currentHeaders: () -> Map<String, String>,
    private val effectiveUserAgent: (String) -> String,
    private val reconnectUrlProvider: () -> ReconnectUrlProvider?,
    private val stopMpv: (reason: String, onStopped: () -> Unit) -> Unit,
    private val reloadLive: (url: String) -> Unit,
    private val openHls: (url: String) -> Unit,
    private val showLiveOpenFailure: () -> Unit,
    private val applyMpvVideoQuality: () -> Unit,
    responseStartFetcher: ((url: String, headers: Map<String, String>, userAgent: String) -> LiveStreamQuirks.ResponseStart?)? = null,
    playlistFetcher: ((url: String, headers: Map<String, String>, userAgent: String) -> String?)? = null,
) {
    private val fetchResponseStart = responseStartFetcher ?: ::readResponseStart
    private val fetchPlaylist = playlistFetcher ?: ::readPlaylist

    /** The live client with a short overall bound: the check must finish well inside a normal open. */
    private val eofCheckHttp by lazy {
        streamingHttp.client.newBuilder().callTimeout(EOF_CHECK_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS).build()
    }

    /**
     * FFmpeg hit EOF a few KB into a live `.ts` open and is about to re-read it from [offset]. A panel
     * that redirects `.ts` to a manifest looks exactly like this, and `reconnect_at_eof` would re-read
     * that playlist until the 10 s open timeout. Once per channel, find out what the response really is
     * ([checkEarlyEof]) instead of guessing from the log line. mpv's log thread.
     */
    fun noteEofReconnect(offset: Long) {
        val l = load()
        val url = currentUrl() ?: return
        val loopingTsOpen =
            streamLavfOptionsFor(url, isLiveContent(), LiveStreamQuirks.isHlsUrl(url) && isLiveContent()) != STREAM_RECONNECT_OPTIONS
        val opening = !l.fileLoaded && l.expectingPlayback
        val oneUseLink = reconnectUrlProvider() != null
        if (!LiveStreamQuirks.eofCheckWanted(isLiveContent(), opening, loopingTsOpen, item().eofChecked, oneUseLink)) return
        item().eofChecked = true
        LiveDiagnosticsLog.event("mpv hit EOF at $offset bytes opening a live .ts — checking what the response is")
        val gen = loadGeneration()
        scope.launch { checkEarlyEof(url, gen) }
    }

    /**
     * Stop the looping open, read the start of the same response once, and act on what it is:
     * - a playlist (`#EXTM3U`): learn the redirect ([LiveStreamQuirks.rememberHlsRedirect]) and reopen
     *   the channel as its `.m3u8` sibling — the same URL the ExoPlayer → mpv handover already uses;
     * - MPEG-TS, or no answer: a real feed that ended early — reopen it as before, without a second check;
     * - anything else (an HTML page, an empty body): no picture is coming, so fail now rather than at
     *   the open timeout.
     * The open is stopped first so a one-connection panel is never asked twice at once — and only once
     * mpv has confirmed that stop: while it is still inside the open, its socket may still be up, and the
     * check would be the second connection. Then the channel is simply reopened, behind that stop.
     */
    suspend fun checkEarlyEof(url: String, gen: Int) {
        if (gen != loadGeneration() || currentUrl() != url) return
        load().expectingPlayback = false
        val stopped = kotlinx.coroutines.CompletableDeferred<Unit>()
        stopMpv("live eof check") { stopped.complete(Unit) }
        if (kotlinx.coroutines.withTimeoutOrNull(MPV_READ_TIMEOUT_MS) { stopped.await() } == null) {
            if (gen != loadGeneration() || currentUrl() != url) return
            LiveDiagnosticsLog.event("mpv: the stop for the early-EOF check is not confirmed — reopening without checking")
            reloadLive(url)
            return
        }
        val headers = currentHeaders()
        val userAgent = effectiveUserAgent(url)
        val start = withContext(ioDispatcher) { fetchResponseStart(url, headers, userAgent) }
        if (gen != loadGeneration() || currentUrl() != url) return
        when (start) {
            LiveStreamQuirks.ResponseStart.HLS_PLAYLIST -> {
                LiveStreamQuirks.rememberHlsRedirect(url)
                // The `.m3u8` sibling is what opens next: the END_FILE ladder must not swap it back to `.ts`.
                item().triedAltFormat = true
                LiveDiagnosticsLog.event("mpv: the live .ts is an HLS playlist — reopening as .m3u8")
                // An expiring address is minted afresh, as every reload of one is.
                val base = reconnectUrlProvider()?.let { provider ->
                    withContext(ioDispatcher) { runCatching { provider.freshUrl() }.getOrNull() }
                } ?: url
                if (gen != loadGeneration() || currentUrl() != url) return
                openHls(LiveStreamQuirks.toHlsUrl(base))
            }
            LiveStreamQuirks.ResponseStart.OTHER -> {
                LiveDiagnosticsLog.event("mpv: the live .ts answered neither a stream nor a playlist — failing now")
                showLiveOpenFailure()
            }
            LiveStreamQuirks.ResponseStart.MPEG_TS, null -> {
                LiveDiagnosticsLog.event("mpv: the live .ts is a stream that ended early — reopening")
                reloadLive(url)
            }
        }
    }

    /**
     * The first [EOF_CHECK_BYTES] of [url], classified; null when the request failed or was refused
     * (that says nothing about the format). Same User-Agent and headers as mpv's own request.
     */
    private fun readResponseStart(url: String, headers: Map<String, String>, userAgent: String): LiveStreamQuirks.ResponseStart? =
        runCatching {
            val request = okhttp3.Request.Builder().url(url).apply {
                headers.forEach { (name, value) -> header(name, value) }
                header(USER_AGENT_HEADER, userAgent)
            }.build()
            eofCheckHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val source = response.body.source()
                source.request(EOF_CHECK_BYTES)
                LiveStreamQuirks.classifyResponseStart(source.buffer.readByteArray(minOf(EOF_CHECK_BYTES, source.buffer.size)))
            }
        }.getOrNull()

    /**
     * "Prefer SDR" on mpv. mpv says nothing about a variant's dynamic range, so the master playlist is read
     * here — once, after the file opened — and its SDR variants are matched to mpv's tracks by bandwidth
     * ([SdrVariants.sdrTrackIds]). The picture then moves to the SDR track the Quality rules choose.
     */
    fun preferSdrVariants(url: String, gen: Int, bitrates: Map<Int, Long>) {
        // Not on a one-use link (a Stalker portal's): reading the master again would spend it.
        if (reconnectUrlProvider() != null) return
        val headers = currentHeaders()
        val userAgent = effectiveUserAgent(url)
        scope.launch {
            val playlist = withContext(ioDispatcher) { fetchPlaylist(url, headers, userAgent) } ?: return@launch
            if (gen != loadGeneration() || currentUrl() != url) return@launch
            val ids = SdrVariants.sdrTrackIds(playlist, bitrates) ?: return@launch
            android.util.Log.i(OwnTVPlayer.TAG, "prefer SDR: ${ids.size} of ${bitrates.size} variants are SDR")
            load().sdrTrackIds = ids
            applyMpvVideoQuality()
        }
    }

    /** The playlist text at [url] (at most [PLAYLIST_MAX_BYTES]), or null when the request failed. */
    private fun readPlaylist(url: String, headers: Map<String, String>, userAgent: String): String? =
        runCatching {
            val request = okhttp3.Request.Builder().url(url).apply {
                headers.forEach { (name, value) -> header(name, value) }
                header(USER_AGENT_HEADER, userAgent)
            }.build()
            eofCheckHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val source = response.body.source()
                source.request(PLAYLIST_MAX_BYTES)
                source.buffer.readUtf8(minOf(PLAYLIST_MAX_BYTES, source.buffer.size))
            }
        }.getOrNull()

    private companion object {
        // An early-EOF check reads this much of the response — enough for `#EXTM3U` after a BOM and blank
        // lines — and gives up after this long, well inside the open timeout it replaces.
        const val EOF_CHECK_BYTES = 1024L
        const val EOF_CHECK_TIMEOUT_MS = 3_000L
        // A master playlist that lists HDR and SDR variants is a few kilobytes; this is far past any real one.
        const val PLAYLIST_MAX_BYTES = 256 * 1024L
        const val USER_AGENT_HEADER = "User-Agent"
    }
}
