package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import tv.own.owntv.core.timeshift.TimeshiftServer

/**
 * Transport, surface, audio-mode, background/foreground, toast, and release controls for
 * [OwnTVPlayer].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class PlayerTransportControls(
    private val context: Context,
    private val scope: CoroutineScope,
    private val playbackPrefs: tv.own.owntv.core.player.PlaybackPrefsStore,
    private val state: PlayerSessionState,
    private val queue: PlaybackQueue,
    private val localFiles: LocalFileSession,
    private val coreSession: MpvCoreSession,
    private val settingsBinder: MpvSettingsBinder,
    private val watchdogs: MpvWatchdogs,
    private val exoBridge: VodExoBridge,
    private val exoHandoff: VodExoHandoff,
    private val loadPipeline: () -> MpvLoadPipeline,
) {
    /** Refresh rate Android reports for the default display right now, e.g. "30.000002Hz@modeId=2". */
    fun androidDisplayHz(): String = runCatching {
        val d = defaultDisplay() ?: return "unknown"
        "${d.refreshRate}Hz@modeId=${d.mode?.modeId}"
    }.getOrElse { "unknown" }

    private fun defaultDisplay(): android.view.Display? = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
        dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
    }.getOrNull()

    // Vsync-aligned presentation was TRIED for live and does not work on this VO — do not re-attempt it
    // via mpv options. Measured 2026-07-27 on a 30.000002Hz panel, 4K live, vo=mediacodec_embed:
    //   - default at the time (video-sync=desync; the direct path now runs `audio`, see MpvLoadOptions):
    //     mpv presents with no vsync alignment. The TV's own pipeline logged
    //     ~94 mistimed frames/min (W/VideoClient "vSyncDiff"), average interval 33668µs vs the correct
    //     33333µs. That is the mild judder users see; decode is clean (frame-drops=0, decoder-drops=0).
    //   - feeding mpv the panel rate (display-fps-override, accepted: display-fps read back 30.000002)
    //     and switching to video-sync=display-resample made it slightly WORSE, not better: ~76 mistimed
    //     frames/min and a 26202µs average. The reason is in the same log line — mpv reported
    //     estimated-display-fps=23.9 and vsync-jitter=0.55 while the panel was a steady 30Hz, i.e. mpv
    //     cannot MEASURE vsync under mediacodec_embed. Every display-* sync mode is built on that
    //     measurement, so handing it a correct nominal rate doesn't help.
    //   - moving live to the GL path made it clearly WORSE, twice. First with vo=gpu + display-resample
    //     (unmeasurable: the decoder leaves the TV's video port — vdoPort=RHAL_CRM_VIDEO_PORT_NONE,
    //     tunnel=0 — so the vSyncDiff counter goes silent; zero events meant "no instrument", not "no
    //     judder"). Then properly, with vo=gpu-next + opengl-swapinterval=1 + display-resample, which
    //     DID give mpv a real display clock ("Estimated source FPS: 30.000, display FPS: 30.000" from
    //     libplacebo) — but gpu-next routes mediacodec frames through the aimagereader interop, and this
    //     GPU (GL_RENDERER='PowerVR B-Series BXE-4-32') can't feed it 4K: the log fills with
    //     "aimagereader: Waiting for frame timed out! / acquireLatestImage failed: -30001" and a
    //     "Forcing queue refill, PTS(0.6) < VPTS(8.37)". Clearly worse on screen: visible stutter.
    //     The GL path is a dead end on TV-class GPUs; both attempts removed.
    // Also note the judder is random per load, not per channel: across 10 measured loads the rate ranged
    // 0.39–6.93 mistimed frames/s with no predictor (channel, engine toggle vs direct start, and fresh vs
    // reused Surface all failed). That is the signature of two free-running clocks, i.e. no phase lock.
    // H.264 above 30 fps presenting at only 30 on mpv (each frame held two refreshes) was not frame timing:
    // opened without max-width/max-height, the Realtek AVC decoder fell back to a GPU-composited output.
    // OwnTV's libmpv build passes them (as ExoPlayer does) and mpv presents 50/59.94 fps. A timed
    // releaseOutputBuffer in the android VO was measured too and gave no gain, so the VO stays upstream's.

    /** Flip the CC software-decode override and reinit the decoder/output if it changed. */
    fun setCcSoftwareOverride(on: Boolean) {
        if (state.item.ccSoftwareOverride == on) return
        state.item.ccSoftwareOverride = on
        android.util.Log.i(OwnTVPlayer.TAG, "CC software-decode override ${if (on) "ON" else "OFF"} (height=${state.load.currentHeightPx}px)")
        if (coreSession.initialized) coreSession.mpvAsync { with(settingsBinder) { applyRenderConfig() } }
    }

    /**
     * Rule 2 of the class threading contract: the surface entry points must run on the main thread.
     * Debug builds fail loudly; release builds log and carry on rather than killing playback over it.
     */
    private fun assertMainThread(what: String) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
        val message = "$what must be called on the main thread, was ${Thread.currentThread().name}"
        if (tv.own.owntv.core.CoreBuildInfo.debug) error(message) else android.util.Log.e(OwnTVPlayer.TAG, message)
    }

    fun toast(message: String) {
        val epoch = state.toastEpoch.get()
        scope.launch {
            // A previous item's worker callback may arrive after the user has already opened something
            // else. Never let that stale notice appear over the new video, and replace rather than queue
            // repeated notices from the current item.
            if (epoch != state.toastEpoch.get()) return@launch
            state.cancelToast?.invoke()
            state.cancelToast = tv.own.owntv.core.ui.UserNotice.show(context, message)
        }
    }

    fun clearToast() {
        state.toastEpoch.incrementAndGet()
        scope.launch {
            state.cancelToast?.invoke()
            state.cancelToast = null
        }
    }

    private var mpvMuted = false

    private val seekPreview = SeekPreviewController(
        scope = scope,
        backend = object : SeekPreviewBackend {
            override fun engineName(): String = if (exoHandoff.exoActive) "exo" else "mpv"
            override fun isSeekable(): Boolean =
                !state.isLiveContent && state.hasActiveStream && state.duration.value > 0L

            override fun durationMs(): Long = state.duration.value
            override fun currentPositionMs(): Long = state.position.value
            override fun isPlaying(): Boolean =
                if (exoHandoff.exoActive) exoHandoff.exoEngine?.isPlayingOrWantPlaying() == true
                else state.isPlaying.value

            override fun isMuted(): Boolean =
                if (exoHandoff.exoActive) exoHandoff.exoEngine?.isPreviewMuted() == true
                else mpvMuted

            override fun setPaused(paused: Boolean) {
                if (exoHandoff.exoActive) {
                    if (paused) exoHandoff.exoEngine?.pause() else exoHandoff.exoEngine?.play()
                } else if (coreSession.initialized) {
                    coreSession.mpvAsync { setPropertyBoolean("pause", paused) }
                }
            }

            override fun setPreviewMuted(muted: Boolean) {
                if (exoHandoff.exoActive) {
                    exoHandoff.exoEngine?.setPreviewMuted(muted)
                } else {
                    setMuted(muted)
                }
            }

            override fun setFastSeekMode(enabled: Boolean) {
                if (enabled) exoHandoff.setFreezeFrame(null)
                if (exoHandoff.exoActive) {
                    exoHandoff.exoEngine?.setFastSeekMode(enabled)
                } else if (coreSession.initialized) {
                    coreSession.mpvAsync { setPropertyString("hr-seek", if (enabled) "no" else "default") }
                }
            }

            override fun seekKeyframePreview(positionMs: Long) {
                if (exoHandoff.exoActive) {
                    exoHandoff.exoEngine?.previewSeekTo(positionMs)
                } else if (coreSession.initialized) {
                    coreSession.mpvAsync { command(MpvLoadCommand.seekKeyframePreview(positionMs)) }
                }
            }

            override fun seekExact(positionMs: Long) = seekTo(positionMs)
        },
    )

    /** Mute/unmute without reloading — lets preview → fullscreen reuse the same stream connection. */
    fun setMuted(muted: Boolean) {
        mpvMuted = muted
        if (coreSession.initialized) coreSession.mpvAsync { setPropertyBoolean("mute", muted) }
    }

    fun togglePlayPause() {
        val queued = queue.currentItem
        if (queued?.meta?.localFile != null && !state.isPlaying.value && state.duration.value > 0 &&
            state.position.value >= state.duration.value
        ) {
            loadPipeline().loadItem(queued, startPositionMs = 0)
            return
        }
        if (exoHandoff.exoActive) { exoHandoff.exoEngine?.togglePlayPause(); return }
        val url = state.currentUrl
        val now = android.os.SystemClock.elapsedRealtime()
        val pausedAt = state.load.pausedAtMs
        if (url != null && !state.isPlaying.value && LiveResume.backToLiveEdge(
                live = state.isLiveContent, fromSavedCopy = TimeshiftServer.isLocal(url), pausedAtMs = pausedAt, nowMs = now,
            )
        ) {
            LiveDiagnosticsLog.event("mpv play after ${(now - pausedAt) / 1000}s paused — back to the live edge")
            loadPipeline().reloadLive(url, resetRetries = false)
            return
        }
        if (coreSession.initialized) coreSession.mpvAsync { command(arrayOf("cycle", "pause")) }
    }

    fun seekBy(deltaMs: Long) {
        if (exoHandoff.exoActive) { exoHandoff.exoEngine?.seekBy(deltaMs); return }
        if (coreSession.initialized) coreSession.mpvAsync { command(arrayOf("seek", (deltaMs / 1000).toString(), "relative")) }
    }

    /**
     * Jump to an exact point of the playing film or episode — the end of an intro, recap or preview
     * being skipped. Exact on both engines (mpv's absolute seek, ExoPlayer's default): a skip lands
     * once, and a keyframe snap could put the viewer seconds back inside the part they just skipped.
     */
    fun seekTo(positionMs: Long) {
        if (state.isLiveContent) return
        if (exoHandoff.exoActive) { exoHandoff.exoEngine?.seekTo(positionMs); return }
        if (coreSession.initialized) coreSession.mpvAsync { command(MpvLoadCommand.seekTo(positionMs.coerceAtLeast(0))) }
    }

    fun beginSeekPreview() = seekPreview.begin()

    fun previewSeekTo(positionMs: Long) = seekPreview.previewTo(positionMs)

    fun endSeekPreview(commitPositionMs: Long?) = seekPreview.end(commitPositionMs)

    fun abortSeekPreview() = seekPreview.abort()

    fun onPreviewSeekRendered() = seekPreview.onFrameRendered()

    fun setSpeed(speed: Double) {
        if (exoHandoff.exoActive) exoHandoff.exoEngine?.setSpeed(speed) else if (coreSession.initialized) coreSession.mpvAsync { setPropertyDouble("speed", speed) }
        state.speed.value = speed
    }

    /** In-player A/V-sync nudge for a badly-muxed file (positive = delay audio). Per-file: resets to the
     *  Settings default on the next item, so it never carries a wrong offset onto a good file. */
    fun adjustAudioDelay(deltaMs: Int) {
        settingsBinder.applyAudioDelay((state.audioDelayMs.value + deltaMs).coerceIn(-5_000, 5_000))
        // Already remembering this item? Then the stored number follows the one on screen, or the
        // toggle would keep claiming to remember a value the user has since nudged away from.
        if (state.audioDelayRemembered.value) {
            val key = state.prefsKey() ?: return
            val ms = state.audioDelayMs.value
            scope.launch { playbackPrefs.rememberAudioDelay(key, ms) }
        }
    }

    /** Deliberate zoom choice from the HUD — applied now and remembered for this item. */
    fun setZoomModeByUser(mode: ZoomMode) {
        setZoomMode(mode)
        val key = state.prefsKey() ?: return
        scope.launch { playbackPrefs.rememberZoom(key, mode.name) }
    }

    /** Deliberate volume change from the HUD — applied now and remembered for this item. Mute is
     *  deliberately NOT remembered: it is a momentary action, not a preference for the title. */
    fun adjustVolumeByUser(delta: Int) {
        adjustVolume(delta)
        val key = state.prefsKey() ?: return
        val level = state.volume.value
        scope.launch { playbackPrefs.rememberVolume(key, level) }
    }

    /**
     * HUD "Remember this delay": store the current A/V-sync offset for this item, or forget it again.
     *
     * Forgetting also returns playback to the global Settings value straight away, so the toggle is
     * honest — leaving the stream on an offset it no longer remembers would look like it had failed.
     */
    fun toggleRememberAudioDelay() {
        val key = state.prefsKey() ?: return
        val remember = !state.audioDelayRemembered.value
        state.audioDelayRemembered.value = remember
        val ms = if (remember) state.audioDelayMs.value else null
        if (!remember) settingsBinder.applyAudioDelay(settingsBinder.baseAudioDelayMs)
        scope.launch { playbackPrefs.rememberAudioDelay(key, ms) }
    }

    // --- Volume (mpv software volume, independent of the system/hardware volume) ---
    fun setVolume(percent: Int) {
        val v = percent.coerceIn(0, VolumeCurve.MAX_PERCENT)
        // mpv cubes its volume property; VolumeCurve hands it the value that gives ExoPlayer's loudness.
        if (exoHandoff.exoActive) exoHandoff.exoEngine?.setVolume(v) else if (coreSession.initialized) coreSession.mpvAsync { setPropertyDouble("volume", VolumeCurve.mpvVolume(v)) }
        state.volume.value = v
        if (v > 0) state.preMuteVolume = v
    }

    fun adjustVolume(delta: Int) = setVolume(state.volume.value + delta)

    fun toggleMute() {
        if (state.volume.value > 0) { state.preMuteVolume = state.volume.value; setVolume(0) } else setVolume(state.preMuteVolume.coerceAtLeast(10))
    }

    // --- Zoom / aspect ---
    fun setZoomMode(mode: ZoomMode) {
        state.zoomMode.value = mode
        android.util.Log.i(OwnTVPlayer.TAG, "setZoomMode: mode=$mode direct=${state.directRender.value} aspect=${state.videoAspect.value} live=${state.isLiveContent}")
        // The surface VIEW resizes/crops itself per mode (see MpvVideoSurface, which observes zoomMode)
        // for every render path. Direct mode already fills the surface edge-to-edge on its own. GL mode
        // (software rescue) must be told to do the same — mpv's own keepaspect/panscan/aspect-override
        // are legacy properties that modern vo=gpu(-next) mostly ignores anyway, so rather than lean on
        // them we just disable mpv's internal scaling entirely and let the view be the single source of
        // truth for aspect/zoom in both render paths.
        if (state.directRender.value) return
        coreSession.mpvAsync {
            setPropertyString("video-unscaled", "no")
            setPropertyDouble("panscan", 0.0)
            setPropertyString("keepaspect", "no")
            setPropertyString("video-aspect-override", "no")
        }
    }

    fun stop() {
        abortSeekPreview()
        localFiles.stop()
        clearToast()
        exoHandoff.deactivateExo() // give the surface back to mpv before tearing down
        state.load.pendingExoStart = false
        state.loadGeneration++ // cancels any queued-but-not-yet-executed load
        state.load.expectingPlayback = false
        watchdogs.cancelAll()
        if (coreSession.initialized) {
            val held = state.hasActiveStream
            coreSession.mpvAsync { with(coreSession) { stopWithStopClassification("stop") } }
            if (held) coreSession.noteRelease()
        }
        state.currentUrl = null
        state.livePicture.value = null
        state.pendingUrl = null
        state.isPlaying.value = false
        state.buffering.value = false
        state.audioOnlyMedia.value = false
    }

    /**
     * The app moved to the background (Home / another app). An IPTV player has no background
     * playback — stop the stream so the demuxer cache and decoder buffers are freed immediately.
     * Holding them got the process LMK-killed at 490–620 MB PSS while invisible ("empty" state).
     */
    fun onAppBackgrounded() {
        val url = state.currentUrl ?: state.pendingUrl
        if (url != null) {
            // Remember a non-live item so the screensaver/Home → return can restore it paused at its
            // position. (Live just re-tunes; the archive/VOD stream is freed for memory while invisible.)
            state.backgroundRestore = if (!state.isLiveContent) {
                BackgroundRestore(
                    url, state.currentMetaSnapshot(), state.position.value, state.isPlaying.value,
                    state.tunedUserAgent, state.tunedHttpHeaders, state.reconnectUrlProvider, state.item.archiveThisItem,
                    tv.own.owntv.core.drm.DrmConfig.encode(state.currentDrm),
                    tv.own.owntv.core.player.ManifestType.encode(state.currentManifestType),
                    settingsBinder.vodEngineOverride, queue.playlist, queue.playlistIndex, queue.queueUserAgent,
                )
            } else null
            stop()
        }
    }

    /** Paired with [onAppBackgrounded]: restore a VOD that was freed while the app was in the background
     *  (e.g. the TV screensaver), so pressing Play just works instead of doing nothing on a freed stream. */
    fun onAppForegrounded() {
        val r = state.backgroundRestore ?: return
        state.backgroundRestore = null
        if (state.currentUrl != null) return // already playing something else
        // An episode comes back inside its queue, through the queue's own load: the item's headers, its
        // licence and — for Stalker — a freshly minted link all come from the queue entry.
        if (r.queue.isNotEmpty()) {
            loadPipeline().playEpisodes(r.queue, r.queueIndex, r.positionMs, r.queueUserAgent, r.vodEngineOverride, startPaused = !r.wasPlaying, preserveAudioOrder = true)
            return
        }
        loadPipeline().play(
            r.url,
            title = r.meta.title,
            subtitle = r.meta.subtitle,
            year = r.meta.year,
            logoUrl = r.meta.logoUrl,
            isLive = false,
            // An archive comes back as an archive, from its beginning — see [MpvLoadPipeline.reload].
            isArchive = r.isArchive,
            startPositionMs = if (r.isArchive) 0L else r.positionMs,
            startPaused = !r.wasPlaying,
            userAgent = r.userAgent,
            httpHeaders = r.httpHeaders,
            contentKey = r.meta.contentKey,
            seasonNumber = r.meta.seasonNumber,
            episodeNumber = r.meta.episodeNumber,
            rewindStartMs = r.meta.rewindStartMs,
            // Stalker VOD: without its provider the restore replays a create_link URL that has very
            // likely expired, with no way to mint a fresh one.
            reconnectProvider = r.reconnectProvider,
            drmConfig = r.drmConfig,
            manifestType = r.manifestType,
            vodEngineOverride = r.vodEngineOverride,
            trackKey = r.meta.trackKey,
        )
    }

    /** Drop any pending restore (e.g. on profile switch — don't bring back the previous user's item). */
    fun discardBackgroundRestore() { state.backgroundRestore = null }

    fun release() {
        abortSeekPreview()
        localFiles.release()
        clearToast()
        coreSession.holdPlaybackLocks(false)
        exoHandoff.clearFreezeCallbacks()
        watchdogs.cancelErrorCheck()
        exoBridge.stopExoTick()
        exoHandoff.release()
        scope.cancel()
        coreSession.releaseCore()
    }

    // --- Surface (driven by the MpvVideoSurface view) ---
    fun attachSurface(surface: Surface) {
        assertMainThread("attachSurface")
        coreSession.ensureInit()
        state.attachedSurface = surface
        state.surfaceAttached = true
        val gen = coreSession.bumpSurfaceGeneration()
        // A first Exo load, or an Exo renderer rebuild deliberately kept logically active while its old
        // decoder settled, is waiting for this Surface. Consume it before the ordinary exoActive branch.
        if (state.load.pendingExoStart) {
            state.load.pendingExoStart = false
            val url = state.pendingUrl
            val sub = state.load.pendingExoSub
            state.pendingUrl = null
            state.load.pendingExoSub = null
            if (url != null) {
                exoHandoff.startExo(url, state.load.pendingSeekMs, surface, sub = sub)
                if (state.load.pendingStartPaused) exoHandoff.exoEngine?.pause()
            }
            return
        }
        // ExoPlayer owns playback right now (ordinary Surface recreation) → give it the new surface.
        if (exoHandoff.exoActive) { exoHandoff.exoEngine?.setSurface(surface); return }
        val pendingLoad = state.pendingUrl != null
        coreSession.attachSurface(surface, gen, pendingLoad)
        // Flush a load that was waiting for the surface (so video output inits correctly the first time).
        state.pendingUrl?.let { coreSession.startLoad(it) }
    }

    fun setSurfaceSize(width: Int, height: Int) {
        assertMainThread("setSurfaceSize") // surfaceW/H are plain fields, published to main-thread readers
        state.surfaceW = width; state.surfaceH = height // remembered for the freeze-frame PixelCopy at handoff time
        if (exoHandoff.exoActive) return // ExoPlayer scales to the surface itself; nothing to tell mpv
        coreSession.setSurfaceSize(width, height)
    }

    /**
     * Detach [surface], but only while it is still the one being rendered into.
     *
     * A view handing the picture over to another view — the phone's channel screen going full
     * screen, or the full screen player docking into the mini player — is torn down *after* its
     * replacement has attached, so an unconditional detach at that moment blanks the view that just
     * took over. The TV app has one player view and calls the plain [detachSurface].
     */
    fun detachSurface(surface: Surface) {
        assertMainThread("detachSurface")
        if (state.attachedSurface !== surface) return
        detachSurface()
    }

    fun detachSurface() {
        assertMainThread("detachSurface")
        state.surfaceAttached = false
        state.attachedSurface = null
        coreSession.bumpSurfaceGeneration()
        if (exoHandoff.exoActive) { exoHandoff.exoEngine?.setSurface(null); return }
        coreSession.detachSurface()
    }

    // --- Audio Mode ---
    // Drop video output but keep audio playing at position. mpv `vid=no` stops the video decoder live
    // (no reload, audio uninterrupted); ExoPlayer (image-sub handoff path) just releases its surface.
    // Restored by exitAudioOnly() before the video surface remounts on return to fullscreen/mini.
    fun enterAudioOnly() {
        if (state.audioOnly.value) return
        state.audioOnly.value = true
        // Deselect the video track as well as dropping the surface: without it ExoPlayer keeps decoding
        // frames into nothing, so Audio Mode cost the same power as watching (and its first-frame
        // watchdog would eventually declare the device unable to render video).
        if (exoHandoff.exoActive) { exoHandoff.exoEngine?.setVideoTrackDisabled(true); exoHandoff.exoEngine?.setSurface(null); return }
        if (!coreSession.initialized) return
        coreSession.mpvAsync { setPropertyString("vid", "no") }
    }

    fun exitAudioOnly() {
        if (!state.audioOnly.value) return
        state.audioOnly.value = false
        if (exoHandoff.exoActive) {
            // Surface before track, always: leaving Audio Mode from the now-playing bar runs while the
            // full-screen SurfaceView is still unmounted, and re-enabling video with no surface makes
            // ExoPlayer build its decoder against a placeholder. The engine defers the re-enable to
            // whichever of these two arrives with a real surface (here, or the later attachSurface).
            state.attachedSurface?.let { exoHandoff.exoEngine?.setSurface(it) }
            exoHandoff.exoEngine?.setVideoTrackDisabled(false)
            return
        }
        if (!coreSession.initialized) return
        coreSession.mpvAsync { setPropertyString("vid", "auto") }
    }

    fun setBitrateTrackingEnabled(enabled: Boolean) {
        // Gated by the escape-hatch toggle: with it off, no throughput measuring ever starts.
        exoHandoff.exoEngine?.setBitrateTrackingEnabled(enabled && settingsBinder.measuredStreamStats)
    }
}
