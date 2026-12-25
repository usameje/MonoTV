package tv.own.owntv.player

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.player.MpvFailurePolicy.LadderRung
import tv.own.owntv.player.MpvFailurePolicy.MAX_LIVE_RECONNECTS
import tv.own.owntv.player.MpvFailurePolicy.backoffMs
import tv.own.owntv.player.MpvFailurePolicy.httpStatusOf
import tv.own.owntv.player.MpvFailurePolicy.isSessionLimitRefusal
import tv.own.owntv.player.MpvFailurePolicy.ladderRungUseful
import tv.own.owntv.player.MpvFailurePolicy.reachedEnd
import tv.own.owntv.player.MpvFailurePolicy.resumesOnNetworkBack
import tv.own.owntv.player.MpvFailurePolicy.shouldHardResetOnEarlyEndFile
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS
import tv.own.owntv.player.MpvTimings.FALLBACK_RETRY_DELAY_MS
import tv.own.owntv.player.MpvTimings.LIVE_RECONNECT_DELAY_MS

/**
 * End-of-file recovery, start-failure ladder dispatch, format/demux fallbacks, mid-play live
 * reconnect, mid-stream VOD reload, hard-reset thrash guard, and natural-end advancement for
 * [OwnTVPlayer].
 */
internal class MpvRecoveryCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val connectivity: tv.own.owntv.core.network.ConnectivityObserver,
    private val diagnostics: PlayerDiagnostics,
    private val settingsBinder: MpvSettingsBinder,
    private val decodeRescue: MpvDecodeRescue,
    private val queue: PlaybackQueue,
    private val isPlaying: MutableStateFlow<Boolean>,
    private val position: MutableStateFlow<Long>,
    private val duration: StateFlow<Long>,
    private val buffering: MutableStateFlow<Boolean>,
    private val error: MutableStateFlow<PlaybackFailure?>,
    private val errorInfo: MutableStateFlow<ErrorInfo?>,
    private val playbackStarted: StateFlow<Boolean>,
    private val queueEnded: MutableSharedFlow<Unit>,
    private val archiveEnded: MutableSharedFlow<Unit>,
    private val stopsAtItemEnd: MutableStateFlow<Boolean>,
    private val stoppedAtItemEnd: MutableSharedFlow<Unit>,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val currentUserAgent: () -> String?,
    private val setCurrentUserAgent: (String?) -> Unit,
    private val loadGeneration: () -> Int,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val isResolvingQueue: () -> Boolean,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val mediaSpec: () -> MediaSpec?,
    private val saveLocalPosition: () -> Unit,
    private val scheduleEofGrace: (Int, suspend () -> Unit) -> Unit,
    private val cancelVideoCheck: () -> Unit,
    private val fallbackToExoVod: (PlaybackFailure, Boolean) -> Boolean,
    private val hardReset: () -> Unit,
    private val loadUrl: (
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        resetRetries: Boolean,
    ) -> Unit,
    private val reload: (url: String, isLive: Boolean, resetRetries: Boolean) -> Unit,
    private val reloadLive: (url: String, resetRetries: Boolean) -> Unit,
    private val stop: () -> Unit,
    private val next: () -> Unit,
) {
    private var consecutiveHardResets = 0

    /** The channel [abandonLive] gave up on, for `retry()`; cleared by the next load. */
    var abandonedLiveUrl: String? = null

    fun resetConsecutiveHardResets() {
        consecutiveHardResets = 0
    }

    private fun maxRetries(): Int = MpvFailurePolicy.maxRetries(isLiveContent())

    /** A live open that will never show a picture: end the wait and put the failure on screen. The
     *  caller stops mpv if it is still opening. */
    fun showLiveOpenFailure() {
        load().expectingPlayback = false
        isPlaying.value = false
        buffering.value = false
        val raw = load().lastMpvError ?: "No playable data received before timeout"
        error.value = PlayerErrors.visibleFailure(raw, currentUrl(), PlaybackFailure.Channel)
        errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), mediaSpec(), raw)
    }

    /**
     * The `.ts` ⇄ `.m3u8` sibling of the item's ORIGINAL URL, or null when there is nothing to swap
     * (no extension, or it is already what we're playing).
     *
     * Derived from [ItemState.altFormatBaseUrl] rather than `currentUrl` on purpose: by the time this runs the
     * loaded URL may be the extensionless `timeshift.php` alternate, which has no extension to flip.
     *
     * The swap itself lives in [LiveStreamQuirks.alternateFormatUrl], shared with the ExoPlayer rung so
     * a channel gets the same sibling whichever engine asks for it.
     */
    fun alternateFormatUrl(): String? {
        val base = item().altFormatBaseUrl ?: return null
        if (refusedByAccount()) return null
        return LiveStreamQuirks.alternateFormatUrl(base)?.takeIf { it != currentUrl() }
    }

    /**
     * A refusal — 403, 429, a session limit — is the panel answering the *account*, and the same answer
     * waits at every URL on it. Another address can only invent a URL that 404s, so the format rungs stay
     * out of the way and let the real refusal reach the user's screen.
     */
    private fun refusedByAccount(): Boolean =
        load().lastMpvError?.let { PlayerErrors.httpStatusIn(it) }?.let { LiveStreamQuirks.isRequestRefusal(it) } == true

    /**
     * The `.ts` address of a catch-up asked for as `.m3u8` (the playlist's "Prefer HLS for catch-up"), once
     * per item; null for anything else. MPEG-TS is the form every timeshift server serves, so it is where an
     * HLS request that will not open goes back to. A Flussonic VOD playlist goes to its `archive-….ts`, the
     * address it has with the switch off; its sliding window `timeshift_abs-….m3u8` has no MPEG-TS sibling
     * and gets none. Any other `.m3u8` goes to its `.ts` sibling.
     */
    fun archiveHlsFallbackUrl(): String? {
        if (isLiveContent() || !item().archiveThisItem || item().triedAltFormat) return null
        val base = item().altFormatBaseUrl ?: return null
        if (!base.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) return null
        if (tv.own.owntv.core.epg.CatchupUrl.isFlussonicSlidingWindow(base)) return null
        val flussonicTs = tv.own.owntv.core.epg.CatchupUrl.flussonicArchiveTs(base) ?: return alternateFormatUrl()
        return flussonicTs.takeUnless { refusedByAccount() || it == currentUrl() }
    }

    /**
     * Reopen this stream with FFmpeg's error tolerance on — the rung for a feed mpv's strict demuxer
     * defaults reject outright, and the one that closes most of the "VLC plays it, we don't" gap.
     * Remembered for the session so the same channel doesn't pay the failed strict attempt again.
     */
    fun noteNeedsTolerantDemux(url: String, why: String) {
        val currentItem = item()
        if (currentItem.triedTolerantDemux) return
        // A refused URL was never demuxed at all; remembering it would open it "tolerantly" all session.
        if (!ladderRungUseful(LadderRung.TOLERANT_DEMUX, load().lastMpvError, isLiveContent())) return
        currentItem.triedTolerantDemux = true
        currentItem.tolerantDemuxThisLoad = true
        LiveStreamQuirks.rememberNeedsTolerantDemux(url)
        LiveDiagnosticsLog.event("mpv $why — reopening with tolerant demuxing (discardcorrupt/genpts/ignore_err)")
    }

    /** Live TV's fallback ladder has given up on the channel mpv is holding — no rung left, or the whole
     *  tune ran out of time. Stop the stream and put the failure on screen: mpv can sit on a stream that
     *  never arrives without ever reporting an error, so the spinner would otherwise never clear. */
    fun abandonLive(reason: String) {
        val url = currentUrl()
        stop()
        abandonedLiveUrl = url
        error.value = PlayerErrors.visibleFailure(reason, url, PlaybackFailure.Channel)
    }

    /**
     * The network is back: reconnect a live channel that had played and was parked on a connection error,
     * with a fresh reconnect budget. Something the user stopped, or the ladder gave up on, holds no URL
     * any more (`stop()` clears it), so it is never restarted behind their back.
     */
    fun resumeLiveOnNetworkBack() {
        val url = currentUrl() ?: return
        if (!resumesOnNetworkBack(isLiveContent(), playbackStarted.value, error.value)) return
        android.util.Log.i(OwnTVPlayer.TAG, "network back — reconnecting the live channel parked on ${error.value}")
        LiveDiagnosticsLog.event("mpv live: network back — reconnecting")
        item().liveStallReconnects = 0
        error.value = null
        buffering.value = true
        reloadLive(url, false)
    }

    /**
     * Nuclear option for a stuck demuxer: when mpv's core thread is BLOCKED inside a multi-GB HTTP seek
     * (a malformed MP4 with broken UDTA atoms), `stop`/`loadfile` can't help — they queue behind the
     * blocked thread and never execute. The ONLY way to abort the stuck connection is to DESTROY the mpv
     * instance entirely and create a fresh one. A second handle requests shutdown while the command
     * thread finishes its current call and releases its own handle. The surface is recreated so the new mpv
     * gets a clean decoder binding (the old MediaCodec was left in a dirty state by the abort).
     */
    fun triggerHardReset() {
        load().expectingPlayback = false; buffering.value = false // prevent END_FILE re-trigger loop
        consecutiveHardResets++
        // Before surfacing an error, retry the item once on ExoPlayer — a "malformed" verdict from mpv's
        // demuxer/decoder is often device-specific, and Exo's MediaCodec path may play it fine (mpvStuck:
        // the core may be blocked in the stuck HTTP read, so the fallback destroys it, as hardReset would).
        if (fallbackToExoVod(PlaybackFailure.MpvOpenDecode, true)) return
        // Surface the error immediately — the user sees "can't play this video" rather than a blank screen.
        error.value = decodeRescue.vodErrorMessage(PlaybackFailure.FileCorrupt)
        if (consecutiveHardResets >= 3) {
            error.value = decodeRescue.vodErrorMessage(PlaybackFailure.MultipleVideos)
            cancelVideoCheck()
            android.util.Log.w(OwnTVPlayer.TAG, "hardReset thrash guard — $consecutiveHardResets consecutive resets, aborting")
            return
        }
        hardReset()
    }

    /**
     * A non-live item played all the way to its end. Continue with whatever follows it, if anything:
     *
     *  - the next episode in the queue — the player owns that one;
     *  - the end of a season queue → [queueEnded], for the series view model to roll into the next;
     *  - a catch-up archive with no queue → [archiveEnded], for the live view model to look up the next
     *    programme in the guide. Without this a finished catch-up programme just left a black screen.
     *
     * A single movie (no queue, not an archive) stops, as it always has. So does anything while the
     * sleep timer waits for the end of it ([stopsAtItemEnd]) — the timer then stops the app's playback.
     *
     * Advancing waits a short settle so the ended item's decoder can release; the fresh Surface in
     * loadUrl is what actually prevents the back-to-back >1080p 0x80001000.
     */
    fun advanceAfterNaturalEnd() {
        if (isResolvingQueue()) return
        val localFile = currentMetaSnapshot().localFile != null
        if (localFile) {
            isPlaying.value = false
            buffering.value = false
            if (duration.value > 0) position.value = duration.value
            saveLocalPosition()
        }
        if (stopsAtItemEnd.value) {
            stopsAtItemEnd.value = false
            stoppedAtItemEnd.tryEmit(Unit)
            return
        }
        if (item().autoNextCancelled || (!settingsBinder.autoPlayNext && !queue.isAudioQueue())) return
        val advance: () -> Unit = when {
            queue.isAudioQueue() -> ({ queue.advanceAudioOnEnd() })
            queue.isEmpty -> if (item().archiveThisItem) ({ archiveEnded.tryEmit(Unit) }) else return
            queue.hasNextInPlaylist -> ({ next() })
            localFile -> return
            else -> ({ queueEnded.tryEmit(Unit) })
        }
        val gen = loadGeneration()
        scope.launch { delay(DECODER_RELEASE_MS); if (gen == loadGeneration()) advance() }
    }

    /** An END_FILE that no credit absorbed and that was not our own stop (see [MpvCoreObservers]). */
    fun onEndFile(gen: Int) {
        // The file that ended belonged to a load since replaced or stopped; what follows is about this one.
        if (gen != loadGeneration()) {
            android.util.Log.i(OwnTVPlayer.TAG, "END_FILE for generation $gen, now ${loadGeneration()} — ignored")
            return
        }
        // Dev 2/3 instant-catch: if the file ended before FILE_LOADED ever fired, the demuxer
        // rejected it outright (malformed MP4) — hard-reset immediately. VOD only: for a live
        // stream the same symptom is routine (a provider 5xx on zap, a stalled edge, a `.ts`
        // channel the panel only serves as HLS), and resetting here returns before the live
        // retry ladder below ever runs, so the channel dies on the first hiccup.
        // A film refused as "account already in use" was not rejected by the demuxer: no reset and
        // no ExoPlayer hand-off can open it while the session is held — both only left a spinner
        // that never cleared. Say so at once; Retry tries again when the user has freed the session.
        if (!load().fileLoaded && load().expectingPlayback && !isLiveContent() && isSessionLimitRefusal(load().lastMpvError)) {
            android.util.Log.w(OwnTVPlayer.TAG, "END_FILE before FILE_LOADED — account session in use, showing the error")
            load().expectingPlayback = false; buffering.value = false
            error.value = decodeRescue.vodErrorMessage(
                PlayerErrors.visibleFailure(load().lastMpvError, currentUrl(), PlaybackFailure.StreamUnavailable(item().triedUaFallback)),
            )
            return
        }
        // A catch-up asked for as `.m3u8` (the playlist's "Prefer HLS for catch-up") that the timeshift server
        // refused: ask for the same programme as `.ts` before anything else. mpv answered, so it is not stuck,
        // and the reset below would hand the HLS address to ExoPlayer, which the same server refuses too.
        val tsInstead = if (!load().fileLoaded && load().expectingPlayback) archiveHlsFallbackUrl() else null
        if (tsInstead != null) {
            item().triedAltFormat = true
            android.util.Log.w(OwnTVPlayer.TAG, "catch-up as HLS refused — asking for MPEG-TS")
            scope.launch {
                delay(FALLBACK_RETRY_DELAY_MS)
                if (gen == loadGeneration()) loadUrl(tsInstead, currentMetaSnapshot(), isLiveContent(), 0L, false)
            }
            return
        }
        if (shouldHardResetOnEarlyEndFile(load().fileLoaded, load().expectingPlayback, isLiveContent())) {
            android.util.Log.w(OwnTVPlayer.TAG, "END_FILE before FILE_LOADED — demuxer rejected file, hard-resetting")
            load().expectingPlayback = false; buffering.value = false
            triggerHardReset()
            return
        }
        if (load().expectingPlayback) {
            val gen = loadGeneration()
            scheduleEofGrace(gen) {
                // No internet → don't burn the retry budget on a dead connection; surface the
                // offline error straight away.
                if (!connectivity.isOnlineNow()) {
                    android.util.Log.w(OwnTVPlayer.TAG, "playback didn't start — offline, skipping retries")
                    buffering.value = false
                    error.value = PlaybackFailure.NoInternet
                    return@scheduleEofGrace
                }
                // A LIVE stream that retried once and still won't start may be on a panel that only
                // serves HLS — try the `.m3u8` variant of the same channel before erroring (we
                // default to `.ts` since it's more widely supported, with this as the safety net).
                //
                // An archive is never swapped TO `.m3u8`: many timeshift servers have no HLS
                // repackager, so that swap would only waste a rung in front of the user. One asked for
                // as `.m3u8` goes back to `.ts` at once — see [archiveHlsFallbackUrl] — before the PHP
                // query form below.
                val altFormat = when {
                    item().triedAltFormat -> null
                    isLiveContent() -> if (item().autoRetries >= 1) alternateFormatUrl() else null
                    else -> archiveHlsFallbackUrl()
                }
                val catchupAlt =
                    if (!isLiveContent() && !item().triedCatchupPhpForm) {
                        tv.own.owntv.core.epg.CatchupUrl.timeshiftPhpAlternate(currentUrl())
                    } else {
                        null
                    }
                val rung = StartFailureLadder.next(
                    StartFailureLadder.Input(
                        live = isLiveContent(),
                        hasUrl = currentUrl() != null,
                        autoRetries = item().autoRetries,
                        maxRetries = maxRetries(),
                        altFormatAvailable = altFormat != null,
                        catchupPhpAvailable = catchupAlt != null,
                        triedTolerantDemux = item().triedTolerantDemux,
                        lastMpvError = load().lastMpvError,
                    ),
                )
                if (rung == StartFailureLadder.Rung.ALT_FORMAT && altFormat != null) {
                    item().triedAltFormat = true
                    item().autoRetries = 0
                    android.util.Log.w(OwnTVPlayer.TAG, "live stream didn't start — trying format fallback -> ${altFormat.substringAfterLast('.')}")
                    buffering.value = true
                    delay(FALLBACK_RETRY_DELAY_MS)
                    if (gen == loadGeneration()) {
                        loadUrl(altFormat, currentMetaSnapshot(), isLiveContent(), 0L, false)
                    }
                } else if (rung == StartFailureLadder.Rung.CATCHUP_PHP && catchupAlt != null) {
                    // Some Xtream panels reject the path-style catch-up URL (they return an HTML
                    // error page → "unrecognized format") but accept the PHP query form. Try it.
                    item().triedCatchupPhpForm = true
                    item().autoRetries = 0
                    android.util.Log.w(OwnTVPlayer.TAG, "catch-up path URL rejected — trying timeshift.php fallback")
                    buffering.value = true
                    delay(FALLBACK_RETRY_DELAY_MS)
                    if (gen == loadGeneration()) {
                        loadUrl(catchupAlt, currentMetaSnapshot(), isLiveContent(), 0L, false)
                    }
                }
                // The stream didn't start. Silently retry a few times with exponential backoff
                // before surfacing the error — handles transient failures (cold-boot decoder-busy,
                // a provider 5xx, the first-play surface race) so the user rarely sees an error.
                // The cap on identical repeats after a refusal is in [StartFailureLadder].
                else if (rung == StartFailureLadder.Rung.AUTO_RETRY) {
                    // A one-session panel answering mpv teaches the same panel-wide quirk an
                    // ExoPlayer 458 does, so the NEXT tune knows the two engines must not overlap.
                    if (isLiveContent() && httpStatusOf(load().lastMpvError)?.let { LiveStreamQuirks.isSessionLimit(it) } == true) {
                        currentUrl()?.let { LiveStreamQuirks.rememberSessionLimit(it) }
                        PlaybackErrorLog.event(
                            context, "mpv", live = true,
                            reason = PlayerFailureReason.ONE_SESSION_PROVIDER,
                            detail = "panel answered HTTP 458; this panel is now opened one stream at a time",
                        )
                    }
                    item().autoRetries++
                    // Re-probe in FULL on retry: the trimmed fast-zap probe is first-attempt only, and
                    // an under-read 4K/HDR stream is a common reason a load fails to start.
                    item().forceFullProbe = true
                    android.util.Log.w(OwnTVPlayer.TAG, "playback didn't start — auto-retry ${item().autoRetries}/${maxRetries()} (full probe)")
                    buffering.value = true
                    delay(backoffMs(item().autoRetries))
                    // Read the url ONCE, after the delay: re-reading the mutable field between the
                    // null check and the use is how a stop during the backoff becomes an NPE.
                    val retryUrl = currentUrl()
                    if (gen == loadGeneration() && retryUrl != null) {
                        loadUrl(
                            retryUrl, currentMetaSnapshot(),
                            isLiveContent(), if (isLiveContent()) 0L else position.value, false,
                        )
                    }
                } else if (rung == StartFailureLadder.Rung.TOLERANT_DEMUX) {
                    // Retries and the format alternates are spent and the stream still produced no
                    // playable data. Before the decoder rescues below — which assume the container
                    // was fine and only the decode failed — give the demuxer one pass with error
                    // tolerance on. A damaged mux is the far likelier cause on a re-streamed feed,
                    // and this is the cheapest rung on the ladder.
                    currentUrl()?.let { noteNeedsTolerantDemux(it, "playback didn't start after retries") }
                    item().forceFullProbe = true
                    buffering.value = true
                    delay(FALLBACK_RETRY_DELAY_MS)
                    val demuxUrl = currentUrl()
                    if (gen == loadGeneration() && demuxUrl != null) {
                        // resetRetries=false keeps the exhausted budget, so this is exactly one attempt.
                        loadUrl(
                            demuxUrl, currentMetaSnapshot(),
                            isLiveContent(), if (isLiveContent()) 0L else position.value, false,
                        )
                    }
                } else if (
                    // A refused file was never delivered, so no decoder rung can help it.
                    ladderRungUseful(LadderRung.DECODE_RESCUE, load().lastMpvError, isLiveContent()) &&
                    decodeRescue.tryArchiveSoftwareRescue("archive didn't start on hardware")
                ) {
                    // (handled — the item is reopening in software)
                } else if (
                    ladderRungUseful(LadderRung.DECODE_RESCUE, load().lastMpvError, isLiveContent()) &&
                    decodeRescue.canTryCopyRescue() && decodeRescue.looksLikeDecoderFailure(load().lastMpvError ?: diagnostics.recentError())
                ) {
                    // Decoder (not network/container) failure and the direct path is exhausted:
                    // take the copy rung before the ≤1080p software one, so 4K files that only
                    // fail on the direct surface still get a rescue.
                    decodeRescue.tryDecodeRescue("playback didn't start — decoder failure")
                } else if (
                    ladderRungUseful(LadderRung.DECODE_RESCUE, load().lastMpvError, isLiveContent()) &&
                    decodeRescue.trySoftwareRescue("playback didn't start on hardware")
                ) {
                    // Hardware decoding never got it going — some weak TV decoders reject streams
                    // that software decoding plays fine, so the ladder's software rung takes one
                    // attempt before we error. The copy rung was already considered above and
                    // declined (this failure doesn't read as a decoder failure).
                } else if (currentUserAgent() == null && !item().triedUaFallback &&
                    currentUrl()?.let { !LiveStreamQuirks.blocksDefaultUserAgent(it) } == true &&
                    ladderRungUseful(LadderRung.UA_RETRY, load().lastMpvError, isLiveContent())
                ) {
                    // All standard retries exhausted. If the user left the source User-Agent blank,
                    // retry once under a neutral identity — some panels sit behind a WAF that
                    // blocklists player User-Agents by name and answers them with a challenge page
                    // regardless of the URL. Skipped when this load already started on the fallback
                    // because the panel is a known offender: that attempt has just been made.
                    item().triedUaFallback = true
                    setCurrentUserAgent(HttpClient.FALLBACK_USER_AGENT)
                    item().uaFallbackPending = true
                    item().forceFullProbe = true
                    android.util.Log.w(OwnTVPlayer.TAG, "playback failed — retrying once as ${HttpClient.FALLBACK_USER_AGENT}")
                    buffering.value = true
                    delay(FALLBACK_RETRY_DELAY_MS)
                    val uaUrl = currentUrl()
                    if (gen == loadGeneration() && uaUrl != null) {
                        loadUrl(
                            uaUrl, currentMetaSnapshot(),
                            isLiveContent(), if (isLiveContent()) 0L else position.value, false,
                        )
                    }
                } else {
                    // mpv's whole retry ladder is exhausted. For a VOD, retry once on ExoPlayer
                    // before erroring — it may play what mpv can't on this device/provider.
                    if (!isLiveContent() && fallbackToExoVod(PlaybackFailure.MpvStreamNeverStarted, false)) return@scheduleEofGrace
                    buffering.value = false
                    error.value = decodeRescue.vodErrorMessage(
                        PlayerErrors.visibleFailure(
                            load().lastMpvError,
                            currentUrl(),
                            PlaybackFailure.StreamUnavailable(item().triedUaFallback),
                        ),
                    )
                }
            }
        } else if (isLiveContent() && currentUrl() != null) {
            // A live stream died mid-play (provider hiccup / connection limit → HTTP 509, OR a
            // hardware-decoder error like Realtek's 0x80001000 on 4K HEVC): mpv goes idle and the
            // screen would stay blank. Reconnect after a pause LONG ENOUGH for the hardware decoder
            // to finish releasing — a 4K decoder on TV-class silicon takes ~3 s, and re-initializing
            // it sooner throws 0x80001000 and churns forever. Once it releases cleanly the reconnect
            // succeeds, so the loop ends in playback rather than an endless re-init storm.
            if (!connectivity.isOnlineNow()) {
                buffering.value = false
                error.value = PlaybackFailure.NoInternet
            } else if (item().liveStallReconnects >= MAX_LIVE_RECONNECTS) {
                // Bounded, like every other live recovery path. The reconnect below keeps the
                // item's state (resetRetries = false) — retry() would hand the channel a fresh
                // budget on every attempt and loop forever behind a spinner. The stall watchdog
                // clears the counter only after sustained playback (LiveHealthClock), so this
                // fires on a channel that keeps dying.
                android.util.Log.w(OwnTVPlayer.TAG, "live died mid-play — reconnect budget exhausted after $MAX_LIVE_RECONNECTS attempts, surfacing error")
                LiveDiagnosticsLog.event("mpv live mid-play reconnects exhausted ($MAX_LIVE_RECONNECTS) — surfacing error")
                load().expectingPlayback = false
                isPlaying.value = false
                buffering.value = false
                error.value = PlaybackFailure.LostConnection
            } else {
                item().liveStallReconnects++
                android.util.Log.w(OwnTVPlayer.TAG, "live died mid-play — reconnect attempt ${item().liveStallReconnects}/$MAX_LIVE_RECONNECTS")
                buffering.value = true
                val gen = loadGeneration()
                scope.launch {
                    delay(LIVE_RECONNECT_DELAY_MS)
                    val url = currentUrl()
                    if (gen == loadGeneration() && url != null) reloadLive(url, false) else buffering.value = false
                }
            }
        } else if (!isLiveContent() && currentUrl() != null) {
            // A VOD finished. If it reached the end (position is at/near the duration — not a
            // mid-stream drop), continue with whatever follows it — see [advanceAfterNaturalEnd].
            val dur = duration.value
            val pos = position.value
            val reachedEnd = reachedEnd(dur, pos)
            if (reachedEnd) {
                advanceAfterNaturalEnd()
            } else {
                // The item did NOT reach its end: the provider dropped the connection mid-film.
                // Nothing used to handle this — mpv went idle, the last frame stayed on screen and
                // the app said nothing, so a cut-off movie was indistinguishable from a frozen one.
                // One silent reload from the current position (the common cause is a transient
                // drop), then an honest error. Live's equivalent is the branch above.
                // A catch-up archive is exempt from the reload: the panel serves it with no Range
                // support, so reopening at an offset fails outright ("not formatted for streaming")
                // — the very trap [resumePositionForHandoff] exists for. It goes straight to the
                // error, which is still better than the silent freeze it used to get.
                // "Reconnect attempts" (default 1, the single reload films always had), earned
                // back by a minute of playback since the last one — see [FilmNetwork.nextReconnect].
                val budget = settingsBinder.playbackSettings.value?.vodReconnects ?: 1
                val next = FilmNetwork.nextReconnect(item().midStreamReloads, item().midStreamReloadAtMs, pos, budget)
                if (next != null && !item().archiveThisItem && currentUrl() != null) {
                    item().midStreamReloads = next
                    item().midStreamReloadAtMs = pos
                    android.util.Log.w(OwnTVPlayer.TAG, "VOD ended mid-stream at ${pos}ms of ${dur}ms — reloading from position ($next/$budget)")
                    buffering.value = true
                    val gen = loadGeneration()
                    scope.launch {
                        delay(DECODER_RELEASE_MS)
                        val reloadUrl = currentUrl()
                        if (gen == loadGeneration() && reloadUrl != null) {
                            reload(reloadUrl, false, false)
                        } else {
                            buffering.value = false
                        }
                    }
                } else {
                    android.util.Log.w(OwnTVPlayer.TAG, "VOD ended mid-stream at ${pos}ms of ${dur}ms, reconnects spent — surfacing error")
                    isPlaying.value = false
                    buffering.value = false
                    error.value = decodeRescue.vodErrorMessage(PlaybackFailure.LostConnection)
                }
            }
        }
    }
}
