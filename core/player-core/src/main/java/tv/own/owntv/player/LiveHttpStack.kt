package tv.own.owntv.player

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tv.own.owntv.core.drm.DrmConfig
import tv.own.owntv.core.drm.toMediaDrmConfiguration
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.ManifestType
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.LivePreviewPolicies.CLIP_SIGNATURES
import tv.own.owntv.player.LivePreviewPolicies.HLS_TIMESTAMP_ALIGN_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.HTTP_TOO_MANY_REQUESTS
import tv.own.owntv.player.LivePreviewPolicies.LIVE_CONNECT_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.PROGRESSIVE_LIVE_RETRY_MS
import tv.own.owntv.player.LivePreviewPolicies.RESPONSE_DEADLINE_MS
import tv.own.owntv.player.LivePreviewPolicies.edgeRefusalRetryDelayMs
import tv.own.owntv.player.LivePreviewPolicies.httpStatusOf
import tv.own.owntv.player.LivePreviewPolicies.isDashResponse
import tv.own.owntv.player.LivePreviewPolicies.isHlsResponse
import tv.own.owntv.player.LivePreviewPolicies.retriesOutageForever
import tv.own.owntv.player.LivePreviewPolicies.retryAfterSecs
import tv.own.owntv.player.LivePreviewPolicies.routeFor

@UnstableApi
internal class LiveHttpStack(
    private val streamingHttp: StreamingHttpClient,
    private val mainHandler: () -> Handler,
    private val currentUrl: () -> String?,
    private val currentTune: () -> TuneState,
    private val currentContentKey: () -> String?,
    private val currentDrm: () -> DrmConfig?,
    private val currentManifestType: () -> ManifestType?,
    private val effectiveLiveBufferSecs: () -> Int?,
    private val activeRoute: () -> StreamRoute,
    private val setActiveRoute: (StreamRoute) -> Unit,
    private val isLiveContent: () -> Boolean,
    private val preferSdr: () -> Boolean,
    private val connections: () -> LiveConnections,
    private val connectionOwner: () -> LiveConnections.Owner,
    private val load: () -> LiveConnections.Load,
    private val throughputTracker: () -> ThroughputTracker,
    private val onResponseDeadlineMissed: (String) -> Unit,
    private val onFailTerminally: (String, PlaybackFailure) -> Unit,
) {
    private val activeIsHls: Boolean get() = activeRoute() == StreamRoute.HLS

    /** Consecutive live requests that got no response headers in time (see [ResponseDeadline]). */
    val deadlineMisses = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Whether [ResponseDeadline] applies: only once this tune has shown a picture. Before that a cold
     * restream can take longer than the deadline for the panel to spin it up, and the open watchdogs and
     * the tune's "Give up after" already bound the wait. Volatile because OkHttp's threads read it.
     */
    @Volatile var deadlineArmed = false

    // Effective User-Agent for the current stream; updated per play() call.
    // null = no source UA configured, use DEFAULT_USER_AGENT.
    var currentUa: String = HttpClient.DEFAULT_USER_AGENT
    /** Per-channel HTTP headers for the tuned channel (M3U `#EXTVLCOPT`/`#EXTHTTP`/`#KODIPROP`).
     *  Empty for providers that carry none, which is the usual case. */
    var currentHeaders: Map<String, String> = emptyMap()
    private var dataSourceForUa: String = ""
    private var dataSourceForHeaders: Map<String, String> = emptyMap()
    private var cachedHttpDataSource: OkHttpDataSource.Factory? = null
    private var cachedDefaultFactory: DefaultMediaSourceFactory? = null
    private var cachedHlsCcFactory: HlsMediaSource.Factory? = null
    /** Renewed with every player in `build`, which also drops the cached factories above so none keeps
     *  the old one: a DRM provider cannot be shared between players ([InlineClearKeyDrmProvider]). */
    private var drmProvider = newDrmProvider()
    private fun newDrmProvider() = tv.own.owntv.core.drm.InlineClearKeyDrmProvider(
        OkHttpDataSource.Factory(streamingHttp.client).setUserAgent(HttpClient.DEFAULT_USER_AGENT),
    )

    fun resetDrmProvider() {
        drmProvider = newDrmProvider()
        cachedHttpDataSource = null
    }

    /** A live channel's own request, answered whole with a length: a file, where a stream has none. */
    internal fun mayBeClip(request: okhttp3.Request, response: okhttp3.Response, forTune: TuneState): Boolean {
        val url = currentUrl() ?: return false
        return forTune === currentTune() && response.code == 200 && response.body.contentLength() > 0 && request.header("Range") == null &&
            !TimeshiftServer.isLocal(url) && request.url == url.toHttpUrlOrNull() && !forTune.responseWasHls && !forTune.responseWasDash
    }

    /** Ends the tune when the file is the one other channels got too ([SharedClips]). Loading thread. */
    private fun refuseSharedClip(response: okhttp3.Response, head: ByteArray, forTune: TuneState) {
        val url = currentUrl() ?: return
        // A playlist or a text page has a length too, and channels sharing one live playlist get the same one.
        if (HttpDiagnostics.mediaSignature(head) !in CLIP_SIGNATURES) return
        forTune.fixedLength = true
        val verdict = SharedClips.judge(currentContentKey(), url, response.body.contentLength(), head)
        LiveDiagnosticsLog.event("fixed file instead of a stream: same as another channel=${if (verdict == SharedClips.Verdict.SHARED) "yes" else "no"}")
        if (verdict != SharedClips.Verdict.SHARED) return
        forTune.notSent = true
        response.close()
        mainHandler().post { if (forTune === currentTune()) onFailTerminally("the provider sends a clip in place of this channel", PlaybackFailure.NotSent) }
        throw java.io.IOException("the provider does not send this channel")
    }

    /** Debug-build HTTP probe for provider-side failures. It persists redacted metadata, a
     *  media-signature classification, and — for FAILED responses only — a short scrubbed text prefix of
     *  the error body, which is usually the panel telling us exactly why it refused ("token expired",
     *  "max connections"). Successful bodies are never read. Credentials never appear: URLs go through
     *  [HttpClient.redactUrl], body text additionally has this request's own user/pass/token strings
     *  masked ([textPrefix]), and Authorization/Cookie are logged as presence flags, never values. */
    private val diagnosticHttpClient by lazy {
        streamingHttp.client.newBuilder()
            .connectTimeout(LIVE_CONNECT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            .dns(liveDnsOver(streamingHttp.client.dns))
            .eventListenerFactory { connections().listenerFor(it) }
            .addNetworkInterceptor(
                ResponseDeadline(
                    RESPONSE_DEADLINE_MS,
                    onMissed = { host -> mainHandler().post { onResponseDeadlineMissed(host) } },
                    onAnswered = { deadlineMisses.set(0) },
                    active = { deadlineArmed },
                ),
            )
            .addInterceptor { chain ->
                val startedAt = android.os.SystemClock.elapsedRealtime()
                val request = chain.request()
                // The tune this request was made for: an answer arriving after a zap is the previous
                // channel's, and must not mark the new one.
                val forTune = request.tag(TuneState::class.java) ?: currentTune()
                if (forTune.notSent) throw java.io.IOException("the provider does not send this channel")
                request.tag(LiveConnections.Tag::class.java)?.let(connections()::closeOthers)
                try {
                    val response = chain.proceed(request)
                    forTune.answered = true
                    val finalUrl = response.request.url.toString()
                    if (isHlsResponse(finalUrl, response.header("Content-Type"))) {
                        forTune.responseWasHls = true
                        // The panel — not just this URL — serves HLS behind a `.ts` endpoint. mpv needs to
                        // know that too, or FFmpeg reconnects to the manifest's EOF forever. Learned only
                        // from the channel's own address: this client also fetches variant playlists, and
                        // one of those with no `.m3u8` in its path says nothing about the `.ts` endpoint.
                        val channelUrl = currentUrl()
                        if (channelUrl != null && request.url == channelUrl.toHttpUrlOrNull() &&
                            !LiveStreamQuirks.isExplicitHlsUrl(channelUrl)
                        ) {
                            LiveStreamQuirks.rememberHlsRedirect(channelUrl)
                        }
                    } else if (isDashResponse(finalUrl, response.header("Content-Type"))) {
                        forTune.responseWasDash = true
                        // Panel-wide, exactly as for HLS: every other channel here starts as DASH
                        // instead of repeating this failure and its retry.
                        if (!request.url.toString().substringBefore('?').endsWith(".mpd", ignoreCase = true)) {
                            LiveStreamQuirks.rememberDashRedirect(request.url.toString())
                        }
                    }
                    // A failed body is peeked even with diagnostics off — it carries the one sentence the
                    // error screen can actually show the user ("Channel limit has been reached…"), and a
                    // user hitting that wall has no reason to have turned logging on first.
                    val requested = request.url.toString()
                    val failed = !response.isSuccessful
                    val fixedFile = mayBeClip(request, response, forTune)
                    val prefix = if (failed || fixedFile || LiveDiagnosticsLog.enabled) {
                        runCatching { response.peekBody(564).bytes() }.getOrDefault(byteArrayOf())
                    } else {
                        byteArrayOf()
                    }
                    val failureText = if (failed) HttpDiagnostics.textPrefix(prefix, requested) else ""
                    if (failed) {
                        noteProviderMessage(requested, response.code, response.header("Content-Type"), failureText)
                        // The header that says WHEN to come back is only ever on the response — by the time
                        // the failure reaches [onPlayerError] there is nothing left to read it from.
                        if (response.code == HTTP_TOO_MANY_REQUESTS) {
                            // Every refusal replaces the pending deadline — an over-long one clears it.
                            forTune.providerRetryAfterSecs = retryAfterSecs(response.header("Retry-After"))
                        }
                    }
                    if (LiveDiagnosticsLog.enabled) {
                        // A redirect is invisible in the final URL alone, and it is exactly what decides
                        // whether a segment came from the panel's origin or its CDN.
                        val via = if (requested != finalUrl) {
                            " requested=${HttpClient.redactUrl(requested)}"
                        } else {
                            ""
                        }
                        // For an error the body IS the diagnosis ("token expired", "max connections", a
                        // hotlink-protection page…). Metadata-only for success responses, as before.
                        val body = if (failed) " body=\"$failureText\"" else ""
                        LiveDiagnosticsLog.event(
                            "http_response role=${HttpDiagnostics.requestRole(requested)} code=${response.code} " +
                                "type=${response.header("Content-Type").orEmpty()} " +
                                "length=${response.body.contentLength()} signature=${HttpDiagnostics.mediaSignature(prefix)} " +
                                "server=${response.header("Server").orEmpty()} xcache=${response.header("X-Cache").orEmpty()} " +
                                "age=${response.header("Age").orEmpty()} retryAfter=${response.header("Retry-After").orEmpty()} " +
                                "setCookie=${response.headers("Set-Cookie").size} " +
                                "reqCookie=${request.header("Cookie") != null} reqAuth=${request.header("Authorization") != null} " +
                                "reqRange=${request.header("Range") != null} ua=${request.header("User-Agent").orEmpty()} " +
                                "elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt} " +
                                "url=${HttpClient.redactUrl(finalUrl)}$via$body",
                        )
                    }
                    if (fixedFile) refuseSharedClip(response, prefix, forTune)
                    response
                } catch (t: Throwable) {
                    if (LiveDiagnosticsLog.enabled) {
                        LiveDiagnosticsLog.event(
                            "http_failure type=${t.javaClass.simpleName} message=${HttpClient.redactUrl(t.message.orEmpty())} " +
                                "elapsedMs=${android.os.SystemClock.elapsedRealtime() - startedAt} " +
                                "url=${HttpClient.redactUrl(request.url.toString())}",
                        )
                    }
                    throw t
                }
            }
            .build()
    }

    private fun noteProviderMessage(url: String, code: Int, contentType: String?, text: String) {
        HttpDiagnostics.providerMessage(contentType, text)?.let { LiveStreamQuirks.rememberProviderMessage(url, code, it) }
    }

    /**
     * HLS. Stock policy everywhere except two cases.
     *
     * A live media segment the provider outright refuses (403/404/410). Media3 can only re-issue the
     * identical segment URL, and the traced panel answers 403 to it for as long as the playlist snapshot
     * lives — the default ladder therefore spends ~8 s hammering a URL that will never succeed, drains
     * the buffer and turns a recoverable hiccup into a dead channel. One short retry (a genuine blip),
     * then fatal so [maybeBackOffFromLiveEdge]/the reconnect ladder can act.
     *
     * A live channel that has played and then loses its connection. As for raw TS and DASH
     * ([playedLivePolicy]): Media3's stock count turns a connection failure fatal after three
     * retries, which drops the player to IDLE — measured on a 4K HLS channel, a ~97 s upstream outage
     * blanked the picture 28 s into the stall. Instead, segment and playlist connection failures retry a
     * second apart without turning fatal, so the last frame stays up and the first attempt after the
     * uplink returns is never more than about a second away. The engine's ladder still owns the verdict.
     * An HTTP status is an answer, not an outage, and keeps the stock count.
     */
    internal val edgeRefusalPolicy =
        object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() {
            override fun getMinimumLoadableRetryCount(dataType: Int): Int =
                if (playedHls && (dataType == C.DATA_TYPE_MEDIA || dataType == C.DATA_TYPE_MANIFEST)) {
                    Int.MAX_VALUE
                } else {
                    super.getMinimumLoadableRetryCount(dataType)
                }

            private val playedHls: Boolean
                get() = activeIsHls && isLiveContent() && currentTune().hasPlayed && !currentTune().gaveUp

            override fun getRetryDelayMsFor(
                loadErrorInfo: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo,
            ): Long {
                val status = httpStatusOf(loadErrorInfo.exception)
                val isSegment = loadErrorInfo.mediaLoadData.dataType == C.DATA_TYPE_MEDIA
                if (isSegment && status != null && LiveStreamQuirks.isEdgeRefusal(status)) {
                    return edgeRefusalRetryDelayMs(loadErrorInfo.errorCount)
                }
                val stock = super.getRetryDelayMsFor(loadErrorInfo)
                if (stock == C.TIME_UNSET || !playedHls) return stock
                return if (status != null) {
                    // Answered with a status: the stock three tries, then fatal so the ladder can act.
                    if (loadErrorInfo.errorCount > DEFAULT_MIN_LOADABLE_RETRY_COUNT) C.TIME_UNSET else stock
                } else {
                    minOf(stock, PROGRESSIVE_LIVE_RETRY_MS)
                }
            }
        }

    /**
     * Raw TS (progressive live) and DASH once the channel has played — the two routes the default
     * factory builds. Media3's stock policy turns a connection failure fatal after three retries (six once
     * it has classed a raw TS stream as live), which drops the player to IDLE: a black screen between
     * reconnects (measured on raw TS: an upstream outage of ~3 min blanked the picture at ~50 s, with
     * retries 1–5 s apart). Instead, keep retrying connection-level failures a second apart: the last frame
     * stays up, and the first attempt after the uplink returns is never more than about a second away. The
     * engine's ladder still owns the verdict (`stallWatchdog` → `reconnect` → RECONNECT_GIVE_UP_MS).
     *
     * An HTTP status from the server is an answer, not an outage, and keeps the stock count. Before the
     * first frame everything keeps the stock behaviour, so a channel that never opens still fails fast to
     * the next rung.
     */
    internal val playedLivePolicy =
        object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() {
            override fun getMinimumLoadableRetryCount(dataType: Int): Int =
                if (playedLive && retriesOutageForever(activeRoute(), dataType)) {
                    Int.MAX_VALUE
                } else {
                    super.getMinimumLoadableRetryCount(dataType)
                }

            private val playedLive: Boolean
                get() = (activeRoute() == StreamRoute.PROGRESSIVE || activeRoute() == StreamRoute.DASH) &&
                    isLiveContent() && currentTune().hasPlayed && !currentTune().gaveUp

            override fun getRetryDelayMsFor(
                loadErrorInfo: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo,
            ): Long {
                val stock = super.getRetryDelayMsFor(loadErrorInfo)
                if (stock == C.TIME_UNSET || !playedLive) return stock
                return if (httpStatusOf(loadErrorInfo.exception) != null) {
                    // Answered with a status: the stock count, then fatal so the ladder can act.
                    val stockCount = if (activeRoute() == StreamRoute.DASH) {
                        DEFAULT_MIN_LOADABLE_RETRY_COUNT
                    } else {
                        DEFAULT_MIN_LOADABLE_RETRY_COUNT_PROGRESSIVE_LIVE
                    }
                    if (loadErrorInfo.errorCount > stockCount) C.TIME_UNSET else stock
                } else {
                    minOf(stock, PROGRESSIVE_LIVE_RETRY_MS)
                }
            }
        }

    fun httpDataSourceFor(ua: String): OkHttpDataSource.Factory {
        // Keyed on the headers as well as the UA: the three cached factories bake the data source in,
        // so a channel with its own Referer must not reuse the previous channel's factory.
        if (ua != dataSourceForUa || currentHeaders != dataSourceForHeaders || cachedHttpDataSource == null) {
            // Each request carries the tune it was made for (see the response interceptor).
            val owner = connectionOwner()
            val calls = okhttp3.Call.Factory { request ->
                val forTune = currentTune()
                diagnosticHttpClient.newCall(
                    request.newBuilder().tag(TuneState::class.java, forTune)
                        .tag(LiveConnections.Tag::class.java, LiveConnections.Tag(owner, load())).build(),
                )
            }
            cachedHttpDataSource = OkHttpDataSource.Factory(calls).setUserAgent(ua)
                .setTransferListener(throughputTracker())
                .setDefaultRequestProperties(
                    currentHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) },
                )
            // Raw MPEG-TS (typical Xtream live ".ts"): providers rarely declare caption descriptors in
            // the PMT, so the stock TS extractor never exposes the embedded CEA-608 track.
            // FLAG_OVERRIDE_CAPTION_DESCRIPTORS makes it expose the standard CC1 track regardless; the
            // flag only affects TS — every other format sniffs exactly as before. Passed into the same
            // DefaultMediaSourceFactory that has always handled non-HLS live, so routing is unchanged.
            // The flag alone is NOT enough: DefaultExtractorsFactory passes an empty subtitle-format
            // list to DefaultTsPayloadReaderFactory, and with the override flag that empty list is
            // returned verbatim (= zero CC tracks, even declared ones). The CEA-608 CC1 format must be
            // supplied explicitly via setTsSubtitleFormats.
            // No FLAG_DETECT_ACCESS_UNITS: it makes the H.264 reader split pictures itself, which hands
            // the decoder frames with repeated timestamps; MediaTek (c2.mtk.avc) and V4L2 (c2.v4l2.avc)
            // decoders then show a few frames and freeze while the sound plays on. HEVC is not affected.
            // Not FLAG_ALLOW_NON_IDR_KEYFRAMES either: a feed with no IDR never renders a first frame, and
            // that case already ends on mpv, which plays it.
            val tsFlags = 0
            val cc1 = androidx.media3.common.Format.Builder()
                .setSampleMimeType(androidx.media3.common.MimeTypes.APPLICATION_CEA608)
                .setAccessibilityChannel(1) // CC1 — the standard primary caption channel
                .build()
            cachedDefaultFactory = DefaultMediaSourceFactory(
                cachedHttpDataSource!!,
                androidx.media3.extractor.DefaultExtractorsFactory()
                    .setTsExtractorFlags(
                        androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_OVERRIDE_CAPTION_DESCRIPTORS or tsFlags,
                    )
                    .setTsSubtitleFormats(listOf(cc1)),
            ).setLoadErrorHandlingPolicy(playedLivePolicy)
                .setDrmSessionManagerProvider(drmProvider)
            cachedHlsCcFactory = HlsMediaSource.Factory(cachedHttpDataSource!!)
                .setDrmSessionManagerProvider(drmProvider)
                // Read per playlist load, so the setting needs no cache reset.
                .setPlaylistParserFactory(SdrVariants.ParserFactory { preferSdr() })
                .setExtractorFactory(DefaultHlsExtractorFactory(tsFlags, true))
                // Media3 defaults this to zero, which it documents as an *infinite* timeout: a rendition
                // whose chunk can't be timestamp-aligned with the primary one parks its loading thread in
                // an unbounded wait(), so that track never produces a sample and the player sits in
                // BUFFERING forever with no error to react to. Bound it — a TimeoutException surfaces as a
                // normal load error, which the retry ladder (TS retry, then mpv) can actually act on.
                .setTimestampAdjusterInitializationTimeoutMs(HLS_TIMESTAMP_ALIGN_TIMEOUT_MS)
                .setLoadErrorHandlingPolicy(edgeRefusalPolicy)
            dataSourceForUa = ua
            dataSourceForHeaders = currentHeaders
        }
        return cachedHttpDataSource!!
    }

    /** HLS → caption-aware factory; everything else (raw MPEG-TS, etc.) → default. */
    fun mediaSourceFor(url: String): MediaSource {
        httpDataSourceFor(currentUa) // ensure factories match current UA
        // Live latency: a target live-edge offset for live streams (HLS/DASH). Ignored by
        // progressive/raw-TS sources, so it can only help where it applies. Unset (Balanced) keeps
        // Media3's own default: nothing in the app overrides the user's live latency any more. An earlier
        // attempt to auto-widen it away from a 403-ing live edge was tested and did nothing — the traced
        // panel refuses EVERY segment in its window, not just the newest (see `noteSegmentRefusal`).
        //
        // DO NOT "fix" the LOW = 2 s case by flooring the offset or by adding a playback-speed band.
        // That looks obviously right — a 2 s target is structurally unreachable on a standard playlist
        // (~6 s segments, ≥3-segment hold-back) — and it is wrong. Checked against the Media3 source
        // (`HlsMediaSource.createTimelineForLive` / `updateLiveConfiguration`, release branch):
        //
        //  * The offset we set is NOT raised to the playlist's hold-back. It is used verbatim, clamped
        //    only by `Util.constrainValue(targetLiveOffsetUs, liveEdgeOffsetUs,
        //    playlist.durationUs + liveEdgeOffsetUs)` — i.e. against the window's own bounds only.
        //  * BUT `updateLiveConfiguration` sets `disableSpeedAdjustment` when both playback speeds are
        //    unset AND the playlist carries no `holdBackUs`/`partHoldBackUs`. A plain (non-LL) HLS
        //    playlist has neither and we set neither speed — so Media3 pins playback speed to 1.0 and
        //    never chases the unreachable target. The case the "fix" worries about is already safe.
        //  * Calling `setMinPlaybackSpeed`/`setMaxPlaybackSpeed` to bound the chase would set both
        //    speeds and therefore ENABLE speed adjustment on exactly those playlists, turning a pinned
        //    1.0× into a live-edge chase. The fix would create the bug on the majority of streams.
        //
        // On a genuine LL-HLS playlist (which does publish hold-back) Media3's own defaults already
        // bound the adjustment. Both stream classes are correct as-is; leave this alone unless you have
        // re-read those two methods in the Media3 version we actually ship.
        val targetOffsetSecs = effectiveLiveBufferSecs()
        val item = MediaItem.Builder().setUri(url).apply {
            targetOffsetSecs?.let {
                setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(it * 1000L).build())
            }
            // A protected channel. multiSession is mandatory here: a live stream rotates its
            // content key, so a single session plays for a few minutes and then stops with a licence
            // error. DefaultMediaSourceFactory builds the DrmSessionManager from this.
            currentDrm()?.let { setDrmConfiguration(it.toMediaDrmConfiguration(multiSession = true)) }
        }.build()
        val uri = item.localConfiguration?.uri ?: run {
            setActiveRoute(StreamRoute.PROGRESSIVE)
            return cachedDefaultFactory!!.createMediaSource(item)
        }
        // A channel or panel already caught redirecting `.ts` → manifest goes straight to the HLS factory:
        // without this every channel on it repeats the container-unsupported failure + retry before
        // recovering. Not once this tune has seen that route fail to parse the channel.
        val tune = currentTune()
        val knownHls = !tune.hlsLessonIgnored && LiveStreamQuirks.isKnownHls(url)
        val knownDashHost = LiveStreamQuirks.isKnownDashHost(url)
        val route = routeFor(
            declared = currentManifestType(),
            forceHls = tune.forceHlsForCurrentLoad,
            forceDash = tune.forceDashForCurrentLoad,
            knownHlsHost = knownHls,
            knownDashHost = knownDashHost,
            inferredHls = Util.inferContentType(uri) == C.CONTENT_TYPE_HLS,
        )
        setActiveRoute(route)
        tune.hlsFromHostLesson = route == StreamRoute.HLS && knownHls && !tune.forceHlsForCurrentLoad &&
            currentManifestType() == null && Util.inferContentType(uri) != C.CONTENT_TYPE_HLS
        LiveDiagnosticsLog.event(
            "media_source inferred=${route.logName} declared=${currentManifestType()?.key ?: "-"} " +
                "knownHlsHost=$knownHls knownDashHost=$knownDashHost " +
                "targetOffsetSec=${targetOffsetSecs ?: -1} " +
                "url=${HttpClient.redactUrl(url)}",
        )
        return when (route) {
            StreamRoute.HLS -> cachedHlsCcFactory!!.createMediaSource(item)
            // DASH has no bespoke factory: DefaultMediaSourceFactory builds a DashMediaSource itself
            // once the item names the MPD mime type, and takes the DRM configuration set above with it.
            StreamRoute.DASH -> cachedDefaultFactory!!.createMediaSource(
                item.buildUpon().setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD).build(),
            )
            StreamRoute.PROGRESSIVE -> cachedDefaultFactory!!.createMediaSource(item)
        }
    }

    companion object {
        /** Shared by every live engine in the process, so a last good answer outlives any one client; rebuilt
         *  only if the client's resolver changes. Wraps that resolver, so the custom DNS / DoH setting applies. */
        @Volatile private var liveDns: tv.own.owntv.core.network.BoundedDns? = null

        @Synchronized
        private fun liveDnsOver(delegate: okhttp3.Dns): tv.own.owntv.core.network.BoundedDns =
            liveDns?.takeIf { it.delegate === delegate }
                ?: tv.own.owntv.core.network.BoundedDns(delegate = delegate, log = LiveDiagnosticsLog::event).also { liveDns = it }
    }
}

/**
 * Closes idle pooled connections for every live engine, on one named thread of its own. A thread per
 * stop meant one per Multiview tile when the grid closed; this one is never shared with other work, so
 * an eviction still never queues behind anything but another eviction — the point is to free the
 * provider's session before the next engine asks for the channel. A request for a pool whose eviction is
 * already waiting to run is that same eviction, and is dropped.
 */
internal object HttpEvictor {
    private val waiting = java.util.concurrent.ConcurrentHashMap.newKeySet<StreamingHttpClient>()
    private val thread = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "owntv-http-evict").apply { isDaemon = true }
    }

    fun evict(pool: StreamingHttpClient) {
        if (!waiting.add(pool)) return
        thread.execute {
            // Off the list before evicting: a stop that lands during the eviction gets one of its own.
            waiting.remove(pool)
            runCatching { pool.evictAll() }
                .onFailure { LiveDiagnosticsLog.event("connection pool evict failed: ${it.javaClass.simpleName}") }
        }
    }
}
