package tv.own.owntv.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.LivePreviewEngine.State
import tv.own.owntv.player.LivePreviewPolicies.DECODER_REBUILD_DELAY_MS
import tv.own.owntv.player.LivePreviewPolicies.HLS_DEADLINE_MISSES_TO_RECONNECT
import tv.own.owntv.player.LivePreviewPolicies.MAX_RECONNECTS
import tv.own.owntv.player.LivePreviewPolicies.RECONNECT_GIVE_UP_MS
import tv.own.owntv.player.LivePreviewPolicies.RESPONSE_DEADLINE_MS
import tv.own.owntv.player.LivePreviewPolicies.SESSION_BUSY_RETRY_MS
import tv.own.owntv.player.LivePreviewPolicies.hlsHttpReconnectDelayMs
import tv.own.owntv.player.LivePreviewPolicies.reconnectDelayMs

@UnstableApi
internal class LiveRecoveryLadder(
    private val context: Context,
    private val diagnostics: PlayerDiagnostics,
    private val mainHandler: Handler,
    private val scope: () -> CoroutineScope,
    private val flows: LiveEngineFlows,
    private val session: LiveSessionState,
    private val reconnectUrlProvider: () -> tv.own.owntv.core.stalker.ReconnectUrlProvider?,
    private val receivingData: () -> Boolean,
    private val lifecycle: () -> LiveExoLifecycle,
    private val liveStreamInfo: () -> LiveStreamInfo,
    private val httpStack: () -> LiveHttpStack,
    private val settingsAndAudio: () -> LiveSettingsAndAudio,
    private val trackControls: () -> LiveTrackControls,
    private val liveProviderBackOff: () -> LiveProviderBackOff,
    private val healthWatchdogs: () -> LiveHealthWatchdogs,
) {
    private val tune: TuneState get() = session.tune
    private var currentUrl: String?
        get() = session.currentUrl
        set(value) { session.currentUrl = value }
    private val activeIsHls: Boolean get() = session.activeIsHls
    private val currentDrm: tv.own.owntv.core.drm.DrmConfig? get() = session.currentDrm
    private val tunedDirectSource: String? get() = session.tunedDirectSource

    /**
     * Whether the reconnect ladder is finished: [MAX_RECONNECTS] attempts, or [RECONNECT_GIVE_UP_MS] of
     * reconnecting since the picture last played, whichever comes first. The count alone assumed attempts
     * fail promptly; the time bound is what keeps "~2 minutes" true when they don't.
     */
    fun ladderSpent(nowMs: Long): Boolean =
        tune.retryCount >= MAX_RECONNECTS ||
            (tune.failingSinceMs > 0L && nowMs - tune.failingSinceMs >= RECONNECT_GIVE_UP_MS)

    /** Terminal failure of the current load that is NOT worth another reconnect: stand the watchdogs down
     *  and surface an error so the ViewModel can retry elsewhere (TS variant / mpv) immediately. */
    fun failLoad(
        reason: String,
        /** What the screen says; by default worked out from [reason]. */
        failure: PlaybackFailure = PlayerErrors.visibleFailure(
            reason, currentUrl,
            // Not one answer came: that is all there is to say about this channel.
            if (tune.answered || TimeshiftServer.isLocal(currentUrl)) PlaybackFailure.Channel else PlaybackFailure.LostConnection,
        ),
    ) {
        healthWatchdogs().cancelAll()
        // A panel's "wait N s" counting down would otherwise re-open the channel after this error is on screen.
        liveProviderBackOff().cancelProviderBackOff()
        tune.gaveUp = true
        flows.stalledSinceMs.value = null
        flows.isPlaying.value = false; flows.buffering.value = false
        // A FairPlay channel keeps its own message through the ladder's give-up, which fails it again.
        flows.error.value = if (currentDrm?.scheme == tv.own.owntv.core.drm.DrmConfig.Scheme.FAIRPLAY) PlaybackFailure.FairPlay
            else failure
        flows.errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(reason), liveStreamInfo().exoSpec(), reason)
        flows.state.value = State.ERROR
        // A load can fail while the picture is still running (a stall verdict, a watchdog). When the
        // ladder has no other rung, the channel would keep playing and sounding under the error screen.
        // Retry re-tunes through play(), which prepares again.
        lifecycle().player?.takeIf { it.playbackState != Player.STATE_IDLE }?.let {
            tune.stoppingIntentionally = true
            it.stop()
        }
    }

    /** [failLoad] with the last word: neither another format nor the other player is tried (see [LivePreviewEngine.terminal]). */
    fun failTerminally(reason: String, failure: PlaybackFailure) {
        tune.terminal = true
        failLoad(reason, failure)
    }

    /** Live auto-reconnect: re-fetch [currentUrl] from the live edge after a mid-stream error/stall. Backs
     *  off and gives up after [MAX_RECONNECTS] attempts or RECONNECT_GIVE_UP_MS, whichever comes first
     *  (then the HUD's Retry button takes over).
     *  tune.retryCount is reset to 0 as soon as playback goes healthy again (STATE_READY).
     *
     *  For an expiring-URL source (Stalker) the reconnect must NOT replay the now-dead
     *  resolved URL — a [reconnectUrlProvider] mints a fresh one first (null/absent → replay as-is,
     *  which is correct for M3U/Xtream and direct-URL Stalker portals). */
    fun reconnect(
        reason: String,
        fastHlsHttpRecovery: Boolean = false,
        immediate: Boolean = false,
        /** The panel refused for a session still in use: a fixed wait, not counted as an attempt. */
        sessionBusy: Boolean = false,
    ) {
        healthWatchdogs().cancelAll(); liveStreamInfo().cancelFpsRefresh()
        val p = lifecycle().player
        val url = currentUrl
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (p == null || url == null || ladderSpent(nowMs)) {
            val failingSecs = if (tune.failingSinceMs > 0L) (nowMs - tune.failingSinceMs) / 1000 else 0L
            LiveDiagnosticsLog.event("reconnect exhausted ($reason) at ${tune.retryCount}/$MAX_RECONNECTS after ${failingSecs}s — giving up")
            tune.gaveUp = true
            flows.stalledSinceMs.value = null
            flows.state.value = State.ERROR; flows.isPlaying.value = false; flows.buffering.value = false
            // The err: line under the error. With nothing more specific to show, say what happened rather
            // than the last reconnect's internal trigger ("buffering stalled" read as a double negative).
            val raw = tune.lastCodecError ?: diagnostics.recentError()
                ?: "no data for ${failingSecs}s; gave up after ${tune.retryCount} reconnects"
            flows.error.value = PlayerErrors.visibleFailure(raw, currentUrl, PlaybackFailure.LostConnection)
            flows.errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), liveStreamInfo().exoSpec(), raw)
            return
        }
        if (tune.failingSinceMs == 0L) tune.failingSinceMs = nowMs // a fresh run, or the picture came back since
        if (!sessionBusy) tune.retryCount++
        tune.reconnectPending = true
        flows.error.value = null; flows.errorInfo.value = null; flows.state.value = State.LOADING; flows.buffering.value = true
        LiveDiagnosticsLog.event("reconnect attempt ${tune.retryCount}/$MAX_RECONNECTS reason=$reason")
        // A brief HTTP failure on HLS reconnects fast (segments are small and the next one is seconds
        // away), but it does NOT get its retry count forgiven here: only [healthyReset] — sustained
        // playback — clears the ladder. Forgiving on a bare READY let a feed that died 10 s later loop
        // forever without ever reaching the honest "Lost connection" end state.
        val delayMs = when {
            immediate -> 0L
            sessionBusy -> SESSION_BUSY_RETRY_MS
            fastHlsHttpRecovery -> hlsHttpReconnectDelayMs(tune.retryCount)
            else -> reconnectDelayMs(tune.retryCount)
        }
        // Resolve a fresh URL off-main (Stalker create_link is a network call) before the delayed reload.
        val provider = reconnectUrlProvider()
        // The tune this reconnect belongs to: the same address tuned again is a different tune.
        val forTune = tune
        scope().launch {
            val fresh = if (provider != null) {
                withContext(Dispatchers.IO) {
                    runCatching { provider.freshUrl() }
                        .onFailure { LiveDiagnosticsLog.event("reconnect fresh-url failed: ${it.message}") }
                        .getOrNull()
                }
            } else null
            // Coalesce the backoff delay with the resolve: whichever is later wins, but the resolve must
            // complete before we reload. Post the reload so it lands on the main thread's Looper after delay.
            lateinit var reload: Runnable
            reload = Runnable {
                // Only its own: a reload left over from a channel since left must not clear the current one's.
                if (pendingReload === reload) pendingReload = null
                if (tune !== forTune) return@Runnable // a newer tune, even of the same address: not its reconnect
                if (currentUrl != url) { tune.reconnectPending = false; return@Runnable } // superseded (zapped / stopped)
                tune.reconnectPending = false
                // Media3 kept retrying during the delay and got the stream back by itself. Re-preparing now
                // would tear down a stream that is already playing or already refilling — measured: a
                // recovered channel was restarted 11s later, and a response already 450 KB in was thrown
                // away (+3s).
                // Refilling means bytes are arriving, not that something is buffered: an HLS stall starts with
                // a few hundred ms still in the buffer, and counting that skipped every reconnect of a 90 s
                // outage. Recent bytes also cover a connection that has answered but not yet buffered a sample.
                val playing = p.playbackState == Player.STATE_READY && flows.state.value == State.PLAYING
                val refilling = p.playbackState == Player.STATE_BUFFERING && receivingData()
                if (playing || refilling) {
                    LiveDiagnosticsLog.event("reconnect skipped — the stream came back on its own")
                    // Still buffering: if this refill stalls again, the watchdog reconnects as usual.
                    if (refilling) healthWatchdogs().armStallWatchdog()
                    return@Runnable
                }
                val loadUrl = fresh ?: url // null provider/result → replay the (still-valid) stored URL
                if (fresh != null && fresh != url) {
                    currentUrl = fresh // adopt the refreshed URL so a later reconnect compares against it
                    LiveDiagnosticsLog.event("reconnect re-resolved expiring URL (${HttpClient.redactUrl(fresh)})")
                }
                runCatching {
                    lifecycle().reprepare(p, loadUrl) // fresh fetch (live edge)
                }.onFailure { flows.state.value = State.ERROR; flows.error.value = PlaybackFailure.LostConnection }
                // The player can stay in BUFFERING across the re-prepare, so no state change re-arms the
                // watchdog — and without it a reconnect that doesn't open would be the ladder's last.
                if (tune.hasPlayed && !tune.gaveUp) {
                    healthWatchdogs().armStallWatchdog()
                }
            }
            if (tune !== forTune) return@launch // tuned again while the fresh URL was resolved
            pendingReload = reload
            mainHandler.postDelayed(reload, delayMs)
        }
    }

    fun onResponseDeadlineMissed(host: String) {
        val misses = httpStack().deadlineMisses.incrementAndGet()
        LiveDiagnosticsLog.event(
            "no response from ${HttpClient.redactHost(host)} within ${RESPONSE_DEADLINE_MS}ms — request abandoned ($misses in a row)",
        )
        // HLS keeps refreshing and fetching from the media server the panel picked, so Media3's retry goes
        // straight back to the silent one. Twice in a row on a channel that played: rejoin through the
        // panel, which picks again. (Raw TS needs nothing more: each retry already goes through the panel.)
        if (activeIsHls && tune.hasPlayed && !tune.gaveUp && !tune.reconnectPending &&
            misses >= HLS_DEADLINE_MISSES_TO_RECONNECT
        ) {
            httpStack().deadlineMisses.set(0)
            reconnect("media server not answering", immediate = true)
        }
    }

    /** The scheduled reload of a pending [reconnect], so an answer from the server can bring it forward. */
    var pendingReload: Runnable? = null

    /**
     * A live HLS segment came back 403/404/410. Only a 403 on a load that has never delivered a segment is
     * evidence here ([SegmentRefusals]); the reconnect and the live-edge recovery handle the rest.
     *
     * The traced panel signs every segment URL with a short-lived token and then answers **all** of them
     * `403 "Invalid token 2"` while the playlist itself keeps returning 200 — not one segment of the
     * eight in the window ever succeeded. Media3 can only re-issue the exact URL it resolved from the
     * playlist snapshot, so there is no offset, buffer size or retry count that rescues this: an earlier
     * attempt at moving the playhead 40/60/90 s back into the window failed at every rung, because
     * sitting further back makes the token *more* stale, not less.
     *
     * So the moment [LiveStreamQuirks.REFUSALS_BEFORE_HANDOFF] *distinct* segments have been refused,
     * stop: flag it for the ViewModel, which hands the channel to mpv — FFmpeg re-reads the playlist and
     * fetches with a fresh token, which is exactly why the same channel plays there. What is remembered of
     * it is the tune controller's to decide ([SegmentLessons]); the preview alone teaches nothing.
     */
    fun noteSegmentRefusal(segmentUri: String, status: Int) {
        if (currentUrl == null) return
        val segments = tune.segments
        if (!segments.onRefused(segmentUri, status)) return
        if (segments.count == 1) liveStreamInfo().logHlsPlaylist("segment HTTP $status")
        LiveDiagnosticsLog.event(
            "segment refused (HTTP $status) ${segments.count}/${LiveStreamQuirks.REFUSALS_BEFORE_HANDOFF} " +
                "distinct segments on this load, none delivered",
        )
        if (!segments.proved) return
        if (flows.segmentsRefused.value) return // already handed over
        LiveDiagnosticsLog.event("provider refuses its own signed segment URLs — ExoPlayer cannot re-sign them")
        flows.segmentsRefused.value = true
        // The user sees a channel that "just works after a pause" — this is the line that explains why,
        // and it is the one piece of evidence a provider-specific report needs.
        PlaybackErrorLog.event(
            context, "ExoPlayer", live = true,
            reason = PlayerFailureReason.MPV_HANDOFF,
            detail = "provider refused $status on ${segments.count} signed segment URLs",
        )
    }

    /**
     * Try the channel's other endpoint form once: `…/ch.m3u8` ⇄ `…/ch.ts`, query kept intact.
     *
     * mpv has had this rung for a long time; ExoPlayer had none, so a panel that publishes one form in
     * the playlist and serves the other could only be rescued by handing the whole channel over — a
     * visible engine swap for what is one character of URL. Once per load, and only for a genuine
     * format failure ([LivePreviewPolicies.isFormatFailure]); if the sibling fails too, the normal ERROR path runs and the
     * fallback ladder continues exactly as before.
     */
    fun retryAlternateFormat() {
        val p = lifecycle().player ?: return
        val url = currentUrl ?: return
        tune.altFormatRetryDone = true
        val alt = LiveStreamQuirks.alternateFormatUrl(url)?.takeIf { it != url } ?: return
        // A channel already known to have no HLS sibling shouldn't be asked for one again this session.
        if (LiveStreamQuirks.isExplicitHlsUrl(alt) && LiveStreamQuirks.lacksHlsVariant(url)) return
        currentUrl = alt
        tune.forceHlsForCurrentLoad = false
        tune.responseWasHls = false
        tune.forceDashForCurrentLoad = false
        tune.responseWasDash = false
        showReopening()
        LiveDiagnosticsLog.event("stream didn't open — trying the ${alt.substringBefore('?').substringAfterLast('.')} form of this channel")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "trying alternate format: ${HttpClient.redactUrl(alt)}")
        reopenLater(p, alt)
    }

    /**
     * Try the same channel once more under [HttpClient.FALLBACK_USER_AGENT].
     *
     * For the WAF that refuses the default player identity outright (quirk 3 in [LiveStreamQuirks]).
     * Worth answering here rather than leaving it to the fallback ladder: mpv sends the same default UA,
     * so without this the channel walks the entire ladder and dies at the far end looking exactly like a
     * dead provider. The lesson is remembered panel-wide, so the rest of the playlist opens first time.
     */
    fun retryWithFallbackUserAgent() {
        val p = lifecycle().player ?: return
        val url = currentUrl ?: return
        tune.uaRetryDone = true
        httpStack().currentUa = HttpClient.FALLBACK_USER_AGENT
        LiveStreamQuirks.rememberBlocksDefaultUserAgent(url)
        showReopening()
        LiveDiagnosticsLog.event("provider refused the default User-Agent — retrying as ${HttpClient.FALLBACK_USER_AGENT}")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "default User-Agent refused — retrying once as ${HttpClient.FALLBACK_USER_AGENT}")
        reopenLater(p, url)
    }

    /**
     * The learned HLS route could not parse this channel: reopen it as plain TS for this tune only. The
     * lesson itself is not touched here — a dead channel or an HTML stub fails both ways and proves nothing
     * about the panel. It is dropped in `onRenderedFirstFrame` once the TS open actually shows a picture.
     */
    fun retryWithoutHostHlsLesson() {
        val p = lifecycle().player ?: return
        val url = currentUrl ?: return
        tune.hlsFromHostLesson = false
        tune.hlsLessonIgnored = true
        showReopening()
        LiveDiagnosticsLog.event("learned HLS route could not parse this channel — retrying it as TS")
        reopenLater(p, url)
    }

    fun retryRedirectedStreamAsHls() {
        val p = lifecycle().player ?: return
        val url = currentUrl ?: return
        tune.redirectedHlsRetryDone = true
        tune.forceHlsForCurrentLoad = true
        // Panel-wide lesson, not a per-channel one: every other channel here — and mpv, if we hand over —
        // now starts as HLS instead of repeating this failure.
        LiveStreamQuirks.rememberHlsRedirect(url)
        showReopening()
        LiveDiagnosticsLog.event("redirected .ts response is HLS — retrying with HlsMediaSource")
        reopenLater(p, url)
    }

    /**
     * The last rung: re-open this channel at the panel's own `direct_source` address.
     *
     * Unlike every other rung this changes the URL, so the container lessons learned about the old one
     * are cleared — the new address may well be a different shape, and carrying `forceHls` across would
     * route it on evidence that no longer applies. Exactly what [retryAlternateFormat] does, and for
     * the same reason.
     */
    fun retryDirectSource() {
        val p = lifecycle().player ?: return
        val previous = currentUrl ?: return
        val target = tunedDirectSource?.trim()?.takeIf { it.isNotEmpty() } ?: return
        tune.directSourceRetryDone = true
        currentUrl = target
        tune.forceHlsForCurrentLoad = false
        tune.responseWasHls = false
        tune.forceDashForCurrentLoad = false
        tune.responseWasDash = false
        showReopening()
        LiveDiagnosticsLog.event("every rung spent — retrying at the panel's direct_source address")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "trying direct_source: ${HttpClient.redactUrl(target)}")
        reopenLater(p, target, messageUrl = previous)
    }

    /**
     * The DASH twin of [retryRedirectedStreamAsHls]: the response was an MPD but the load was opened
     * with the progressive extractor, which cannot parse XML. Re-open the SAME URL as DASH.
     *
     * This rung is what closes the gap the declaration cannot reach. An M3U entry can say
     * `manifest_type=mpd` and be routed correctly on the first attempt; a Stalker `cmd` and an Xtream
     * live URL carry no declaration at all and never can, so for those this is the only route to DASH
     * that exists.
     */
    fun retryRedirectedStreamAsDash() {
        val p = lifecycle().player ?: return
        val url = currentUrl ?: return
        tune.redirectedDashRetryDone = true
        tune.forceDashForCurrentLoad = true
        // Panel-wide lesson, not a per-channel one — same reasoning as the HLS rung above.
        LiveStreamQuirks.rememberDashRedirect(url)
        showReopening()
        LiveDiagnosticsLog.event("response is a DASH manifest — retrying with DashMediaSource")
        reopenLater(p, url)
    }

    /** A retry is under way: spinner up, the failure it answers cleared. */
    fun showReopening() {
        flows.state.value = State.LOADING; flows.buffering.value = true
        flows.error.value = null; flows.errorInfo.value = null
    }

    /**
     * Open [url] again on [p] after [delayMs] (otherwise on the next turn of the main loop), unless a newer
     * tune, even of the same address, or another address took over meanwhile: the one guard every retry
     * needs.
     */
    fun reopenLater(p: ExoPlayer, url: String, messageUrl: String? = url, delayMs: Long = 0L) {
        val forTune = tune
        mainHandler.postDelayed({
            if (tune !== forTune || currentUrl != url) return@postDelayed
            reopen(p, url, messageUrl)
        }, delayMs)
    }

    /**
     * Prepare [url] on [p] again. When that throws, it is the engine's error: the provider's own words
     * for [messageUrl] when it gave some, otherwise the plain "couldn't play this channel".
     */
    fun reopen(p: ExoPlayer, url: String, messageUrl: String?) {
        runCatching {
            lifecycle().reprepare(p, url)
        }.onFailure {
            flows.state.value = State.ERROR
            flows.buffering.value = false
            val raw = it.message.orEmpty()
            flows.error.value = messageUrl?.let { u -> PlayerErrors.visibleFailure(raw, u, PlaybackFailure.Channel) }
                ?: PlaybackFailure.Channel
            flows.errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), liveStreamInfo().exoSpec(), it.message)
        }
    }

    /**
     * Recovery from a decoder that died **before the first frame**.
     *
     * Observed on Realtek TVs with 4K HEVC raw-TS: the codec is created, `format_supported=YES`, and
     * ~1.5s later `MediaCodec.dequeueOutputBuffer` throws IllegalStateException — `Decoder failed:
     * OMX.realtek.video.decoder`. The MediaCodec is then permanently wedged, but a NEW one plays the
     * very same stream: that is exactly what the HUD's compatibility-mode toggle used to achieve by
     * hand (mpv, then back to ExoPlayer on a freshly built player). ExoPlayer's own retry can't fix it
     * because `prepare()` reuses the wedged codec, so the player instance itself has to go.
     *
     * Up to three times per load, each after a longer wait ([LiveStartRungs.decoderRebuildDelayMs]): when
     * they are spent the normal ERROR path runs and the tune controller hands the channel to mpv as before.
     * A genuinely undecodable channel pays those attempts before the fallback; the "Give up after" alarm
     * still ends the tune on time.
     */
    fun rebuildDecoderAndRetry(why: String) {
        if (currentUrl == null) return
        val delayMs = LiveStartRungs.decoderRebuildDelayMs(tune.decoderRebuilds) ?: return
        tune.decoderRebuilds++
        LiveDiagnosticsLog.event("decoder failed before first frame ($why) — rebuild ${tune.decoderRebuilds} in ${delayMs}ms")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "decoder failure before first frame — rebuild ${tune.decoderRebuilds} in ${delayMs}ms")
        rebuildDecoderAndSurface(delayMs)
    }

    /** Release the player and its codec, recreate the surface, and reopen the current channel on both. */
    fun rebuildDecoderAndSurface(delayMs: Long = DECODER_REBUILD_DELAY_MS) {
        val url = currentUrl ?: return
        val forTune = tune
        flows.state.value = State.LOADING; flows.buffering.value = true
        flows.error.value = null; flows.errorInfo.value = null
        // Drop the whole player: removeListener first so this release doesn't come back as STATE_IDLE.
        lifecycle().letPlayerGo()
        lifecycle().sawUhd = false
        // A fresh codec alone does NOT rescue this — the dead native window has to go too, or the retry
        // reproduces the identical failure. See [LiveExoLifecycle.recreateSurface].
        lifecycle().recreateSurface()
        // The old surface is forgotten and the prepare held for the new one, as in [LiveExoLifecycle.releaseDecoderForUhd]:
        // a codec started on the old window and then moved can stop showing frames.
        lifecycle().surface = null
        lifecycle().awaitingFreshSurface = true
        // Let the OMX component actually tear down before the replacement asks for it — the same
        // reason the mpv→ExoPlayer swap in LiveViewModel waits before re-tuning.
        mainHandler.postDelayed({
            // Zapped away or stopped while we waited, or the tune was given up ("Give up after"): a
            // rebuild landing after that would bring a channel the HUD has already failed back to life.
            if (tune !== forTune || currentUrl != url || tune.gaveUp) return@postDelayed
            runCatching {
                val p = lifecycle().build().also { lifecycle().player = it }
                lifecycle().surface?.let { p.setVideoSurface(it) }
                settingsAndAudio().applyMute(force = true)
                // A rebuilt player is a blank player: it knows nothing of the user's audio/subtitle
                // language preferences, and nothing of Audio Mode being on. Without these two the retry
                // came back in the wrong language, and with the video track re-enabled behind an
                // Audio Mode session that had deliberately released the surface — exactly what a fresh
                // tune re-applies at the same point in play().
                settingsAndAudio().applyLanguagePrefs()
                trackControls().setVideoTrackDisabled(flows.audioOnly.value)
                lifecycle().prepareOnFreshSurface(p, url)
            }.onFailure {
                LiveDiagnosticsLog.event("decoder rebuild failed: ${it.message}")
                flows.state.value = State.ERROR
                flows.error.value = PlaybackFailure.Channel
                flows.errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(it.message ?: ""), liveStreamInfo().exoSpec(), it.message ?: "")
            }
        }, delayMs)
    }
}
