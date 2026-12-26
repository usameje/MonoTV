package tv.own.owntv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Main-thread router for mpv property updates and `FILE_LOADED` events delivered by
 * [MpvCoreObservers].
 */
internal class MpvEventRouter(
    private val scope: CoroutineScope,
    private val state: PlayerSessionState,
    private val coreSession: MpvCoreSession,
    private val settingsBinder: MpvSettingsBinder,
    private val trackManager: MpvTrackManager,
    private val watchdogs: MpvWatchdogs,
    private val postOpenChecks: MpvPostOpenChecks,
    private val mpvLiveProbes: MpvLiveProbes,
    private val mpvStreamInfo: MpvStreamInfo,
    private val exoActive: () -> Boolean,
    private val reloadCurrentInPlace: () -> Unit,
    private val setZoomMode: (ZoomMode) -> Unit,
    private val onPreviewSeekRendered: () -> Unit = {},
) {
    // --- mpv property callbacks (delivered on main thread via MpvCoreObservers) ---
    fun onProperty(property: String, value: Long) {
        // mpv's stop() during a handoff to Exo fires stale events afterward that would overwrite state Exo already set.
        if (exoActive()) return
        when (property) {
            "time-pos" -> {
                state.position.value = value * 1000
                onPreviewSeekRendered()
                if (value > 0) state.load.expectingPlayback = false // playback actually started
                // Not before this load's FILE_LOADED: a time-pos still in flight is the previous file's.
                if (value > 0 && state.load.fileLoaded) state.playbackStarted.value = true
                logLiveFirstPosition()
                coreSession.maybeRefineFilmCache()
            }
            "duration" -> if (state.currentMeta.value.programmeLengthMs == null) state.duration.value = value * 1000
            // Seconds of demuxed data ahead of the playhead → an absolute media time, so the HUD's ghost
            // means the same thing on both engines.
            "demuxer-cache-duration" -> state.bufferedMs.value = state.position.value + value * 1000
            "width" -> {
                state.load.currentWidthPx = value.toInt()
                updateAspect()
            }
            "dwidth" -> {
                state.load.displayWidthPx = value.toInt()
                updateAspect()
            }
            "dheight" -> {
                state.load.displayHeightPx = value.toInt()
                updateAspect()
            }
            "height" -> {
                state.videoRes.value = state.resolutionLabel(value.toInt())
                state.load.currentHeightPx = value.toInt()
                if (value > 0) {
                    // After this load's FILE_LOADED only, like the first position: an earlier size is the old file's.
                    if (state.load.firstVideoAt == 0L && state.load.fileLoaded) state.load.firstVideoAt = android.os.SystemClock.elapsedRealtime()
                    state.lastVideoHeightPx = value.toInt() // remember for recovery decisions on a later failed load
                    // Video is decoding. The watchdog stays on until playback has really moved: a load can
                    // decode its first frame and then freeze there, and it stands down by itself otherwise.
                    // A real frame decoded → playback genuinely works. Dismiss any error the watchdog raised
                    // prematurely while a slow hardware decoder (e.g. Realtek setPortMode negotiation) was
                    // still producing its first frame — otherwise the popup stays stuck over playing video.
                    // Only for the load still current: a size still in flight from a stream that was
                    // stopped since must not erase the failure that stop put on screen.
                    if (state.error.value != null && state.load.fileLoadedGeneration == state.loadGeneration) state.error.value = null
                }
                updateAspect()
                postOpenChecks.enforceDecodeGuard()
            }
        }
    }

    /**
     * mpv's counterpart of ExoPlayer's "first frame after" line, for live loads: the first playback
     * position since [MpvLoadPipeline.loadUrl], with the file-open and video-size milestones on the same line so a slow
     * start shows where the time went. mpv has no rendered-frame callback on the direct surface, so the
     * first `time-pos` is the closest honest marker. Once per load; measurement only.
     */
    private fun logLiveFirstPosition() {
        val l = state.load
        if (l.firstPositionLogged || !state.isLiveContent || l.loadStartTime <= 0L) return
        // Not before this load's FILE_LOADED: a time-pos still in flight from the previous file would
        // otherwise be timed as the new channel's first position.
        if (!l.fileLoaded) return
        l.firstPositionLogged = true
        val now = android.os.SystemClock.elapsedRealtime()
        fun since(at: Long) = if (at > 0L) "${at - l.loadStartTime}ms" else "-"
        val sincePress = ZapTiming.sincePress(l.zapPressAt, android.os.SystemClock.elapsedRealtime())
        LiveDiagnosticsLog.event(
            "mpv live first position after ${now - l.loadStartTime}ms " +
                "(file loaded ${since(l.fileLoadedAt)}, video ${since(l.firstVideoAt)})${ZapTiming.pressSuffix(sincePress)}",
        )
    }

    fun updateAspect() {
        val w = state.load.currentWidthPx
        val h = state.load.currentHeightPx
        // Fit's shape is the display size's; Original (1:1) and frame-rate matching keep the stored size.
        state.videoAspect.value = displayAspect(w, h, state.load.displayWidthPx, state.load.displayHeightPx)
        state.videoSize.value = if (w > 0 && h > 0) w to h else null
        state.updateLivePicture()
        mpvStreamInfo.updateStreamChips()
    }

    fun onProperty(property: String, value: Boolean) {
        if (exoActive()) return
        when (property) {
            "pause" -> {
                state.isPlaying.value = !value
                state.load.pausedAtMs = if (value) android.os.SystemClock.elapsedRealtime() else 0L
            }
            "paused-for-cache" -> { watchdogs.mpvPausedForCache = value; state.buffering.value = value }
        }
    }

    fun onProperty(property: String, value: String) {
        when (property) {
            "hwdec-current" -> {
                android.util.Log.i(OwnTVPlayer.TAG, "hwdec-current='$value' (height=${state.load.currentHeightPx}px, setting=${if (settingsBinder.hwDecoding) "on" else "off"})")
                // Into the exported report too: a frame-drop report said how many frames went, never whether
                // the picture was decoded in hardware, copied through the GPU, or in software.
                LiveDiagnosticsLog.event("mpv decoder: hwdec-current='$value'")
                state.load.currentHwdec = value
                postOpenChecks.enforceDecodeGuard()
            }
            "video-codec" -> state.load.currentVideoCodec = value.takeIf { it.isNotBlank() }
            // Active subtitle line for the app-drawn overlay (direct mode only; GL mode draws its own).
            "sub-text" -> {
                val line = value.trim().takeIf { it.isNotEmpty() }
                state.subText.value = if (state.directRender.value) line else null
                // Diagnostic: confirms caption/subtitle text is actually flowing (e.g. CEA-608 CC). DEBUG only.
                if (tv.own.owntv.core.CoreBuildInfo.debug && line != null) {
                    android.util.Log.i(OwnTVPlayer.TAG, "sub-text (direct=${state.directRender.value}): $line")
                }
            }
        }
    }

    fun onProperty(property: String, value: Double) {
        if (exoActive()) return
        if (property == "speed") state.speed.value = value
        if (property == "container-fps" && value > 0) state.videoFps.value = value.toFloat()
    }

    fun onFileLoaded(gen: Int, opened: OpenedFile) {
        if (exoActive()) return
        // Opened for a load that has since been replaced or stopped: the newer load's state is not this file's.
        if (gen != state.loadGeneration) {
            android.util.Log.i(OwnTVPlayer.TAG, "FILE_LOADED for generation $gen, now ${state.loadGeneration} — ignored")
            return
        }
        state.load.fileLoaded = true
        state.load.fileLoadedAt = android.os.SystemClock.elapsedRealtime()
        state.load.fileLoadedGeneration = state.loadGeneration
        // The new file opened successfully — cancel any pending error and clear a stale one.
        state.load.expectingPlayback = false
        watchdogs.cancelErrorCheck()
        state.error.value = null
        state.buffering.value = false // a reconnect's spinner ends when the new file loads
        // A load that only succeeded once the fallback identity was tried is the proof that this
        // panel blocklists the default User-Agent. Record it panel-wide (session-only) so every
        // other channel here — either engine — opens first time instead of repeating the failure.
        if (state.item.uaFallbackPending) {
            state.item.uaFallbackPending = false
            state.currentUrl?.let { LiveStreamQuirks.rememberBlocksDefaultUserAgent(it) }
        }
        trackManager.audioTrackList.value = opened.audio
        trackManager.subTrackList.value = opened.subs
        opened.video?.let { tracks -> trackManager.onMpvVideoTracksLoaded(tracks) }
        state.load.liveSizes = opened.liveSizes
        state.updateLivePicture()
        val url = state.currentUrl
        // Not on a one-use link (a Stalker portal's): reading the master again would spend it.
        if (settingsBinder.preferSdr && url != null && state.reconnectUrlProvider == null && opened.videoBitrates.values.distinct().size > 1) {
            mpvLiveProbes.preferSdrVariants(url, gen, opened.videoBitrates)
        }
        state.audioCount.value = trackManager.audioTrackList.value.size
        state.subCount.value = trackManager.subTrackList.value.size
        // Re-list previously downloaded subtitles for a VOD item. Fires after
        // the fresh track list is built so restoreExternalSubtitles appends onto it.
        if (!state.isLiveContent) {
            trackManager.restoreExternalSubtitles(state.currentMetaSnapshot().localSubtitles)
            trackManager.onVodFileLoaded?.invoke()
        }
        // Fast-zap safety net: a trimmed probe can miss the audio PMT on a sparse stream, leaving
        // a video-only load. If that happens, re-probe fully (once) so the channel plays with sound.
        if (state.usedTrimmedProbe && !state.item.forceFullProbe && trackManager.audioTrackList.value.isEmpty()) {
            android.util.Log.w(OwnTVPlayer.TAG, "trimmed probe found no audio — re-probing fully")
            state.item.forceFullProbe = true
            reloadCurrentInPlace()
            return
        }
        // A text subtitle the user picked while ExoPlayer was handling an image sub: apply it now
        // that mpv has reloaded and re-enumerated its tracks.
        state.item.pendingSelectSid?.let { sid ->
            state.item.pendingSelectSid = null
            coreSession.mpvAsync {
                setPropertyInt("sid", sid)
                setPropertyString("sub-visibility", "yes")
            }
            trackManager.subTrackList.value = trackManager.subTrackList.value.map { it.copy(selected = it.id == sid) }
            trackManager.notifyActiveSubtitle(trackManager.subTrackList.value.firstOrNull { it.id == sid })
        }
        // An external subtitle added during an Exo handoff (or active across an Exo→mpv engine
        // toggle): attach + select it now that mpv is back.
        state.item.pendingExternalAdd?.let { s ->
            state.item.pendingExternalAdd = null
            trackManager.addExternalSubtitle(s.path, s.title, s.lang, s.source)
        }
        // Embedded sub carried across an Exo→mpv engine toggle: re-select it by ordinal.
        state.item.pendingSelectSubOrdinal?.let { ord ->
            state.item.pendingSelectSubOrdinal = null
            trackManager.subTrackList.value.getOrNull(ord)?.let { t ->
                coreSession.mpvAsync {
                    setPropertyInt("sid", t.id)
                    setPropertyString("sub-visibility", "yes")
                }
                trackManager.subTrackList.value = trackManager.subTrackList.value.map { it.copy(selected = it.id == t.id) }
                trackManager.notifyActiveSubtitle(t)
            }
        }
        // v44 — the item's remembered audio/subtitle language, after every pending pick above
        // (those are the user's choice during this very load, and must win).
        scope.launch { trackManager.applyRememberedTracks() }
        opened.paused?.let { state.isPlaying.value = !it }
        opened.height?.let {
            state.videoRes.value = state.resolutionLabel(it, opened.width ?: state.load.currentWidthPx)
        }
        setZoomMode(state.zoomMode.value) // re-apply zoom on the new track
        if (state.load.pendingSeekMs > 0) {
            val seekMs = state.load.pendingSeekMs
            state.load.pendingSeekMs = 0
            if (!state.load.openedAtStart) coreSession.mpvAsync { command(MpvLoadCommand.seekTo(seekMs)) }
        }
        if (state.load.pendingStartPaused) { // restored a backgrounded VOD — hold it paused at the resume point
            state.load.pendingStartPaused = false
            coreSession.mpvAsync { setPropertyBoolean("pause", true) }
            state.isPlaying.value = false
        }
        postOpenChecks.startAll()
    }
}
