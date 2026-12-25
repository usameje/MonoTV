package tv.own.owntv.player

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.player.LivePreviewEngine.State
import tv.own.owntv.player.LivePreviewPolicies.CONTENT_FAILURE_LIMIT
import tv.own.owntv.player.LivePreviewPolicies.DECODER_EXHAUSTED_REASON
import tv.own.owntv.player.LivePreviewPolicies.MAX_RECONNECTS
import tv.own.owntv.player.LivePreviewPolicies.STALL_MS
import tv.own.owntv.player.LivePreviewPolicies.TUNNEL_FAILURE_CODES
import tv.own.owntv.player.LivePreviewPolicies.httpStatusOf
import tv.own.owntv.player.LivePreviewPolicies.isAnswerAfterOutage
import tv.own.owntv.player.LivePreviewPolicies.isContentFailure
import tv.own.owntv.player.LivePreviewPolicies.isDecoderExhausted
import tv.own.owntv.player.LivePreviewPolicies.isDecoderFailure
import tv.own.owntv.player.LivePreviewPolicies.isFormatFailure
import tv.own.owntv.player.LivePreviewPolicies.shouldTryDirectSource

@UnstableApi
internal class LiveExoObservers(
    private val mainHandler: Handler,
    private val diagnostics: PlayerDiagnostics,
    private val flows: LiveEngineFlows,
    private val session: LiveSessionState,
    private val isLiveContent: Boolean,
    private val lifecycle: () -> LiveExoLifecycle,
    private val liveStreamInfo: () -> LiveStreamInfo,
    private val httpStack: () -> LiveHttpStack,
    private val settingsAndAudio: () -> LiveSettingsAndAudio,
    private val trackControls: () -> LiveTrackControls,
    private val liveProviderBackOff: () -> LiveProviderBackOff,
    private val healthWatchdogs: () -> LiveHealthWatchdogs,
    private val recoveryLadder: () -> LiveRecoveryLadder,
    private val onUpdateLivePicture: () -> Unit,
) {
    private val tune: TuneState get() = session.tune
    private val currentUrl: String? get() = session.currentUrl
    private val activeRoute: StreamRoute get() = session.activeRoute
    private val activeIsHls: Boolean get() = session.activeIsHls
    private val uaIsCustom: Boolean get() = session.uaIsCustom
    private val tunedDirectSource: String? get() = session.tunedDirectSource

    val analytics = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
        override fun onVideoCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, videoCodecError: Exception) {
            tune.lastCodecError = LiveStreamInfo.codecDetail("video", videoCodecError)
        }
        override fun onAudioCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioCodecError: Exception) {
            tune.lastCodecError = LiveStreamInfo.codecDetail("audio", audioCodecError)
        }
        override fun onAudioSinkError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioSinkError: Exception) {
            tune.lastCodecError = "audio: ${audioSinkError.message ?: audioSinkError.javaClass.simpleName}"
        }
        // "Software decoding above 1080p" is off: a 4K channel on a software decoder stutters on TV silicon, so
        // the load fails and the ladder tries mpv (which obeys the same setting) or says so honestly, instead of
        // a slideshow nobody asked for. Checked here, not at decoder init: Media3 reports the decoder before the
        // format it was opened for, so the height is not known yet there.
        override fun onVideoInputFormatChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            if (tune.lastVideoDecoderHardware == false && format.height > 1080 && !settingsAndAudio().softwareAbove1080p && !tune.gaveUp) {
                LiveDiagnosticsLog.event("software decoder for ${format.height}p while software decoding above 1080p is off — failing the load")
                val forTune = tune
                mainHandler.post { if (tune === forTune) recoveryLadder().failLoad("software decoding above 1080p is off") }
            }
        }

        override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            tune.lastVideoDecoder = decoderName
            val hardware = DecoderNames.isHardware(decoderName)
            tune.lastVideoDecoderHardware = hardware
            LiveDiagnosticsLog.event(
                "video decoder: $decoderName (" +
                    (when (hardware) { true -> "hardware"; false -> "software"; null -> "kind unknown" }) +
                    ", init ${initializationDurationMs}ms)",
            )
            // The silent-fallback signature. `setEnableDecoderFallback` keeps a channel playing when the
            // vendor decoder fails, so this is a rescue working as intended — but on TV silicon software
            // decode is what a viewer reports as a blocky or stuttering picture, with no error anywhere to
            // tie it to. Recorded unconditionally (the ring buffer is exported even with detailed logging
            // off), because a support report that already names it saves a whole round of guessing.
            if (hardware == false && settingsAndAudio().hwDecodingEnabled) {
                val message = "hardware decoding is ON but '$decoderName' is a software decoder — " +
                    "the renderer fell back after the hardware one failed"
                android.util.Log.w(LiveDiagnosticsLog.TAG, message)
                LiveDiagnosticsLog.event(message)
            }
            liveStreamInfo().dropsBaseline = currentDroppedFrames(lifecycle().player) // a new decoder session may start its own counters
        }

        /** Which audio decoder a channel landed on — the device's or the FFmpeg one — goes into the export,
         *  not only Logcat. A decoder that starts while the channel is already playing was not part of a
         *  prepare: Media3 re-selected the tracks, typically because the audio output's abilities changed. */
        override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            val p = lifecycle().player
            val midPlayback = p != null && p.playbackState == Player.STATE_READY && p.playWhenReady
            val kind = if (decoderName.startsWith("ffmpeg", ignoreCase = true)) "FFmpeg" else "device"
            LiveDiagnosticsLog.event(
                "audio decoder: $decoderName ($kind, init ${initializationDurationMs}ms)" +
                    (" — tracks re-selected during playback".takeIf { midPlayback }.orEmpty()),
            )
        }

        override fun onAudioPositionAdvancing(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
            if (tune.hasAudioTrack) flows.audioRuns.value = true // without a track of this tune, the last one's
        }

        override fun onAudioInputFormatChanged(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, format: androidx.media3.common.Format, decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
            LiveDiagnosticsLog.event(
                "audio format: ${format.sampleMimeType} ${format.sampleRate}Hz ${format.channelCount}ch" +
                    format.language?.let { " lang=$it" }.orEmpty(),
            )
        }

        override fun onVideoDecoderReleased(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String) {
            val asked = lifecycle().decoderReleaseAskedMs
            lifecycle().decoderReleaseAskedMs = 0L
            LiveDiagnosticsLog.event(
                "video decoder released: $decoderName" + if (asked > 0L) " ms=${android.os.SystemClock.elapsedRealtime() - asked}" else "",
            )
        }

        override fun onAudioDecoderReleased(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String) {
            LiveDiagnosticsLog.event("audio decoder released: $decoderName")
        }

        /** The one signal that says *which* renderer is holding a channel in BUFFERING. ExoPlayer only
         *  reaches READY once the load control is satisfied AND every enabled renderer reports ready, so
         *  when [LiveHealthWatchdogs.openWatchdog] finds a full buffer and no picture, this map names the culprit — video
         *  (no usable keyframe / decoder producing nothing) versus audio (no samples at all, which is what
         *  a loader parked on a shared HLS timestamp adjuster looks like from here). */
        override fun onRendererReadyChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            rendererIndex: Int,
            rendererTrackType: Int,
            isRendererReady: Boolean,
        ) {
            healthWatchdogs().onRendererReadyChanged(rendererIndex, rendererTrackType, isRendererReady)
        }

        override fun onLoadCompleted(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
        ) {
            if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) tune.segments.onDelivered()
        }

        /** Per-chunk failures, which is where a provider that won't serve its own live edge shows up —
         *  [Player.Listener.onPlayerError] only sees the aggregate once Media3 has given up on the chunk. */
        override fun onLoadError(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
            error: java.io.IOException,
            wasCanceled: Boolean,
        ) {
            val code = httpStatusOf(error)
            LiveDiagnosticsLog.event(
                "load_error status=${code ?: -1} type=${error.javaClass.simpleName} " +
                    "dataType=${mediaLoadData.dataType} canceled=$wasCanceled " +
                    "uri=${HttpClient.redactUrl(loadEventInfo.uri.toString())}",
            )
            if (code == null || wasCanceled) return
            // Checked before the segment filter: the session limit is refused at the *manifest*, because
            // the panel never lets the request through to a stream at all.
            if (LiveStreamQuirks.isSessionLimit(code)) { liveProviderBackOff().noteSessionLimit(loadEventInfo.uri.toString()); return }
            if (mediaLoadData.dataType != C.DATA_TYPE_MEDIA) return // a bad manifest is a different failure
            if (!activeIsHls || !LiveStreamQuirks.isEdgeRefusal(code)) return
            recoveryLadder().noteSegmentRefusal(loadEventInfo.uri.toString(), code)
        }
    }

    /** One diagnostic line per ExoPlayer state transition — never includes the stream URL. */
    private fun logStateChange(playbackState: Int) {
        val name = when (playbackState) {
            Player.STATE_IDLE -> "IDLE"; Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"; Player.STATE_ENDED -> "ENDED"; else -> "UNKNOWN($playbackState)"
        }
        val p = lifecycle().player
        LiveDiagnosticsLog.event(
            "state_changed state=$name playWhenReady=${p?.playWhenReady} isPlaying=${p?.isPlaying} " +
                "pos=${p?.currentPosition} buffered=${p?.bufferedPosition} hasPlayed=${tune.hasPlayed} " +
                "isLiveContent=$isLiveContent buffering=${flows.buffering.value} reconnect=${tune.retryCount}/$MAX_RECONNECTS"
        )
    }

    val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            flows.audioDelayTunneled.value = settingsAndAudio().tunneledNow
        }

        override fun onTrackSelectionParametersChanged(parameters: androidx.media3.common.TrackSelectionParameters) {
            lifecycle().startBuffer.onOwnChange(android.os.SystemClock.elapsedRealtime())
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            logStateChange(playbackState)
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    flows.state.value = State.LOADING; flows.buffering.value = true
                    // After it has played, a long buffer == a dropped feed → reconnect (live streams don't
                    // resume on their own here). Before first play, leave initial load alone.
                    if (tune.hasPlayed && !tune.gaveUp) {
                        if (flows.stalledSinceMs.value == null) flows.stalledSinceMs.value = android.os.SystemClock.elapsedRealtime()
                        LiveDiagnosticsLog.event("stallWatchdog armed (${STALL_MS}ms)")
                        healthWatchdogs().armStallWatchdog()
                        // …and the watchdog above can only fire if this state LASTS. A stream that bounces
                        // straight back to READY re-arms it forever instead — see [LiveHealthWatchdogs.noteRebufferFlap].
                        if (!tune.reconnectPending) {
                            if (lifecycle().startBuffer.onStall(android.os.SystemClock.elapsedRealtime())) {
                                LiveDiagnosticsLog.event("stalled early — this channel starts on ${LiveBuffer.DEFAULT_START_MS}ms for the rest of the session")
                            }
                            healthWatchdogs().noteRebufferFlap()
                        }
                    }
                }
                Player.STATE_READY -> {
                    val resumed = tune.hasPlayed // a READY after first play == recovered from a buffer/stall
                    // A late recovery: the ladder called this channel dead (failLoad) while the reconnect it
                    // had already started was still opening, and that reconnect has now produced a picture.
                    // Leaving gaveUp set would keep the error over a playing channel AND disarm the stall
                    // watchdog for the rest of the tune, so a later stall would never reconnect.
                    flows.stalledSinceMs.value = null
                    if (tune.gaveUp && !tune.stoppingIntentionally) {
                        LiveDiagnosticsLog.event("recovered after the ladder gave up — clearing the error")
                        tune.gaveUp = false
                        flows.error.value = null; flows.errorInfo.value = null
                    }
                flows.state.value = State.PLAYING; flows.buffering.value = false
                tune.hasPlayed = true; httpStack().deadlineArmed = true; healthWatchdogs().cancelStallWatchdog()
                trackControls().updateAudioOnlyClassification()
                if (activeIsHls && !tune.playlistLogged) { tune.playlistLogged = true; liveStreamInfo().logHlsPlaylist("ready") }
                    // Recovery is measured, not assumed: arm the ladder reset and let it fire only if this
                    // READY actually holds (see [healthyReset]).
                    healthWatchdogs().armHealthyReset()
                    // The picture is back, so the "2 minutes without recovering" clock restarts; the reconnect
                    // count still waits for [healthyReset]. Measured: after an outage a channel recovered, then
                    // re-buffered every few seconds on a busy device, never held 60s, and a routine
                    // BEHIND_LIVE_WINDOW 5 minutes later found the ladder "spent" and gave up.
                    if (resumed) tune.failingSinceMs = 0L
                    if (resumed) LiveDiagnosticsLog.event("playing — READY, spinner cleared, stallWatchdog cancelled")
                    // (re)start the silent-freeze poll now that we're actually playing. Reset the frame
                    // baseline so the freeze window is measured from this READY (a healthy stream renders its
                    // first frame well within the grace window; one that never does trips the watchdog).
                    healthWatchdogs().frameCounter.set(0); tune.lastFrameCount = 0; tune.everRendered = false; tune.lastProgressPos = -1L; tune.lastProgressWallMs = 0L; tune.frozenChecks = 0
                    tune.readySinceMs = android.os.SystemClock.elapsedRealtime(); tune.noVideoTriggered = false
                    lifecycle().startBuffer.onReady(tune.readySinceMs)
                    healthWatchdogs().armProgressWatchdog()
                    healthWatchdogs().cancelOpenWatchdog() // it opened — the pre-roll was satisfiable
                    liveStreamInfo().ensureFpsMeasurement()
                }
                Player.STATE_ENDED -> {
                    // A live HLS feed shouldn't legitimately "end" — this is a stall/hiccup (e.g. a stray
                    // EXT-X-ENDLIST from a provider glitch, or a momentarily empty playlist), not a real
                    // terminal state. Only react once we've actually been playing; before that, leave it
                    // alone (mirrors the pre-fix behavior so a channel that never opens still falls through
                    // to onPlayerError / the VM's mpv fallback instead of looping reconnects forever).
                    healthWatchdogs().cancelStallWatchdog()
                    when {
                        !tune.hasPlayed -> {
                            LiveDiagnosticsLog.event("STATE_ENDED before first play — no action")
                            flows.buffering.value = false
                        }
                        tune.reconnectPending || tune.gaveUp -> flows.buffering.value = true
                        else -> {
                            LiveDiagnosticsLog.event("STATE_ENDED mid-live — treating as stall, reconnecting")
                            flows.buffering.value = true
                            recoveryLadder().reconnect("ended mid-live")
                        }
                    }
                }
                Player.STATE_IDLE -> {
                    healthWatchdogs().cancelStallWatchdog()
                    when {
                        tune.stoppingIntentionally -> {
                            LiveDiagnosticsLog.event("STATE_IDLE — clean cancellation (stop/release/back)")
                            tune.stoppingIntentionally = false
                            flows.buffering.value = false
                        }
                        // A pending provider back-off is a wait, not a stop: ExoPlayer goes IDLE the moment
                        // the 429 becomes fatal, and clearing the spinner here would leave the countdown
                        // standing on a dead-looking screen.
                        tune.reconnectPending || tune.gaveUp || flows.providerBackOff.value != null -> flows.buffering.value = true
                        tune.hasPlayed -> {
                            // Unexpected IDLE while we still intend to be on a live channel — same
                            // dead-end this fix targets, just via STATE_IDLE instead of STATE_ENDED.
                            LiveDiagnosticsLog.event("STATE_IDLE unexpected mid-live — treating as stall, reconnecting")
                            flows.buffering.value = true
                            recoveryLadder().reconnect("idle mid-live")
                        }
                        else -> {
                            LiveDiagnosticsLog.event("STATE_IDLE before first play — no action")
                            flows.buffering.value = false
                        }
                    }
                }
                else -> { flows.buffering.value = false; healthWatchdogs().cancelStallWatchdog() }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) { flows.isPlaying.value = isPlaying }

        override fun onRenderedFirstFrame() {
            tune.firstFrameRendered = true
            tune.segments.onDelivered()
            lifecycle().fullScreenAskedMs?.let { at ->
                lifecycle().fullScreenAskedMs = null
                LiveDiagnosticsLog.event("full screen picture ${android.os.SystemClock.elapsedRealtime() - at}ms after OK")
            }
            if (flows.pictureAt.value == null) flows.pictureAt.value = android.os.SystemClock.elapsedRealtime()
            // The plain-TS retry played: this channel is TS on a panel that redirects others, so the
            // panel-wide HLS lesson is wrong there. Proved once, then never re-learned this session.
            val url = currentUrl
            if (url != null && LiveStreamQuirks.firstFrameProvesMixed(
                    lessonIgnored = tune.hlsLessonIgnored,
                    progressiveRoute = activeRoute == StreamRoute.PROGRESSIVE,
                )
            ) {
                tune.hlsLessonIgnored = false
                LiveStreamQuirks.forgetHlsRedirect(url)
                LiveDiagnosticsLog.event("panel serves both HLS and plain TS — dropped the HLS lesson")
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height > 0) {
                flows.videoRes.value = "${videoSize.height}p"
                if (videoSize.height > 1080) lifecycle().sawUhd = true // mark UHD → full decoder release on leave
            }
            if (videoSize.width > 0 && videoSize.height > 0) {
                // Aspect for zoom/letterbox sizing (PAR-corrected), + native pixel size for Original (1:1).
                flows.videoAspect.value =
                    (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                flows.videoSize.value = videoSize.width to videoSize.height
                onUpdateLivePicture()
            }
            liveStreamInfo().updateStreamChips()
            liveStreamInfo().ensureFpsMeasurement()
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            trackControls().rebuildTracks(tracks); liveStreamInfo().updateStreamChips(); liveStreamInfo().ensureFpsMeasurement()
            // Emptied by our own reload or stop: that says nothing about the channel.
            if (!tracks.isEmpty) { tune.videoTracks = tracks; onUpdateLivePicture() }
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = onUpdateLivePicture()

        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) { flows.cues.value = cueGroup.cues }

        override fun onPlayerError(error: PlaybackException) {
            android.util.Log.w(LiveDiagnosticsLog.TAG, "ExoPlayer error: ${error.errorCodeName}", error)
            LiveDiagnosticsLog.event("player_error code=${error.errorCodeName} hasPlayed=${tune.hasPlayed}")
            // The error on screen is final; what the stopped player still reports changes nothing.
            if (tune.terminal || tune.notSent) return
            // Media3 waited for its own thread in vain: that player hangs, whatever it was asked for.
            if (error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT) { lifecycle().player?.let(lifecycle()::onPlayerHangs); return }
            // A decoder or audio-output failure while tunneled is the tunnel's; a network one is not.
            if (settingsAndAudio().tunneledNow && error.errorCode in TUNNEL_FAILURE_CODES) { settingsAndAudio().tunnelingFailed(error.errorCodeName); return }
            // mid-stream drop → reconnect, unless a reconnect from the SAME failed prepare is already
            // in flight (ExoPlayer often fires this alongside a STATE_IDLE for one physical failure) or
            // we've already exhausted retries and are waiting on the user/a fresh play().
            // The stream's content, not the connection: a second one in a row means ExoPlayer cannot play
            // this channel, and reconnecting only fetches the same data again. Measured: corrupt AC-3 frames
            // crashed Media3's reader on every reconnect, one frame then a freeze, for the whole 2-minute
            // ladder. Fail the load so the tune controller can give the channel to mpv.
            if (tune.hasPlayed && !tune.gaveUp && isContentFailure(error) && ++tune.contentFailures >= CONTENT_FAILURE_LIMIT) {
                tune.contentBroken = true
                LiveDiagnosticsLog.event("${error.errorCodeName} again after playing — this stream's content is unplayable on ExoPlayer")
                recoveryLadder().failLoad("ExoPlayer can't play this stream (${error.errorCodeName})")
                return
            }
            // A reconnect is already waiting out its backoff, but this error is an answer (an HTTP status, or
            // a playlist that has moved past us): the network is back. Measured after a ~90 s HLS outage: the
            // stale segment URL answered 403 as the network returned, and the picture then waited 12 s for
            // the pending attempt's 15 s backoff. Run it now; it rejoins from the panel URL.
            if (tune.hasPlayed && tune.reconnectPending && !tune.gaveUp && isAnswerAfterOutage(error)) {
                recoveryLadder().pendingReload?.let { reload ->
                    LiveDiagnosticsLog.event("${error.errorCodeName} while a reconnect waits — running it now")
                    mainHandler.removeCallbacks(reload); mainHandler.post(reload)
                }
                return
            }
            if (tune.hasPlayed && !tune.reconnectPending && !tune.gaveUp) {
                // The panel still counts the connection the drop killed: asking again quickly only spends the
                // budget. Measured on a phone after a 30 s network cut: all eight reconnects answered `460` in
                // 30 s, while the panel let go about a minute later. Waited out, bounded by the give-up time.
                if (httpStatusOf(error)?.let { LiveStreamQuirks.isSessionLimit(it) } == true) {
                    recoveryLadder().reconnect("error ${error.errorCodeName} (session still in use)", sessionBusy = true)
                    return
                }
                val hlsHttpFailure = activeIsHls && error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                // The network is back, but the segments it was waiting for have left the playlist (a long
                // HLS outage). Nothing to wait for: rejoin the live edge now.
                val behindLiveWindow = error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                recoveryLadder().reconnect("error ${error.errorCodeName}", fastHlsHttpRecovery = hlsHttpFailure, immediate = behindLiveWindow)
                return
            }
            if (tune.hasPlayed) return
            // The platform refused this panel's certificate; mpv does not check it and plays the panel.
            // This tune still climbs its ladder; the panel's later tunes start on mpv.
            if (LiveStreamQuirks.isUntrustedCertificate(error)) currentUrl?.let { LiveStreamQuirks.rememberUntrustedCertificate(it) }
            val http = httpStatusOf(error)
            val rungInput = LiveStartRungs.Input(
                containerUnsupported = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                formatFailure = isFormatFailure(error),
                httpStatus = http,
                decoderFailure = isDecoderFailure(error),
                decoderExhausted = isDecoderExhausted(error),
                identityRefusal = http?.let { LiveStreamQuirks.isIdentityRefusal(it) } == true,
                activeIsHls = activeIsHls,
                activeIsDash = activeRoute == StreamRoute.DASH,
                responseWasHls = tune.responseWasHls,
                responseWasDash = tune.responseWasDash,
                hlsFromHostLesson = tune.hlsFromHostLesson,
                redirectedHlsRetryDone = tune.redirectedHlsRetryDone,
                redirectedDashRetryDone = tune.redirectedDashRetryDone,
                sessionLimitSeen = tune.sessionLimitSeen,
                sessionLimitRetryDone = tune.sessionLimitRetryDone,
                fallbackUserAgentAvailable = !tune.uaRetryDone && !uaIsCustom && httpStack().currentUa != HttpClient.FALLBACK_USER_AGENT,
                decoderRebuildsDone = tune.decoderRebuilds,
                altFormatRetryDone = tune.altFormatRetryDone,
                directSourceUseful = shouldTryDirectSource(
                    directSource = tunedDirectSource,
                    currentUrl = currentUrl,
                    alreadyTried = tune.directSourceRetryDone,
                    httpStatus = http,
                ),
            )
            when (LiveStartRungs.before(rungInput)) {
                // OkHttp follows the redirect again, now with the correct manifest/segment parser.
                LiveStartRungs.Rung.REDIRECT_HLS -> { recoveryLadder().retryRedirectedStreamAsHls(); return }
                // Bug 8 — the panel was learned as HLS from another channel, but the manifest parser choked
                // on THIS one, so it may be plain TS. Reopen the same URL as TS, instead of trying an `.m3u8`
                // sibling and then handing to mpv; the panel is marked mixed only if that shows a picture.
                LiveStartRungs.Rung.DROP_HOST_HLS_LESSON -> { recoveryLadder().retryWithoutHostHlsLesson(); return }
                // The ONLY route for a stream that declares nothing: a Stalker portal hands back its own `cmd`
                // and an Xtream panel's URL we build ourselves, so neither can ever carry a `manifest_type`.
                LiveStartRungs.Rung.REDIRECT_DASH -> { recoveryLadder().retryRedirectedStreamAsDash(); return }
                // Refused only because the previous engine's session hasn't been released yet — wait it out
                // once instead of failing the channel or handing it back to mpv (see [LiveProviderBackOff.noteSessionLimit]).
                LiveStartRungs.Rung.SESSION_WAIT -> { liveProviderBackOff().retryAfterSessionRelease(); return }
                else -> Unit
            }
            // Refused with a deadline rather than a verdict: the panel answered 429 and said how many
            // seconds until this channel is free again. Sit out its own countdown and ask again for the
            // identical stream (see [LiveProviderBackOff.maybeBackOffForProvider]).
            if (liveProviderBackOff().maybeBackOffForProvider(error)) return
            when (LiveStartRungs.after(rungInput)) {
                // Refused on *who is asking* rather than on what was asked for: some panels blocklist player
                // User-Agents by name. mpv sends the very same default UA and can only reproduce this.
                LiveStartRungs.Rung.FALLBACK_USER_AGENT -> { recoveryLadder().retryWithFallbackUserAgent(); return }
                // Every hardware decoder on the device is taken (Multiview's real ceiling). A rebuild cannot
                // conjure one, and mpv would fail the same way, so this one says what it is and stops.
                LiveStartRungs.Rung.DECODER_EXHAUSTED -> {
                    LiveDiagnosticsLog.event("decoder exhausted — no MediaCodec instance available")
                    // A failed load, so the state says so at once and the open watchdog stands down.
                    recoveryLadder().failLoad(DECODER_EXHAUSTED_REASON, PlaybackFailure.DecoderExhausted)
                    return
                }
                // A hardware decoder that died before the first frame is usually recoverable on a FRESH
                // MediaCodec (see [LiveRecoveryLadder.rebuildDecoderAndRetry]).
                LiveStartRungs.Rung.REBUILD_DECODER -> { recoveryLadder().rebuildDecoderAndRetry(error.errorCodeName); return }
                // The endpoint we were given is the wrong shape for this channel (see [LiveRecoveryLadder.retryAlternateFormat]).
                LiveStartRungs.Rung.ALT_FORMAT -> { recoveryLadder().retryAlternateFormat(); return }
                // THE last rung: the panel's own address for this channel (see [LiveRecoveryLadder.retryDirectSource]).
                LiveStartRungs.Rung.DIRECT_SOURCE -> { recoveryLadder().retryDirectSource(); return }
                else -> Unit
            }
            // Never opened → a stream ExoPlayer can't handle; the VM falls back to mpv on this ERROR.
            flows.state.value = State.ERROR
            flows.isPlaying.value = false
            flows.buffering.value = false
            val raw = tune.lastCodecError ?: diagnostics.recentError()
                ?: error.errorCodeName + ((error.cause?.message ?: error.message)?.let { ": $it" } ?: "")
            flows.error.value = PlayerErrors.visibleFailure(raw, currentUrl, PlaybackFailure.Channel)
            flows.errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), liveStreamInfo().exoSpec(), raw)
        }
    }
}
