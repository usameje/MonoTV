package tv.own.owntv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal object LivePreviewPolicies {

    /** The HTTP status behind a load failure, following the cause chain Media3 wraps it in — shared
     *  with the other ExoPlayer engines. */
    fun httpStatusOf(error: Throwable?): Int? = PlayerErrors.httpStatusOf(error)

    /**
     * An error that is about what the stream *contains*, not about the connection to it: an extractor
     * that crashed on the data (`UnexpectedLoaderException` — measured: Media3's AC-3 reader throwing
     * ArrayIndexOutOfBoundsException on corrupt frames), Media3's stuck-player check (video buffered,
     * audio never ready, loading stopped), or a container/format the renderers reject. A reconnect
     * fetches the same content and fails the same way; mpv's demuxer skips damaged frames.
     */
    fun isContentFailure(error: PlaybackException): Boolean {
        if (error.errorCode in PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED..PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        ) return true
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException ||
                cause is androidx.media3.common.util.StuckPlayerException
            ) return true
            cause = cause.cause
        }
        return false
    }

    // A "session still in use" answer is not the network coming back: it would cut the wait short.
    fun isAnswerAfterOutage(error: PlaybackException): Boolean =
        (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
            httpStatusOf(error)?.let { LiveStreamQuirks.isSessionLimit(it) } != true) ||
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW

    /**
     * Whether [error] is "this device has no decoder instance left" rather than "this decoder broke".
     *
     * Android reports it as a decoder-init failure whose diagnostic text names the resource, and the
     * exact words differ per vendor — hence a phrase list rather than an error code. Getting it wrong
     * in either direction is survivable: a missed one falls through to the rebuild retry as before,
     * and a false positive shows an honest sentence about a decoder that was, in fact, unavailable.
     */
    fun isDecoderExhausted(error: PlaybackException): Boolean {
        if (error.errorCode != PlaybackException.ERROR_CODE_DECODER_INIT_FAILED &&
            error.errorCode != PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED
        ) {
            return false
        }
        val text = generateSequence(error.cause) { it.cause }
            .take(MAX_CAUSE_DEPTH)
            .mapNotNull { cause ->
                (cause as? android.media.MediaCodec.CodecException)?.diagnosticInfo ?: cause.message
            }
            .joinToString(" ")
            .lowercase()
        return DECODER_EXHAUSTED_PHRASES.any { it in text }
    }

    /**
     * Whether [error] is the video hardware decoder giving up rather than a stream/network problem.
     * Capability mismatches (`…EXCEEDS_CAPABILITIES`) are deliberately NOT included — a decoder that
     * genuinely can't handle the format will fail identically on a rebuild, so retrying only delays mpv.
     */
    fun isDecoderFailure(error: PlaybackException): Boolean =
        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED

    /**
     * Whether this failure is about the *shape* of the stream, i.e. the only kind a `.ts`⇄`.m3u8` swap
     * could possibly fix.
     *
     * The guard matters more than the retry. A refusal — 403, 429, a session limit — is the panel
     * answering the *account*, and the identical answer waits at every other URL on it, so swapping the
     * extension there just invents a URL that 404s. Traced on a panel that returns 429 "Channel limit
     * has been reached": the ladder read it as a format problem, chased an invented `.ts` endpoint for
     * ~45 s and ended on a screen blaming the channel, while the original URL worked the moment the
     * account's other stream closed.
     */
    fun isFormatFailure(error: PlaybackException): Boolean {
        val http = httpStatusOf(error)
        if (http != null && LiveStreamQuirks.isRequestRefusal(http)) return false
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            -> true
            // The endpoint simply isn't there / isn't served in this form at this address.
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> http == 404 || http == 415
            else -> false
        }
    }

    const val MAX_VOLUME = VolumeBoost.MAX_VOLUME // same ceiling as mpv; 100–150 comes from LoudnessEnhancer

    /**
     * The reconnect ladder's length — the "~2 minutes of blind retrying" the network-restored comment
     * in the class body already describes. That length used to come from [MAX_RECONNECTS] attempts at
     * [RECONNECT_DELAYS_MS], which assumes each attempt fails promptly. During an upstream outage they
     * don't: measured, one stalled DNS lookup (80s) and 15s connect timeouts left the ladder at one
     * attempt after 2.5 minutes — so neither a verdict nor a recovery. Timing it keeps the 2 minutes
     * true however slowly the attempts fail.
     */
    const val RECONNECT_GIVE_UP_MS = 2 * 60_000L
    /** Between asks while a panel still counts a dropped session (see the after-playing branch of onPlayerError). */
    const val SESSION_BUSY_RETRY_MS = 10_000L
    /** Connect timeout for live streams. A live server answers in well under a second; 15s (the app's
     *  default) left each reconnect during an outage waiting that long for every attempt. 5s still
     *  allows three SYNs (0, 1 and 3s). */
    const val LIVE_CONNECT_TIMEOUT_MS = 5_000L
    /** Response headers per hop (see [ResponseDeadline]). Healthy panels and media servers measured
     *  up to 1.6 s; a silent one never answered. */
    const val RESPONSE_DEADLINE_MS = 4_000L
    /** How long a [LivePreviewEngine.play] after a 4K release waits for its new surface before starting anyway. Measured
     *  on the TCL: the replacement arrived 2.3 s after the release when opening full screen. */
    const val FRESH_SURFACE_WAIT_MS = 5_000L
    /** What a filler clip can be: a media file, never a playlist or a page. */
    val CLIP_SIGNATURES = setOf("mpeg-ts", "mp4", "matroska", "mpeg-ps")
    /** A picture this young may not be on the surface yet. */
    const val PICTURE_SETTLE_MS = 120L
    /** Silence after which a player is not waited for: on a zap (a decoder may take its time to start), and
     *  where waiting would block the main thread. */
    const val HANGING_ON_ZAP_MS = 1_000L
    const val HANGING_ON_SURFACE_MS = 500L
    const val SURFACE_WAIT_MS = 800L
    /** Given-up players that may hang at the same time; more would only fill the memory. */
    const val MAX_RETIRED = 3
    /** One health line in this many polls, about every 30 seconds. */
    const val HEALTH_LOG_EVERY = 12
    /** Consecutive missed deadlines before a played HLS channel rejoins through the panel. */
    const val HLS_DEADLINE_MISSES_TO_RECONNECT = 2
    const val MAX_RECONNECTS = 8        // ~consecutive failures before giving up (HUD Retry then)
    /** Content failures after playing (see [isContentFailure]) before the stream is ExoPlayer's no
     *  longer: one may be a corrupt moment that a reconnect skips past, two is the stream. */
    const val CONTENT_FAILURE_LIMIT = 2
    /** Bytes this recent mean a stream is already coming back (see [LivePreviewEngine.receivingData]). */
    const val RECENT_BYTES_MS = 2_000L
    /** How often a played live channel retries a connection failure (see `playedLivePolicy`,
     *  `edgeRefusalPolicy`). */
    const val PROGRESSIVE_LIVE_RETRY_MS = 1_000L

    /**
     * Which loads `playedLivePolicy` retries through an outage once the channel has played. Raw TS: its
     * one long request — not keyed on DATA_TYPE_MEDIA_PROGRESSIVE_LIVE alone, because Media3 only learns
     * a stream is live once it has parsed some of it, and a reconnect that cannot connect never gets
     * that far (measured: plain DATA_TYPE_MEDIA with the stock three retries still blanked the screen).
     * DASH: its segments and the MPD it refreshes, whose fatal failure blanks a live channel the same way.
     */
    fun retriesOutageForever(route: StreamRoute, dataType: Int): Boolean = when (route) {
        StreamRoute.PROGRESSIVE -> dataType == C.DATA_TYPE_MEDIA || dataType == C.DATA_TYPE_MEDIA_PROGRESSIVE_LIVE
        StreamRoute.DASH -> dataType == C.DATA_TYPE_MEDIA || dataType == C.DATA_TYPE_MANIFEST
        StreamRoute.HLS -> false
    }
    /** Playback must hold this long before the reconnect ladder is considered recovered. */
    const val HEALTHY_MS = 60_000L

    /**
     * The reconnect backoff ladder, in milliseconds. The old rule — `1500 * n` capped at 4 s — hammered
     * a dead feed eight times inside ~26 s and gave up, so a router reboot or a provider restart that
     * takes a minute always ended in "Lost connection". These steps span the ladder over ~35 s and
     * then hold at the last one, which comfortably outlives a typical blip.
     */
    private val RECONNECT_DELAYS_MS = longArrayOf(1_500L, 3_000L, 6_000L, 10_000L, 15_000L)

    /**
     * Delay before reconnect attempt [attempt] (1-based, as [TuneState.retryCount] is post-increment). Attempts
     * past the ladder repeat its final step. Pure, so the schedule is unit-testable.
     */
    fun reconnectDelayMs(attempt: Int): Long =
        RECONNECT_DELAYS_MS[(attempt - 1).coerceIn(0, RECONNECT_DELAYS_MS.lastIndex)]

    /** HLS already performs request-level retries. Once a forbidden segment becomes fatal, fetch a
     * fresh manifest promptly instead of adding the generic outage ladder's 3–15 second UI freeze. */
    fun hlsHttpReconnectDelayMs(attempt: Int): Long =
        reconnectDelayMs(attempt).coerceAtMost(HLS_HTTP_RECONNECT_MAX_MS)

    /**
     * Which media source opens this load — the one decision, made in one place, from everything
     * known about the stream.
     *
     * Precedence, most specific evidence first:
     *
     *  1. **[forceHls] / [forceDash]** — a discovery made by *this very load* failing. These
     *     outrank everything, including a declaration, because they are the only inputs backed by
     *     an observed failure of the alternative. They are mutually exclusive in practice: each is
     *     set by its own one-shot rung, and the rung that sets one clears the other's evidence.
     *  2. **[declared]** — what the playlist said about this channel. More specific than anything
     *     inferred, and more specific than a lesson learned from a *different* channel on the same
     *     panel. `ism` deliberately falls through: `media3-exoplayer-smoothstreaming` is not a
     *     dependency, so routing it anywhere would only swap one failure for another.
     *  3. **[knownDashHost] / [knownHlsHost]** — a panel-wide lesson from some other channel here.
     *     DASH is tested first: a panel caught serving MPDs is the more specific finding, since the
     *     HLS lesson is also set by any plain `.m3u8` URL on the same host.
     *  4. **[inferredHls]** — Media3's own guess from the URL's extension.
     *
     * Everything else is progressive, which is the raw-MPEG-TS path the majority of Xtream live
     * runs on and the behaviour every channel had before v43.
     */
    fun routeFor(
        declared: tv.own.owntv.core.player.ManifestType?,
        forceHls: Boolean,
        forceDash: Boolean,
        knownHlsHost: Boolean,
        knownDashHost: Boolean,
        inferredHls: Boolean,
    ): StreamRoute = when {
        forceHls -> StreamRoute.HLS
        forceDash -> StreamRoute.DASH
        declared == tv.own.owntv.core.player.ManifestType.MPD -> StreamRoute.DASH
        declared == tv.own.owntv.core.player.ManifestType.HLS -> StreamRoute.HLS
        knownDashHost -> StreamRoute.DASH
        knownHlsHost || inferredHls -> StreamRoute.HLS
        else -> StreamRoute.PROGRESSIVE
    }

    fun isHlsResponse(url: String, contentType: String?): Boolean {
        val type = contentType.orEmpty().substringBefore(';').trim().lowercase()
        return type == "application/x-mpegurl" || type == "application/vnd.apple.mpegurl" ||
            url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
    }

    /**
     * Whether the very last rung — the panel's own `direct_source` address — is worth one attempt.
     *
     * Deliberately conservative, because this field is the reason every other client ignores it:
     * panels build it from the streaming server's configured domain and fall back to its raw IP, so
     * a misconfigured panel or load balancer publishes an address reachable only inside their own
     * network. It is therefore never tuned first and never replaces [ChannelEntity.streamUrl] —
     * reached only here, once, after every other rung is spent, where the alternative is an error
     * screen. Used that way it can only add channels, never take one away.
     *
     * [httpStatus] guards the same trap [isFormatFailure] documents: a panel answering 429
     * "Channel limit has been reached" is refusing the *request*, not the address, and a different
     * URL cannot answer it — chasing one would only burn seconds before the same error.
     */
    fun shouldTryDirectSource(
        directSource: String?,
        currentUrl: String?,
        alreadyTried: Boolean,
        httpStatus: Int?,
    ): Boolean {
        if (alreadyTried) return false
        val candidate = directSource?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (candidate == currentUrl) return false
        if (!candidate.startsWith("http://", ignoreCase = true) &&
            !candidate.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }
        if (httpStatus != null && LiveStreamQuirks.isRequestRefusal(httpStatus)) return false
        return true
    }

    /**
     * The DASH twin of [isHlsResponse], read off the response the request actually ended at.
     *
     * This is the only container signal available for a stream nothing declares — a Stalker portal
     * hands back its own `cmd` and an Xtream live URL is one we build ourselves, so neither can
     * carry a `manifest_type`. It is also what rescued the reported channel: the submitted URL was
     * `…/live/mpd/173` with no extension, and the redirect landed on `…/render.mpd`.
     *
     * The path is tested before the query deliberately, the same way [isHlsResponse] does it: a
     * signed manifest URL carries its token as a parameter after the extension.
     */
    fun isDashResponse(url: String, contentType: String?): Boolean {
        val type = contentType.orEmpty().substringBefore(';').trim().lowercase()
        return type == "application/dash+xml" || type == "video/vnd.mpeg.dash.mpd" ||
            url.substringBefore('?').endsWith(".mpd", ignoreCase = true)
    }

    /** A segment URL a live playlist has already refused does not become valid by asking again at
     *  the same URL — with a signed, expiring token it provably never can. One quick retry covers a
     *  genuine blip, then let it go fatal so the mpv handoff can act instead of burning ~8 s on the
     *  stock ladder while the buffer drains. */
    fun edgeRefusalRetryDelayMs(errorCount: Int): Long =
        if (errorCount <= 1) EDGE_REFUSAL_RETRY_MS else C.TIME_UNSET

    private const val HLS_HTTP_RECONNECT_MAX_MS = 1_500L
    const val EDGE_REFUSAL_RETRY_MS = 500L

    /** "Too many requests" — a panel deferring the channel, not refusing it (see
     *  `maybeBackOffForProvider`). */
    const val HTTP_TOO_MANY_REQUESTS = 429

    /** Ceiling on a `Retry-After` we will actually sit through. Past a minute a countdown reads as a
     *  hang, and the honest error screen (with its Retry button) serves the user better. */
    const val MAX_RETRY_AFTER_SECS = 60

    /** Automatic 429 waits per tune, so a panel whose slot never frees can't keep the channel spinning
     *  indefinitely. Five covers the real case — one stream released a few seconds late — many times over. */
    const val MAX_PROVIDER_BACKOFFS = 5

    /** Below this a provider's "first sentence" is a fragment ("Sorry.", "Error."), not an explanation,
     *  so the whole message is kept instead. */
    const val MIN_PROVIDER_SENTENCE = 12

    /** How far down a cause chain to read when deciding a decoder-init failure's real reason. */
    private const val MAX_CAUSE_DEPTH = 6

    /** Vendor wordings for "there is no decoder instance left on this device". */
    private val DECODER_EXHAUSTED_PHRASES = listOf(
        "no more instances",
        "insufficient resource",
        "insufficientresources",
        "error 0xfffffff4",
        "reclaim",
    )

    /** The diagnostics line behind [PlaybackFailure.FairPlay]; never shown to the user. */
    const val FAIRPLAY_REASON = "FairPlay DRM: no Android CDM"

    /** The diagnostics line behind [PlaybackFailure.DecoderExhausted]; never shown to the user. */
    const val DECODER_EXHAUSTED_REASON = "decoder exhausted: no MediaCodec instance available"

    /**
     * Seconds named by a numeric `Retry-After`, or null when the header is absent, an HTTP-date,
     * nonsense, or longer than [MAX_RETRY_AFTER_SECS] — that one goes to the error screen instead.
     * `0` means "ask again now", which is one tick of the countdown here. Pure, so the rule is
     * unit-testable.
     */
    fun retryAfterSecs(header: String?): Int? =
        header?.trim()?.toIntOrNull()?.takeIf { it in 0..MAX_RETRY_AFTER_SECS }?.coerceAtLeast(1)

    /** How long to wait for a single-session panel to notice the other engine's socket is gone.
     *
     *  MEASURED on the traced panel: the handoff's own ~500 ms was never enough, and the refusal
     *  persisted for the whole time mpv stayed connected — so this covers the release, not a poll.
     *  Unlike the other handoff waits this one is not about local hardware at all; it is about how
     *  long a *provider* takes to free a session, which is why it is four times the longest of them. */
    const val SESSION_RELEASE_MS = 2_000L

    // --- LoadControl (see [LivePreviewEngine.build]) ----------------------------------------------------------
    /** Resume reading the socket once the buffer drains to this. */
    private const val MIN_BUFFER_MS = 8_000
    /** Stop reading at this. Only [MAX_BUFFER_MS] − [MIN_BUFFER_MS] above the resume point, so a raw-TS
     *  socket is never parked long enough for a provider to cull it. */
    private const val MAX_BUFFER_MS = 10_000
    /** Binds below [MIN_BUFFER_MS] on a UHD stream (≈7s at 25 Mbps) → a continuous read there, and a
     *  hard bound on what a 4K channel pins on the app heap. */
    const val TARGET_BUFFER_BYTES = 24 * 1024 * 1024
    /** TV-class/low-RAM devices: still above ExoPlayer's ~13 MB video default. */
    const val LOW_RAM_TARGET_BYTES = 16 * 1024 * 1024

    /** Grace for the old MediaCodec to tear down before its replacement is built (see `rebuildDecoderAndRetry`).
     *
     *  ESTIMATED, and deliberately the same beat as `MpvTimings.SURFACE_HANDOFF_MS` — it is the
     *  same physical event (one decoder releasing before another claims it), just within a single
     *  engine rather than across two. If the measured value there ever moves, this should follow. */
    const val DECODER_REBUILD_DELAY_MS = 500L

    const val STALL_MS = 12_000L        // buffering this long after playing == a dropped feed
    const val PROGRESS_CHECK_MS = 2_500L // poll interval for the silent-freeze watchdog
    const val FROZEN_LIMIT = 3          // picture frozen this many polls (~7.5s) == a dropped feed
    const val FREEZE_TIMEOUT_MS = 8_000L // zero forward progress this long while READY == dead feed

    /**
     * How long this engine takes to decide that a stream which HAS played is gone, and to have made
     * its first reconnect attempt.
     *
     * The buffering stall dominates the two freeze checks (12s against 8s and 3 × 2.5s), and the
     * first reconnect follows 1.5s after the verdict — so 13.5s in, the engine has already declared
     * the feed dead once and tried again.
     *
     * Public because Live TV's handoff deadline is DERIVED from it rather than guessed: those two
     * numbers drifted to 30s against 12s, so the ViewModel sat waiting through two of the engine's
     * own reconnects before offering the channel to the other player.
     */
    val DEATH_VERDICT_MS: Long =
        maxOf(STALL_MS, FREEZE_TIMEOUT_MS, FROZEN_LIMIT * PROGRESS_CHECK_MS) + reconnectDelayMs(1)
    // Video track present, zero frames rendered this long == "audio plays, no picture". Measured
    // from STATE_READY, not from the load, so it is a later starting point than the 12 s the
    // load-armed engines use — see [NoFrameWatchdog] for the full comparison.
    const val NO_VIDEO_TIMEOUT_MS = 8_000L
    /** Media3's decoder (4xxx) and audio-track (5xxx) error codes: the ones a tunnel can cause. */
    val TUNNEL_FAILURE_CODES = 4000..5999
    const val AUDIO_ONLY_CONFIRM_MS = 5_000L // allow late video-track discovery before showing radio badge
    // Re-buffer flap (see `noteRebufferFlap`): this many re-buffers inside the window while the
    // position crawls == the stream is oscillating, not playing. The traced case managed ~8 per
    // second, so it trips about two seconds in; a merely choppy channel re-buffers a handful of
    // times a minute and clears the window long before reaching the limit.
    const val FLAP_WINDOW_MS = 6_000L
    const val FLAP_LIMIT = 12
    const val FLAP_MIN_PROGRESS_MS = 3_000L // real playback inside the window == choppy, not flapping
    // "Buffered but not playing" (see `openWatchdog` branch 1). Four consecutive polls == four seconds
    // of a satisfied load control with no frame, which no healthy channel produces: once enough is
    // buffered to start, ExoPlayer starts within a poll or two even on a slow decoder handshake.
    const val OPEN_STUCK_POLLS = 4
    /** How long an HLS rendition may wait to be timestamp-aligned with the primary one before the
     *  load fails instead of hanging (Media3's default here is "wait forever"). Generous enough for a
     *  slow first segment on a 4K feed, short enough that the TS/mpv fallbacks still feel prompt. */
    const val HLS_TIMESTAMP_ALIGN_TIMEOUT_MS = 8_000L
    // Pre-roll reachability (see `openWatchdog`). One poll a second, and three flat polls in a row
    // means the buffer has hit the stream's ceiling — a live source that is still filling adds roughly
    // a second of media per second even when it is pinned to the live edge, so 400 ms of growth is a
    // deliberately generous "still moving". The grace is the backstop for a stream that dribbles.
    const val PREROLL_POLL_MS = 1_000L
    const val PREROLL_MIN_GROWTH_MS = 400L
    const val PREROLL_STUCK_POLLS = 3
    const val PREROLL_OPEN_GRACE_MS = 5_000L
    const val FPS_BASELINE_MS = 500L

    /** One measurement window. Two seconds, not one: at 25fps a one-second window holds 25 frames, so
     *  a single frame of slack reads 24.x, snaps to the 24 next door and shows a 25fps channel as
     *  "24 FPS" (seen on BBC Two while the decoder was demonstrably rendering 25/s). Doubling the
     *  window halves that error, and [FpsSample.confident] then requires two windows to agree. */
    const val FPS_TICK_MS = 2_000L
    const val FPS_MAX_ATTEMPTS = 5

    /** Then no steady rate is coming: about a minute of trying. */
    const val FPS_GIVE_UP_ATTEMPTS = 30

    /** The badge's early reading: looked for often, for as long as a slow first picture may take. */
    const val QUICK_FPS_TICK_MS = 200L
    const val QUICK_FPS_ATTEMPTS = 50
}

/**
 * Which Media3 media source opens a live load, decided by [LivePreviewPolicies.routeFor].
 *
 * Only three exist because only three are reachable: `media3-exoplayer-hls` and
 * `media3-exoplayer-dash` are dependencies, and everything else falls to the progressive/extractor
 * path that raw MPEG-TS live has always used. Adding a fourth means adding its Media3 module first.
 */
enum class StreamRoute(
    /** How this route appears in the live diagnostics log. */
    internal val logName: String,
    /** How it appears in the stream-info overlay's Format row. Taken from [StreamFormatLabels] so
     *  live, VOD and mpv cannot drift into three wordings for one container. */
    internal val formatLabel: String,
) {
    HLS("hls", StreamFormatLabels.HLS),
    DASH("dash", StreamFormatLabels.DASH),

    /** The extractor path: raw MPEG-TS and everything else without a manifest. */
    PROGRESSIVE("progressive", StreamFormatLabels.MPEG_TS),
}
