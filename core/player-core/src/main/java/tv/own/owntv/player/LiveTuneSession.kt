package tv.own.owntv.player

import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.LivePreviewEngine.State
import tv.own.owntv.player.LivePreviewPolicies.FAIRPLAY_REASON
import tv.own.owntv.player.LivePreviewPolicies.HANGING_ON_SURFACE_MS
import tv.own.owntv.player.LivePreviewPolicies.HANGING_ON_ZAP_MS
import tv.own.owntv.player.LivePreviewPolicies.MAX_RETIRED

@UnstableApi
internal class LiveTuneSession(
    private val streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    private val diagnostics: PlayerDiagnostics,
    private val scope: () -> CoroutineScope,
    private val engineId: () -> String,
    private val flows: LiveEngineFlows,
    private val session: LiveSessionState,
    private val reconnectUrlProvider: () -> tv.own.owntv.core.stalker.ReconnectUrlProvider?,
    private val lifecycle: () -> LiveExoLifecycle,
    private val liveStreamInfo: () -> LiveStreamInfo,
    private val httpStack: () -> LiveHttpStack,
    private val settingsAndAudio: () -> LiveSettingsAndAudio,
    private val trackControls: () -> LiveTrackControls,
    private val liveProviderBackOff: () -> LiveProviderBackOff,
    private val healthWatchdogs: () -> LiveHealthWatchdogs,
    private val recoveryLadder: () -> LiveRecoveryLadder,
) {
    private var tune: TuneState
        get() = session.tune
        set(value) { session.tune = value }
    private var currentUrl: String?
        get() = session.currentUrl
        set(value) { session.currentUrl = value }

    /** Reads it again; nothing is known of a file with a fixed length (a provider's filler clip). */
    fun updateLivePicture() {
        val now = flows.livePicture.value ?: return
        val tracks = tune.videoTracks
        val size = if (tracks == null || tune.fixedLength || hasFixedLength()) null else VideoQuality.bestSize(tracks, flows.videoSize.value)
        flows.livePicture.value = now.copy(size = size)
    }

    private fun hasFixedLength(): Boolean {
        val timeline = lifecycle().player?.currentTimeline?.takeIf { !it.isEmpty } ?: return false
        val window = timeline.getWindow(0, androidx.media3.common.Timeline.Window())
        return !window.isPlaceholder && !window.isLive && !window.isDynamic && window.durationUs != androidx.media3.common.C.TIME_UNSET
    }

    /** Start (or switch to) [url] as a muted/unmuted preview. Never throws — a stream ExoPlayer can't set
     *  up just falls back to the channel logo (the full mpv player can still play it). [meta] populates the
     *  full-screen HUD title when this preview is promoted. [userAgent] is the per-source custom UA.
     *  [prerollSecsOverride] = the tuned channel's playlist "Pre-buffer" override in seconds; null follows
     *  the global setting. */
    fun play(
        url: String,
        muted: Boolean,
        meta: MediaMeta = MediaMeta(),
        userAgent: String? = null,
        prerollSecsOverride: Int? = null,
        /** This playlist's Live latency override; null follows the global setting. */
        liveBufferOverride: LiveBuffer.Override? = null,
        /** Per-channel HTTP headers serialized as `Key: Value` per line (M3U); null for none. */
        httpHeaders: String? = null,
        /** Widevine/ClearKey licence details for this channel; null for an unprotected stream. */
        drmConfig: String? = null,
        /** The container this channel declares for itself (M3U `#KODIPROP:…manifest_type`), as
         *  [tv.own.owntv.core.player.ManifestType.key]; null means "infer from the URL", which is what
         *  every channel did before v43. */
        manifestType: String? = null,
        /** The panel's own URL for this channel (Xtream `direct_source`); a LAST-RESORT retry only,
         *  never the URL tuned first — see [tv.own.owntv.core.database.entity.ChannelEntity.directSource]. */
        directSource: String? = null,
    ) {
        LiveDiagnosticsLog.event("play() engine=${engineId()} url=${HttpClient.redactUrl(url)} muted=$muted")
        // The player still hangs on the channel being left: this one starts on a new player at once.
        if (lifecycle().pulse.silentMs(lifecycle().player) >= HANGING_ON_ZAP_MS) lifecycle().retirePlayer("the next channel was chosen")
        flows.pictureAt.value = null
        // THE reset. Everything a new channel must not inherit from the previous one lives in
        // [TuneState], so forgetting it is one assignment that cannot be partially done.
        tune = TuneState(playStartedMs = android.os.SystemClock.elapsedRealtime())
        // The CH+/− press that caused this tune (if any) is claimed now, so only this tune is timed from it.
        val zapPress = ZapTiming.shared.claim(tune.playStartedMs)
        if (zapPress != null) lifecycle().fullScreenAskedMs = null
        healthWatchdogs().firstFrameGate.arm(tune.playStartedMs, zapPress)
        httpStack().deadlineMisses.set(0); httpStack().deadlineArmed = false
        lifecycle().cancelPrepareOnSurface() // the previous channel's held prepare
        flows.stalledSinceMs.value = null
        recoveryLadder().pendingReload = null // the previous channel's; an answer on this one must never bring it forward
        // Read BEFORE the player is (re)built below — the load control is fixed at construction.
        settingsAndAudio().prerollOverrideSecs = prerollSecsOverride
        settingsAndAudio().liveBufferOverride = liveBufferOverride
        // Remember the request identity for the recovery paths (see [LiveSessionState.tunedUserAgent]).
        session.tunedUserAgent = userAgent; session.tunedPrerollSecs = prerollSecsOverride; session.tunedHttpHeaders = httpHeaders
        session.tunedLiveBufferOverride = liveBufferOverride
        session.tunedDrmConfig = drmConfig
        session.tunedManifestType = manifestType
        session.tunedDirectSource = directSource
        session.currentDrm = tv.own.owntv.core.drm.DrmConfig.decode(drmConfig)
        session.currentManifestType = tv.own.owntv.core.player.ManifestType.decode(manifestType)
        httpStack().currentHeaders = StreamHeaders.decode(httpHeaders)
        // A channel's own User-Agent is more specific than the playlist-wide one, so it wins.
        val configuredUa = StreamHeaders.userAgentOf(httpStack().currentHeaders) ?: userAgent?.takeIf { it.isNotBlank() }
        session.uaIsCustom = configuredUa != null
        // A panel already caught refusing the default identity starts on the fallback one, so only the
        // channel that discovered the block ever pays for the retry (see [LiveStreamQuirks], quirk 3).
        httpStack().currentUa = configuredUa
            ?: HttpClient.FALLBACK_USER_AGENT.takeIf { LiveStreamQuirks.blocksDefaultUserAgent(url) }
            ?: HttpClient.DEFAULT_USER_AGENT
        diagnostics.start(); diagnostics.markLoad()
        settingsAndAudio().muted = muted
        currentUrl = url
        flows.segmentsRefused.value = false; flows.audioRuns.value = false
        // A new tune supersedes any wait the previous channel was serving (the user zapped away).
        liveProviderBackOff().cancelProviderBackOff()
        healthWatchdogs().cancelAll(); liveStreamInfo().cancelFpsRefresh()
        trackControls().cancelAudioOnlyConfirmation()
        flows.audioCount.value = 0
        flows.subCount.value = 0
        flows.subtitleOn.value = false; flows.cues.value = emptyList(); flows.audioUnsupported.value = false
        flows.noVideoDetected.value = false
        flows.audioOnlyMedia.value = false // re-decided from this stream's own track list
        flows.videoAspect.value = null; flows.videoSize.value = null; flows.streamChips.value = emptyList(); flows.videoFps.value = null
        flows.videoRes.value = null
        flows.error.value = null
        flows.errorInfo.value = null
        liveStreamInfo().throughputTracker.reset(); liveStreamInfo().fpsSample.resetAll(); liveStreamInfo().ptsRate.reset(); healthWatchdogs().resetWatchersForNewTune(); flows.smoothnessHint.value = false; liveStreamInfo().dropsBaseline = currentDroppedFrames(lifecycle().player)
        flows.currentMeta.value = meta
        flows.livePicture.value = meta.contentKey?.takeIf { !TimeshiftServer.isLocal(url) }?.let { LivePicture(it) }
        flows.zoomMode.value = settingsAndAudio().defaultZoom // start new content at the user's default zoom, same as mpv/VOD
        // A different channel starts at normal volume. Re-opening the SAME one does not: a retry, a
        // decoder rebuild or a screensaver restore is the same channel continuing, and dropping the
        // boost there made a quiet channel go quiet again every time the stream hiccuped.
        // A saved copy re-opened at another point (a rewind) is the same channel continuing too.
        val sameChannelReopen = url == session.lastTunedUrl || TimeshiftServer.sameBuffer(url, session.lastTunedUrl)
        session.lastTunedUrl = url
        flows.volume.value = when {
            muted -> 0
            sameChannelReopen -> flows.volume.value.coerceAtLeast(settingsAndAudio().defaultVolume)
            else -> settingsAndAudio().defaultVolume
        }
        if (!sameChannelReopen) {
            settingsAndAudio().preMuteVolume = null // a HUD mute's level belongs to the channel it was made on
            settingsAndAudio().applyAudioDelay(settingsAndAudio().baseAudioDelayMs)
            flows.audioDelayRemembered.value = false
            flows.videoQualityPick.value = null // a Quality pick belongs to the channel it was made on
        }
        flows.videoQualities.value = emptyList()
        trackControls().applyRememberedPrefs(meta.contentKey ?: url)
        trackControls().recallTracks(meta.contentKey ?: url)
        // Apple FairPlay: no Android device can decrypt it, so opening it would only end in a licence
        // failure. Say so at once (failLoad also stops the previous channel).
        if (session.currentDrm?.scheme == tv.own.owntv.core.drm.DrmConfig.Scheme.FAIRPLAY) {
            LiveDiagnosticsLog.event("FairPlay-protected channel — not playable on Android")
            recoveryLadder().failLoad(FAIRPLAY_REASON)
            return
        }
        flows.state.value = State.LOADING
        flows.buffering.value = true
        runCatching {
            // A LoadControl is fixed when the player is constructed, and this engine keeps ONE player alive
            // across tunes — so a setting changed while nothing was playing, or a per-playlist override that
            // differs from the last channel's, would otherwise never take effect (the "Pre-buffer
            // does nothing" report). Drop the player whenever the numbers it was built with no longer match.
            val wanted = LiveBuffer.loadControlFor(settingsAndAudio().effectiveLiveBufferSecs(), settingsAndAudio().effectivePrerollSecs())
            if (lifecycle().player != null && (settingsAndAudio().builtLoadControl != wanted || (settingsAndAudio().memoryPressure && !settingsAndAudio().builtLowRam) || settingsAndAudio().builtTunneled != settingsAndAudio().wantTunneling() ||
                    settingsAndAudio().builtHwDecoding != settingsAndAudio().hwDecodingEnabled)) {
                LiveDiagnosticsLog.event("player stale (load_control was=${settingsAndAudio().builtLoadControl} want=$wanted, hw decoding was=${settingsAndAudio().builtHwDecoding} want=${settingsAndAudio().hwDecodingEnabled}) — rebuilding player")
                lifecycle().letPlayerGo()
            }
            if (lifecycle().player == null && lifecycle().retired.size >= MAX_RETIRED) {
                recoveryLadder().failTerminally("$MAX_RETIRED players still hang", PlaybackFailure.DecoderBusy)
                return
            }
            val p = lifecycle().player ?: lifecycle().build().also { lifecycle().player = it }
            lifecycle().startBuffer.begin(meta.contentKey ?: url, preBuffer = (settingsAndAudio().prerollOverrideSecs ?: settingsAndAudio().livePrerollSecs) > 0)
            LiveDiagnosticsLog.event("start buffer ${lifecycle().startBuffer.thresholdMs(wanted.bufferForPlaybackMs)}ms")
            // May be null right after a surface-generation bump — setSurface attaches it a frame later.
            lifecycle().surface?.let { p.setVideoSurface(it) }
            // Assume video until the tracks arrive, so a muted preview never leaks a frame of audio while
            // the stream is still being sniffed; rebuildTracks() relaxes this for audio-only streams.
            tune.hasVideoTrack = true
            settingsAndAudio().applyMute(force = true)
            settingsAndAudio().applyMaxVideoHeight() // survives a player rebuild, exactly as the mute and language prefs do
            settingsAndAudio().applyLanguagePrefs() // survives a player rebuild, and seeds a player built before the setting arrived
            trackControls().setVideoTrackDisabled(flows.audioOnly.value) // survives a player rebuild while Audio Mode is on
            // An open that buffers but never starts would otherwise hold the spinner forever — see
            // [openWatchdog]. Armed for every tune, pre-roll or not: branch (1) doesn't need one.
            lifecycle().prepareOnFreshSurface(p, url)
        }.onFailure {
            android.util.Log.w(LiveDiagnosticsLog.TAG, "preview play() failed for ${HttpClient.redactUrl(url)}", it)
            LiveDiagnosticsLog.event("play() failed: ${it.message}")
            flows.state.value = State.ERROR
            val raw = tune.lastCodecError ?: diagnostics.recentError() ?: it.message
            flows.error.value = PlayerErrors.visibleFailure(raw, url, PlaybackFailure.Channel)
            flows.errorInfo.value = raw?.let { r -> ErrorInfo(PlayerErrors.reasonFor(r), liveStreamInfo().exoSpec(), r) }
        }
    }

    /** The current channel as it was tuned, at [url] (a Stalker retry swaps in a freshly minted one). */
    private fun tunedRequest(url: String) = TunedRequest(
        url, settingsAndAudio().muted, flows.currentMeta.value, session.tunedUserAgent, session.tunedPrerollSecs, session.tunedLiveBufferOverride,
        session.tunedHttpHeaders, session.tunedDrmConfig, session.tunedManifestType, session.tunedDirectSource,
    )

    private fun play(r: TunedRequest) = play(
        r.url, muted = r.muted, meta = r.meta, userAgent = r.userAgent, prerollSecsOverride = r.prerollSecs,
        liveBufferOverride = r.liveBufferOverride, httpHeaders = r.httpHeaders, drmConfig = r.drmConfig,
        manifestType = r.manifestType, directSource = r.directSource,
    )

    /** Backgrounded (screensaver / Home): remember what's playing, then free the stream. Paired with
     *  [onAppForegrounded]. */
    fun onAppBackgrounded() {
        currentUrl?.let { session.backgroundRestore = tunedRequest(it) }
        stop()
    }

    /** Foregrounded: re-tune the live channel that was freed while backgrounded (at the live edge), so it
     *  resumes instead of sitting on a dead/empty stream. No-op if something is already playing. */
    fun onAppForegrounded() {
        val r = session.backgroundRestore ?: return
        session.backgroundRestore = null
        if (currentUrl != null) return
        play(r)
    }

    /** Drop any pending restore (e.g. on profile switch — don't bring back the previous user's channel). */
    fun discardBackgroundRestore() { session.backgroundRestore = null }

    /** Stop playback and free the decoder/connection (e.g. before mpv takes over for fullscreen). Keeps the
     *  ExoPlayer instance alive for the next preview. */
    fun stop() {
        flows.audioDelayTunneled.value = false
        LiveDiagnosticsLog.event("stop() — intentional")
        tune.stoppingIntentionally = true
        currentUrl = null
        flows.livePicture.value = null
        tune.hasPlayed = false; httpStack().deadlineArmed = false; tune.retryCount = 0; tune.reconnectPending = false; tune.gaveUp = false; tune.decoderRebuilds = 0
        tune.failingSinceMs = 0L; flows.stalledSinceMs.value = null; recoveryLadder().pendingReload = null
        liveProviderBackOff().cancelProviderBackOff(); tune.providerBackOffs = 0
        healthWatchdogs().cancelAll(); liveStreamInfo().cancelFpsRefresh()
        lifecycle().cancelPrepareOnSurface()
        healthWatchdogs().frameCounter.set(0); tune.lastFrameCount = 0; tune.everRendered = false; tune.lastProgressPos = -1L; tune.frozenChecks = 0
        tune.audioTrackList = emptyList(); tune.audioSelections = emptyList(); flows.audioCount.value = 0
        tune.textTrackList = emptyList(); tune.textSelections = emptyList(); flows.subCount.value = 0
        flows.subtitleOn.value = false; flows.cues.value = emptyList(); flows.audioUnsupported.value = false
        flows.noVideoDetected.value = false; tune.noVideoTriggered = false; tune.readySinceMs = 0L
        flows.audioOnlyMedia.value = false // re-decided from this stream's own track list
        trackControls().cancelAudioOnlyConfirmation()
        tune.hasAudioTrack = false
        tune.hasVideoTrack = true
        flows.videoAspect.value = null; flows.videoSize.value = null; flows.streamChips.value = emptyList(); flows.videoFps.value = null
        flows.videoRes.value = null // else the next channel's HUD opens showing the previous one's resolution badge
        flows.state.value = State.IDLE
        // Said here, not left to STATE_IDLE: a player already idle mid-reconnect raises no new state, and
        // a phone keeps its screen on while an engine reports buffering.
        flows.buffering.value = false
        if (lifecycle().pulse.silentMs(lifecycle().player) >= HANGING_ON_SURFACE_MS) lifecycle().retirePlayer("stopped while it hangs")
        lifecycle().player?.run { stop(); clearMediaItems() }
        releaseHttpConnections()
        // Leaving a UHD channel (back / exit fullscreen / background): fully release the 4K decoder.
        lifecycle().releaseDecoderForUhd()
    }

    /**
     * Drop the playback pool's now-idle sockets instead of letting OkHttp hold them for its default
     * 5 idle minutes.
     *
     * A panel that allows one session per account (see [LiveStreamQuirks.isSessionLimit]) refuses the
     * *second* client, so after a handoff a pooled ExoPlayer connection locks mpv out of the channel the
     * user just asked for — mpv/FFmpeg has its own HTTP stack and cannot reuse it. Eviction only closes
     * connections no call is using; anything in flight is untouched.
     *
     * This clears [StreamingHttpClient]'s own pool, not the app-wide one, so EPG/metadata/image
     * connections keep their keep-alive across a zap.
     */
    private fun releaseHttpConnections() = HttpEvictor.evict(streamingHttp)

    fun release() {
        flows.audioDelayTunneled.value = false
        LiveDiagnosticsLog.event("release() — intentional")
        settingsAndAudio().releaseLoudness()
        tune.stoppingIntentionally = true
        liveProviderBackOff().cancelProviderBackOff(); tune.providerBackOffs = 0
        healthWatchdogs().cancelAll()
        trackControls().cancelAudioOnlyConfirmation()
        lifecycle().cancelPrepareOnSurface()
        lifecycle().awaitingFreshSurface = false
        lifecycle().letPlayerGo()
        lifecycle().surface = null
        currentUrl = null
        httpStack().deadlineArmed = false
        lifecycle().sawUhd = false
        flows.state.value = State.IDLE
        settingsAndAudio().cancelSettings()
        scope().cancel()
    }

    fun togglePlayPause() {
        val p = lifecycle().player ?: return
        if (p.isPlaying) {
            p.pause()
            tune.pausedAtMs = android.os.SystemClock.elapsedRealtime()
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (LiveResume.backToLiveEdge(
                live = true, fromSavedCopy = TimeshiftServer.isLocal(currentUrl), pausedAtMs = tune.pausedAtMs, nowMs = now,
            )
        ) {
            LiveDiagnosticsLog.event("play after ${(now - tune.pausedAtMs) / 1000}s paused — back to the live edge")
            retry()
            return
        }
        tune.pausedAtMs = 0L
        p.play()
    }

    fun retry() {
        val url = currentUrl ?: return
        // Replay the identity this channel was tuned with — HUD Retry used to re-open with the URL only,
        // so a channel needing a Referer/UA played on first open and 403'd the moment you pressed Retry.
        // Captured now: play() below resets the tuned fields, and the Stalker path resolves first.
        val request = tunedRequest(url)
        val provider = reconnectUrlProvider()
        if (provider == null) { play(request); return }
        // Expiring-URL source (Stalker): re-resolve before retrying, then reload on the main thread.
        scope().launch {
            val fresh = withContext(Dispatchers.IO) {
                runCatching { provider.freshUrl() }
                    .onFailure { LiveDiagnosticsLog.event("retry fresh-url failed: ${it.message}") }
                    .getOrNull()
            }
            play(request.copy(url = fresh ?: url))
        }
    }
}
