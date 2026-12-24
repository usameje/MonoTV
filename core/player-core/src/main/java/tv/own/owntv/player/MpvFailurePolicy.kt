package tv.own.owntv.player

import dev.jdtech.mpv.MPVLib

internal object MpvFailurePolicy {

    /** The rungs of mpv's start-failure ladder an HTTP refusal can rule out — see [ladderRungUseful]. */
    enum class LadderRung { TOLERANT_DEMUX, DECODE_RESCUE, UA_RETRY }

    /** How mpv's last HTTP status should be treated when deciding whether to repeat a request. */
    enum class HttpRefusal {
        /** Not an HTTP refusal (network, decoder, or no error at all). */
        NONE,

        /** The server will not serve this request, and asking again identically cannot change that
         *  (401/403/404/410 and the rest of 4xx). */
        HARD,

        /** The server is busy, not refusing: `408` timeout, `429` rate limit, and the `458` Xtream
         *  panels invent for "the account's one session is already in use"
         *  ([LiveStreamQuirks.isSessionLimit]). The stream is fine — *we* are the second client, or
         *  we asked too fast — so the identical request IS worth repeating after a back-off, which is
         *  exactly what the ExoPlayer side already does. */
        BUSY,
    }

    /**
     * Whether the network coming back should reconnect what mpv holds: a live channel that played and
     * is parked on a connection error. A film keeps its own resume; a channel that never opened, or
     * failed for another reason, gains nothing from the network.
     */
    fun resumesOnNetworkBack(isLive: Boolean, hadPlayed: Boolean, error: PlaybackFailure?): Boolean =
        isLive && hadPlayed && (error == PlaybackFailure.NoInternet || error == PlaybackFailure.LostConnection)

    /** mpv's end-of-file reason as a log word; -1 = the library did not say. */
    fun endFileReasonName(reason: Int): String = when (reason) {
        MPVLib.MpvEndFileReason.EOF -> "eof"
        MPVLib.MpvEndFileReason.STOP -> "stop"
        MPVLib.MpvEndFileReason.QUIT -> "quit"
        MPVLib.MpvEndFileReason.ERROR -> "error"
        MPVLib.MpvEndFileReason.REDIRECT -> "redirect"
        else -> "unknown($reason)"
    }

    /**
     * Routing for an END_FILE that arrives before FILE_LOADED ever did. For a VOD that means the
     * demuxer rejected the file outright and a hard reset is the fast, correct answer. For live it
     * means nothing of the sort — providers drop the first connection routinely — and hard-resetting
     * returns before the live retry ladder (EOF grace, offline check, catch-up/`.m3u8` alternates,
     * software decode, short-UA retry) gets a chance, so the channel dies on the first hiccup.
     */
    fun shouldHardResetOnEarlyEndFile(fileLoaded: Boolean, expectingPlayback: Boolean, isLive: Boolean): Boolean =
        !fileLoaded && expectingPlayback && !isLive

    const val MAX_AUTO_RETRIES = 3 // silent retries (backoff) before showing the error UI
    // Ceiling on outstanding app-caused END_FILE credits (see incrementPendingStopCounter). A handoff
    // issues at most a stop + a loadfile, so anything beyond a small number means credits are leaking.
    const val MAX_PENDING_STOP_CREDITS = 4
    const val END_TOLERANCE_MS = 8_000L // how close to the duration still counts as "finished"

    /**
     * Did this item finish, as opposed to dropping out mid-stream? The flat 8 s tolerance alone was
     * wrong for short items: anything under ~8 s satisfied `pos >= dur - 8000` at position 0, so a
     * short clip was "complete" the instant it opened — it never resumed where you left off, and in a
     * queue it auto-advanced immediately. The tolerance is now also capped at a quarter of the item,
     * which is identical to the old behaviour for anything 32 s or longer.
     */
    fun reachedEnd(durationMs: Long, positionMs: Long): Boolean {
        if (durationMs <= 0) return false // unknown duration — never guess "finished"
        val tolerance = minOf(END_TOLERANCE_MS, durationMs / 4)
        return positionMs >= durationMs - tolerance
    }

    /** Silent-retry budget per content type: Live TV is worth retrying (cold-boot decoder lag, server
     *  hiccups). VOD gets 2 — most failures are bad links, but a back-to-back load (e.g. auto-play to the
     *  next episode) can hit a transient hardware-decoder error (Realtek 0x80001000) that a quick direct
     *  retry clears, exactly like a manual Retry. */
    fun maxRetries(isLive: Boolean): Int = if (isLive) MAX_AUTO_RETRIES else 2

    /** Exponential backoff between silent retries: 1s, 2s, 4s for attempts 1..3 — gives the cold-boot
     *  decoder a bit more breathing room each time. */
    fun backoffMs(attempt: Int): Long = 1000L * (1L shl (attempt - 1).coerceIn(0, 5))

    const val MAX_LIVE_RECONNECTS = 6        // consecutive stall-reconnects before the error UI takes over
    // Identical reconnects that must fail before a live stall is treated as a damaged mux rather than a
    // flaky network. Halfway through the budget: late enough that a transient blip has had its chances,
    // early enough that the tolerant reopen still gets several attempts before the error UI.
    const val TOLERANT_DEMUX_AFTER_RECONNECTS = 3

    const val STREAM_RECONNECT_OPTIONS =
        "reconnect=1,reconnect_streamed=1,reconnect_delay_max=8,reconnect_on_http_error=5xx"

    /**
     * Live raw TS also retries `458` ("account busy"), so the buffer holds the picture while a
     * one-connection panel lets the old session go, instead of a full reload. A later key replaces the
     * earlier one in mpv, and `[…]` keeps FFmpeg's comma list in one value. FFmpeg retries on open too,
     * and its 0+1+3+7 s back-off would outlast [MpvTimings.LIVE_OPEN_TIMEOUT_MS], so three retries (4 s) is the cap
     * — after that the END_FILE ladder's own busy back-off takes over, as before.
     */
    const val LIVE_TS_RECONNECT_OPTIONS =
        "reconnect_at_eof=1,reconnect_on_http_error=[5xx,458],reconnect_max_retries=3"

    /**
     * FFmpeg stream-layer options for one load. Every stream gets the plain reconnect set — that is
     * the long-shipped behaviour and providers depend on it.
     *
     * The exception is live raw TS ([LIVE_TS_RECONNECT_OPTIONS]): its 458 retry, and `reconnect_at_eof`, which keeps a CONTINUOUS stream alive across
     * mid-stream EOFs but also reconnects on the EOF that ends a *finite* HTTP response. On an HLS
     * playlist that means re-fetching the same ~2 KB manifest forever without ever demuxing, so it is
     * enabled only for live raw MPEG-TS. [hls] must be the *effective* answer (see
     * [LiveStreamQuirks.isHlsUrl]) — a panel that redirects `…/id.ts` to a manifest is HLS no matter
     * what its URL says, and treating it as raw TS is exactly the permanent black screen this guards
     * against. VOD/catch-up EOF is real and must end playback, so they never get it either.
     */
    fun streamLavfOptionsFor(url: String, live: Boolean, hls: Boolean): String = when {
        live && !hls && hasTsPath(url) -> "$STREAM_RECONNECT_OPTIONS,$LIVE_TS_RECONNECT_OPTIONS"
        else -> STREAM_RECONNECT_OPTIONS
    }

    /**
     * The URL's path ends in `.ts`. Path only — a `.ts` in a host name (`line.tsnet.tv`) or a query
     * string says nothing about the transport, and the effective-HLS test already reads the path alone.
     */
    fun hasTsPath(url: String): Boolean {
        val noQuery = url.substringBefore('?').substringBefore('#')
        return noQuery.substringAfter("://", noQuery).substringAfter('/', "").endsWith(".ts", ignoreCase = true)
    }

    /**
     * The 4xx status in mpv's error line, or null when it doesn't carry one.
     *
     * Deliberately narrower than [PlayerErrors.httpStatusIn], which reads any 3-digit status out of
     * any error text: everything downstream of here decides whether to *repeat a request*, and only
     * a 4xx tells us the server refused this specific ask. Widening it would silently reclassify
     * 5xx as a refusal, so the two parsers stay separate on purpose.
     */
    fun httpStatusOf(mpvError: String?): Int? =
        HTTP_REFUSAL_RX.find(mpvError ?: return null)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Classify mpv's last error, when it is the server refusing with an HTTP status rather than a
     * network/decoder problem.
     *
     * Everything 4xx used to be treated as [HttpRefusal.HARD], which contradicted the ExoPlayer
     * side over `458`: Exo backs off and reconnects on a one-session panel while mpv gave up
     * after a single repeat — the "mpv can't play what ExoPlayer plays" symptom on exactly the
     * panels where the first engine simply had not let go yet.
     *
     * For [HttpRefusal.HARD] the ladder's backed-off retries are a request storm against a panel
     * already saying no, so the repeats are cut; the fallbacks that *change* the request —
     * `.ts`↔`.m3u8`, the short `vlc` User-Agent — stay armed either way. (FFmpeg's own retries honour
     * `Retry-After`; the ladder sees only mpv's status line, so its own back-off is what spaces the
     * repeats here.)
     */
    fun httpRefusalKind(mpvError: String?): HttpRefusal {
        val code = httpStatusOf(mpvError) ?: return HttpRefusal.NONE
        return when {
            code == 408 || code == 429 || LiveStreamQuirks.isSessionLimit(code) -> HttpRefusal.BUSY
            else -> HttpRefusal.HARD
        }
    }

    /** True only for a refusal repeating cannot fix — see [httpRefusalKind]. */
    fun isHardHttpRefusal(mpvError: String?): Boolean =
        httpRefusalKind(mpvError) == HttpRefusal.HARD

    /**
     * Whether [rung] of the start-failure ladder can still help after mpv's last error. A hard
     * refusal means the server never sent the file, so demux tolerance and the decoder rescues — both
     * of which assume a delivered file — cannot; another User-Agent can turn a 401/403 round, never a
     * 404/410. A busy answer, or a failure that is not an HTTP status at all, keeps the whole ladder.
     * (The identical repeat is capped separately, by [HARD_REFUSAL_MAX_RETRIES].)
     */
    fun ladderRungUseful(rung: LadderRung, mpvError: String?, live: Boolean = true): Boolean {
        // A film or catch-up refused because the account's one session is in use: no rung changes that —
        // they only re-open, hard-reset and spin for minutes. One wait-and-retry, then the error that says
        // so. Live keeps its ladder: the tuner owns the session wait there.
        if (!live && isSessionLimitRefusal(mpvError)) return false
        if (!isHardHttpRefusal(mpvError)) return true
        return when (rung) {
            LadderRung.TOLERANT_DEMUX, LadderRung.DECODE_RESCUE -> false
            LadderRung.UA_RETRY -> httpStatusOf(mpvError).let { it == 401 || it == 403 }
        }
    }

    /** The panel answered with its "account already in use" status ([LiveStreamQuirks.isSessionLimit]). */
    fun isSessionLimitRefusal(mpvError: String?): Boolean =
        httpStatusOf(mpvError)?.let { LiveStreamQuirks.isSessionLimit(it) } == true

    private val HTTP_REFUSAL_RX = Regex("""HTTP error (4\d\d)""", RegexOption.IGNORE_CASE)

    /** Identical requests allowed after a [isHardHttpRefusal] — one, so the format/UA fallbacks
     *  (which need `item.autoRetries >= 1`) still get their turn without a storm in between. */
    const val HARD_REFUSAL_MAX_RETRIES = 1

    /**
     * FFmpeg's error-tolerance switches: drop corrupted packets instead of ending the file, and
     * synthesise the timestamps a damaged mux is missing. This is what a forgiving player (VLC, whose
     * TS demuxer is its own rather than FFmpeg's) does by nature and mpv does not — the reason a
     * re-streamed feed with packet loss or malformed PSI tables plays there and `END_FILE`s here.
     *
     * Never a default. Discarding packets and inventing timestamps costs accuracy on a stream whose
     * data was fine, so it is a retry rung only, remembered per stream in
     * [LiveStreamQuirks.rememberNeedsTolerantDemux].
     */
    private const val TOLERANT_FFLAGS = "+discardcorrupt+genpts"
    private const val TOLERANT_LAVF_OPTIONS = "err_detect=ignore_err"

    /**
     * FFmpeg demuxer options for one load.
     *
     * The trimmed fast-zap probe needs `+nobuffer+genpts` (see [OwnTVPlayer.applyProbeProfile]); [tolerant] adds
     * the error tolerance above. `fflags` may appear only once, so the two sets are merged rather
     * than concatenated.
     *
     * Live HLS keeps FFmpeg's default `live_start_index` (`-3`). An earlier attempt pinned it further
     * back (`-5`) to dodge the 403s on the traced panel, and the logs showed that made things *worse*:
     * that panel signs every segment URL with a short-lived token, so starting deeper in the window
     * only asks for staler — more certainly expired — URLs. There is nothing to tune here.
     */
    fun demuxerLavfOptionsFor(
        trimmedRawTsProbe: Boolean,
        tolerant: Boolean,
    ): String {
        val fflags = when {
            trimmedRawTsProbe && tolerant -> "+nobuffer+genpts+discardcorrupt" // +genpts already present
            trimmedRawTsProbe -> "+nobuffer+genpts"
            tolerant -> TOLERANT_FFLAGS
            else -> ""
        }
        return buildList {
            if (fflags.isNotEmpty()) add("fflags=$fflags")
            if (tolerant) add(TOLERANT_LAVF_OPTIONS)
        }.joinToString(",")
    }

    /** mpv giving up on the video output for a load ("Could not initialize video chain"). */
    val VIDEO_CHAIN_FAILED_RX = Regex("could not initialize video chain", RegexOption.IGNORE_CASE)

    /** FFmpeg's first probe on the copy path: it asks for the surface format, is refused (copy has no
     *  surface by design) and carries on in buffer mode. Not a failure there — only on the direct path. */
    val COPY_PROBE_NOISE_RX = Regex("both surface and native_window are null", RegexOption.IGNORE_CASE)

    // Warn-level mpv lines worth keeping as the failure reason (HTTP codes, open/decode failures, …).
    val FAILURE_RX = Regex(
        "http|error|fail|refus|timed out|unrecogn|cannot|no such|invalid|denied|forbidden|not found|" +
            "unsupported|connection|reset|4\\d\\d|5\\d\\d",
        RegexOption.IGNORE_CASE,
    )

    /** mpv's own report that a live feed's video timestamps can't be trusted. See [LiveStreamQuirks]. */
    val BROKEN_PTS_RX = Regex(
        "invalid video timestamp|non-monotonic|desynchroni",
        RegexOption.IGNORE_CASE,
    )

    /**
     * How many broken-timestamp warnings before free-running video timing is switched on.
     *
     * A single discontinuity (an ad break, a mux glitch) is normal on live TV and must NOT cost the
     * stream its A/V sync; the feeds that need the workaround emit this on essentially every frame,
     * so a couple of seconds' worth is an unambiguous signature.
     */
    const val BROKEN_PTS_HITS = 20

    // Generic "consequence" lines that shouldn't overwrite a more specific captured cause.
    val GENERIC_FAIL_RX = Regex(
        "failed to open|opening failed|could not open|loading failed|was aborted|finished playback",
        RegexOption.IGNORE_CASE,
    )
}

internal object MpvTimings {
    /** Longest a load waits for the title's original language (TMDB on a first play) before giving up. */
    const val ORIGINAL_LANGUAGE_WAIT_MS = 4_000L

    // --- Live silent-freeze watchdog (mpv) -----------------------------------------------------
    // A live feed can wedge with the socket still open: mpv keeps pause=false / paused-for-cache=false
    // and emits no END_FILE, but time-pos stops advancing — a frozen channel with "nothing happening".
    // Poll time-pos; sustained no-progress while "playing" == a dropped feed → spinner + reconnect.
    // Poll interval and limit for the live no-progress watchdog, device-tiered the way
    // [PlayerBudget] tiers memory. The pair is chosen so the DETECTION TIME barely moves while the
    // number of wake-ups drops on the hardware that can least afford them:
    //
    //   normal   4 × 2,500ms = 10.0s to a verdict, 24 wake-ups per minute
    //   lowSpec  3 × 4,000ms = 12.0s to a verdict, 15 wake-ups per minute
    //
    // Two extra seconds on a frozen channel is not perceptible next to the reconnect that follows;
    // a third fewer JNI round-trips on a 2 GB TV is. Read through [OwnTVPlayer.liveStallPollMs]/[OwnTVPlayer.liveStallLimit],
    // never directly — the tier is a property of the device, not a compile-time constant.
    const val LIVE_STALL_POLL_MS = 2_500L
    const val LIVE_STALL_LIMIT = 4
    const val LIVE_STALL_POLL_LOW_SPEC_MS = 4_000L
    const val LIVE_STALL_LIMIT_LOW_SPEC = 3
    const val LIVE_OPEN_TIMEOUT_MS = 10_000L // bound FFmpeg/network loops that never emit FILE_LOADED/END_FILE
    // mpv's `network-timeout` for live (FFmpeg's connect and read wait). Films keep mpv's 60 s or
    // their own setting; on live one hung HLS segment held the picture that long, where 10 s lets FFmpeg
    // skip it — the same bound the open timeout and the stall watchdog already put on a channel.
    const val LIVE_NETWORK_TIMEOUT_SECS = 10

    /** How long a statistics read may wait for [OwnTVPlayer.mpvExecutor] before it is abandoned as unknown. The
     *  executor can be busy with a real command (a load, a decoder switch) and no readout is worth
     *  holding a caller behind one. */
    const val MPV_READ_TIMEOUT_MS = 1_000L

    /** Longest an engine switch waits for mpv to finish tearing its stream down. */
    const val MPV_RELEASE_TIMEOUT_MS = 1_500L

    /** Longest a surface detach holds the main thread for mpv to let go of the surface. Behind a wedged
     *  core it gives up rather than freezing the UI towards an ANR. */
    const val SURFACE_DETACH_WAIT_MS = 2_500L

    /** Ceiling on mpv's playback wake lock — far past any film, so it only ever ends a lock whose
     *  release went missing (see [OwnTVPlayer.holdPlaybackLocks]). */
    const val PLAYBACK_WAKE_LOCK_BACKSTOP_MS = 12 * 60 * 60 * 1000L

    // --- Engine-handoff / reconnect timing --------------------------------------------------------
    // Hardware assumptions live here, tunable in one place. TV boxes expose ONE hardware decoder:
    // when playback moves between mpv and ExoPlayer the outgoing engine's MediaCodec must finish
    // releasing before the incoming engine claims it, or the claim fails instantly.
    //
    // Each wait below is marked MEASURED or ESTIMATED. That distinction matters to anyone tuning
    // them later: an ESTIMATED value is a round number that has never failed in testing, and can
    // be moved on evidence. A MEASURED one was set from an actual timing on real hardware, and
    // lowering it re-opens the fault it was raised to fix.
    // ESTIMATED. The longest of the release waits because it covers the full engine swap, where
    // the outgoing decoder is torn down and the incoming one is built immediately after.
    const val DECODER_RELEASE_MS = 600L        // outgoing engine's MediaCodec release (engine swap / next episode)
    // A live mpv channel at or below this frame rate gets the next zap a fresh surface (see loadUrl).
    const val LOW_FPS_SURFACE_RESET = 30.5f
    // MEASURED — 508 ms for the surface release to complete on a Realtek box. This is the
    // one number here with a real observation behind it, and 500 is that observation rounded down
    // to the beat the rest of the file uses. Do not lower it on the grounds that it "looks like a
    // guess": the guess would be a shorter wait, and the shorter wait is what produced the black
    // screen this constant exists to prevent.
    const val SURFACE_HANDOFF_MS = 500L        // shorter release wait on the surface-attach handoff paths
    // ESTIMATED. A settle beat after the mpv core and the surface are both rebuilt from scratch.
    const val CORE_RESET_SETTLE_MS = 500L      // fresh mpv core + recreated surface settle after a hard reset
    const val FROZEN_START_MS = 8_000L         // "playing" with the clock stuck where the picture opened
    const val FROZEN_START_PROOF_MS = 2_000L   // this much progress past the first frame proves playback
    const val ARCHIVE_STALL_MS = 10_000L       // an archive "playing" with its clock stuck this long has stalled
    const val ARCHIVE_DROP_WINDOW_MS = 20_000L // steady catch-up playback a frame-drop rate is measured over
    // The Exo position emit (500ms) and the fps-chip recheck (1,500ms) used to live here. Both now
    // ride [PlayerHeartbeat]'s shared 1 Hz beat, so neither has an interval of its own any more.
    const val EXO_SUB_DELAY_DEBOUNCE_MS = 350L // settle time before a timing change re-prepares on Exo
    const val FREEZE_MAX_W = 960               // capture width cap for the engine-swap freeze frame
    const val SURROUND_CHECK_MS = 7_000L       // wait before verifying surround audio actually produces sound
    // Window the audio clock is sampled over for the "sink accepted the format then played silence"
    // check. Long enough that a single stalled packet can't fake a freeze, short enough that a user
    // isn't sitting in silence while we make up our mind.
    const val SURROUND_SILENCE_CHECK_MS = 4_000L
    const val DECODE_CHECK_MS = 4_000L         // wait before verifying video decode actually produces frames
    /** The "no picture yet" watchdog stages judge the decoder only after it has had this long with an
     *  open file. A slow archive probe (~6 s on a Stalker panel) must not use up the decoder's time. */
    const val DECODER_GRACE_AFTER_LOAD_MS = 4_000L
    const val LIVE_FPS_PROBE_MS = 6_000L       // settle time before measuring fps on a stream with no container-fps
    const val LIVE_FPS_PROBE_TRIES = 5         // readings taken at most, two in a row must agree
    const val LIVE_FPS_PROBE_EVERY_MS = 2_000L // between those readings
    const val FRAME_COUNTERS_EVERY_MS = 10_000L // mpv frame counters into the diagnostics ring (Detailed logging)
    const val LIVE_RECONNECT_DELAY_MS = 3_500L // pause before reconnecting a dropped live stream
    const val EOF_GRACE_MS = 1_500L            // grace for a late FILE_LOADED after an early EOF on live
    const val FALLBACK_RETRY_DELAY_MS = 300L   // brief spinner beat before retrying with a URL/UA variant
    // ESTIMATED. The shortest wait in the group, and the only one that is not about a decoder
    // handing hardware to another decoder — just a frame or two for a render-config change to land.
    const val RENDER_RECONFIG_MS = 200L        // let a render-config change apply before resuming
}
