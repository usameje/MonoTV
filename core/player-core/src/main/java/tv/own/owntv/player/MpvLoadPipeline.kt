package tv.own.owntv.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.R
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.MpvCodecPolicy.glUnsupported
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS
import tv.own.owntv.player.MpvTimings.LOW_FPS_SURFACE_RESET

/**
 * Play/queue load pipeline, [loadUrl] orchestrator, and retry/reload helpers for [OwnTVPlayer].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MpvLoadPipeline(
    private val scope: CoroutineScope,
    private val diagnostics: PlayerDiagnostics,
    private val vodEngineStore: tv.own.owntv.core.player.VodEngineStore,
    private val toastRenderer: PlayerToastRenderer,
    private val state: PlayerSessionState,
    private val queue: PlaybackQueue,
    private val localFiles: LocalFileSession,
    private val coreSession: MpvCoreSession,
    private val settingsBinder: MpvSettingsBinder,
    private val trackManager: MpvTrackManager,
    private val watchdogs: MpvWatchdogs,
    private val recoveryCoordinator: MpvRecoveryCoordinator,
    private val exoHandoff: VodExoHandoff,
    private val transport: PlayerTransportControls,
) {
    /** Reload the current item at its position (used when a setting change needs the chain re-inited). */
    fun reloadCurrentInPlace() {
        val url = state.currentUrl ?: return
        // mpv only. With ExoPlayer holding the item this opened the same film on mpv underneath it — a
        // second connection, the sound twice, then mpv's open watchdog put an error over the film.
        if (exoHandoff.exoActive) { exoHandoff.rebuildExoInPlace(); return }
        val gen = state.loadGeneration
        scope.launch {
            if (gen != state.loadGeneration) return@launch
            loadUrl(url, state.currentMetaSnapshot(), state.isLiveContent, if (state.isLiveContent) 0L else state.position.value, resetRetries = false)
        }
    }

    /** Play a single item described by [request] — clears any queue. */
    fun play(request: PlaybackRequest) {
        settingsBinder.vodEngineOverride = request.backendOverride
        // The provider belongs to the load. A VOD load with none clears whatever the previous
        // item left behind; live keeps the field as-is when none is passed, because LiveViewModel
        // installs the live provider on BOTH engines just before calling this.
        if (request.reconnectProvider != null || !request.isLive) state.reconnectUrlProvider = request.reconnectProvider
        state.currentHeaders = StreamHeaders.decode(request.httpHeaders)
        state.currentDrm = tv.own.owntv.core.drm.DrmConfig.decode(request.drmConfig)
        state.currentManifestType = tv.own.owntv.core.player.ManifestType.decode(request.manifestType)
        // The channel's own UA wins over the playlist-wide one: a playlist sets one UA for the
        // whole provider, an EXTVLCOPT line sets it for the one restream that needs it.
        state.currentUserAgent = StreamHeaders.userAgentOf(state.currentHeaders) ?: request.userAgent?.takeIf { it.isNotBlank() }
        state.tunedUserAgent = request.userAgent?.takeIf { it.isNotBlank() }
        state.tunedHttpHeaders = request.httpHeaders
        settingsBinder.prerollOverrideSecs = request.livePrerollSecsOverride
        settingsBinder.liveBufferOverride = request.liveBufferOverride
        queue.clear()
        state.zoomMode.value = settingsBinder.defaultZoom // start new content at the user's default zoom
        if (!request.muted) transport.setVolume(settingsBinder.defaultVolume) // …and at the default volume; loadUrl re-applies any per-item override
        loadUrl(
            request.url,
            request.meta,
            request.isLive,
            request.startPositionMs,
            request.muted,
            isArchive = request.isArchive,
            startPaused = request.startPaused,
        )
    }

    /** Play a single item (movie / live channel) — clears any queue. [muted] is used by the live preview.
     *  [userAgent] is the per-source custom UA from source settings; null means use the default. */
    fun play(
        url: String,
        title: String? = null,
        subtitle: String? = null,
        year: String? = null,
        logoUrl: String? = null,
        isLive: Boolean = false,
        startPositionMs: Long = 0,
        muted: Boolean = false,
        isArchive: Boolean = false,
        startPaused: Boolean = false,
        userAgent: String? = null,
        httpHeaders: String? = null,
        drmConfig: String? = null,
        manifestType: String? = null,
        contentKey: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        rewindStartMs: Long? = null,
        livePrerollSecsOverride: Int? = null,
        liveBufferOverride: LiveBuffer.Override? = null,
        reconnectProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider? = null,
        vodEngineOverride: tv.own.owntv.core.player.EnginePreference? = null,
        trackKey: String? = null,
        programmeLengthMs: Long? = null,
    ) = play(
        PlaybackRequest(
            url = url,
            meta = MediaMeta(
                title, subtitle, year, logoUrl, contentKey, seasonNumber, episodeNumber, rewindStartMs, trackKey,
                programmeLengthMs = programmeLengthMs,
            ),
            isLive = isLive,
            isArchive = isArchive,
            startPositionMs = startPositionMs,
            startPaused = startPaused,
            muted = muted,
            userAgent = userAgent,
            httpHeaders = httpHeaders,
            drmConfig = drmConfig,
            manifestType = manifestType,
            reconnectProvider = reconnectProvider,
            livePrerollSecsOverride = livePrerollSecsOverride,
            liveBufferOverride = liveBufferOverride,
            backendOverride = vodEngineOverride,
        ),
    )

    /** Play a queue (a season's episodes) starting at [startIndex] — enables prev/next.
     *  [userAgent] is the per-source custom UA from source settings; null means use the default. */
    fun playEpisodes(
        items: List<PlaylistItem>,
        startIndex: Int,
        startPositionMs: Long = 0,
        userAgent: String? = null,
        vodEngineOverride: tv.own.owntv.core.player.EnginePreference? = null,
        startPaused: Boolean = false,
        preserveAudioOrder: Boolean = false,
    ) {
        // Headers are a per-ITEM property in a queue (an M3U episode line can carry its own
        // #EXTVLCOPT), so they're applied in loadItem, not once for the whole queue.
        settingsBinder.vodEngineOverride = vodEngineOverride
        val item = queue.prepareQueue(items, startIndex, userAgent, preserveAudioOrder) ?: return
        state.zoomMode.value = settingsBinder.defaultZoom
        transport.setVolume(settingsBinder.defaultVolume)
        loadItem(item, startPositionMs, startPaused)
        queue.updateNav()
    }

    /** Load a queue item. A plain item loads its stored URL synchronously (unchanged path); an item
     *  with [PlaylistItem.resolveUrl] awaits the fresh URL off-main first, aborting if a newer
     *  load/stop supersedes it meanwhile (same generation guard as the live reconnect resolve). */
    fun loadItem(item: PlaylistItem, startPositionMs: Long, startPaused: Boolean = false) {
        val queueGeneration = ++state.queueLoadGeneration
        val resolve = item.resolveUrl
        val resolveSubtitles = item.resolveLocalSubtitles
        // Per-item headers replace (never merge with) the previous item's, so a queue that mixes
        // header-carrying and plain episodes can't leak one item's Referer onto the next.
        state.currentHeaders = StreamHeaders.decode(item.httpHeaders)
        state.currentDrm = tv.own.owntv.core.drm.DrmConfig.decode(item.drmConfig)
        state.currentManifestType = tv.own.owntv.core.player.ManifestType.decode(item.manifestType)
        state.currentUserAgent = StreamHeaders.userAgentOf(state.currentHeaders) ?: queue.queueUserAgent
        state.tunedUserAgent = queue.queueUserAgent
        state.tunedHttpHeaders = item.httpHeaders
        // A queue item that mints its URL (Stalker episode) reuses that same resolver as its
        // reconnect provider, so a retry after the short-lived link expires asks the portal again
        // instead of replaying a dead URL. An item with a stable URL clears the previous item's
        // provider: the lifetime is the load, never the player.
        state.reconnectUrlProvider = resolve?.let { tv.own.owntv.core.stalker.ReconnectUrlProvider { it() } }
        if (resolve == null && resolveSubtitles == null) {
            loadUrl(item.url, item.meta, isLive = false, startPositionMs, startPaused = startPaused)
            return
        }
        val gen = state.loadGeneration
        state.buffering.value = true // resolving counts as loading — keep the spinner up instead of a dead frame
        state.resolvingQueueGeneration = queueGeneration
        scope.launch {
            val url = try {
                withContext(Dispatchers.IO) { resolve?.invoke() ?: item.url }
            } catch (e: Exception) {
                android.util.Log.w(OwnTVPlayer.TAG, "queue item resolve failed: ${e.message}")
                if (gen == state.loadGeneration && queueGeneration == state.queueLoadGeneration) {
                    state.resolvingQueueGeneration = -1
                    state.buffering.value = false
                    state.error.value = PlaybackFailure.StreamLink
                }
                return@launch
            }
            val meta = resolveSubtitles?.invoke()?.let { item.meta.copy(localSubtitles = item.meta.localSubtitles + it) }
                ?: item.meta
            if (gen != state.loadGeneration || queueGeneration != state.queueLoadGeneration) return@launch
            state.resolvingQueueGeneration = -1
            loadUrl(url, meta, isLive = false, startPositionMs, startPaused = startPaused)
        }
    }

    /** Move a legacy URL-keyed VOD pin onto the stable content key (no-op without one). */
    private fun migrateVodPin(url: String, stableKey: String?) {
        if (stableKey == null) return
        scope.launch { vodEngineStore.migrateKey(url, stableKey) }
    }

    fun loadUrl(
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        muted: Boolean = false,
        resetRetries: Boolean = true,
        isArchive: Boolean = false,
        startPaused: Boolean = false,
    ) {
        transport.abortSeekPreview()
        if (!localFiles.openRelayFor(url) { transport.toast(toastRenderer.text(R.string.sync_error_unreachable)) }) {
            transport.stop()
            state.error.value = PlaybackFailure.LostConnection
            return
        }
        // Internal retries keep the current item's notice; a new item must never inherit it.
        if (resetRetries) {
            transport.clearToast()
            localFiles.trackLocalFile(meta)
        }
        val wasLocalAudio = state.currentMetaSnapshot().isAudioItem
        recoveryCoordinator.abandonedLiveUrl = null
        coreSession.ensureInit(meta.isAudioItem)
        coreSession.restoreTrimmedCache()
        // THE per-load reset. Everything this load must not inherit from the previous one is in
        // [LoadState], so forgetting it is one assignment that cannot be partially done. The four values
        // that are not simply cleared come from this call's own arguments.
        state.videoChainFailed = CompletableDeferred()
        // A retry keeps the CH+/− press its item claimed; a new item claims the press that caused it.
        val zapPressAt = if (resetRetries) ZapTiming.shared.claim(android.os.SystemClock.elapsedRealtime()) else state.load.zapPressAt
        state.load = LoadState(
            zapPressAt = zapPressAt,
            loadStartTime = android.os.SystemClock.elapsedRealtime(),
            pendingStartPaused = startPaused,
            expectingPlayback = true,
            pendingSeekMs = startPositionMs,
        )
        if (resetRetries) exoHandoff.deactivateExo() // a brand-new item always plays on mpv (drops any Exo handoff)
        state.currentTitle = meta.title
        state.currentSubtitle = meta.subtitle
        state.currentYear = meta.year
        state.currentLogoUrl = meta.logoUrl
        state.currentSeasonNumber = meta.seasonNumber
        state.currentEpisodeNumber = meta.episodeNumber
        state.currentRewindStartMs = meta.rewindStartMs
        // reactive — refreshes the HUD title / "now watching" card on every load
        state.currentMeta.value = state.titleLogo?.takeIf { it.first == meta.artKey }?.let { meta.copy(titleLogoUrl = it.second) } ?: meta
        // Apple FairPlay: no Android device can decrypt it, and neither engine is worth a try. Stop the
        // previous item and say why, as [abandonLive] does.
        if (state.currentDrm?.scheme == tv.own.owntv.core.drm.DrmConfig.Scheme.FAIRPLAY) {
            LiveDiagnosticsLog.event("FairPlay-protected item — not playable on Android")
            transport.stop()
            state.error.value = PlaybackFailure.FairPlay
            return
        }
        state.isLiveContent = isLive
        state.currentUrl = url
        state.currentContentKey = meta.contentKey
        state.livePicture.value = meta.contentKey?.takeIf { isLive && !TimeshiftServer.isLocal(url) }?.let { LivePicture(it) }
        LiveDiagnosticsLog.event(
            "mpv_load live=$isLive url=${HttpClient.redactUrl(url)} " +
                "ua=${if (state.currentUserAgent.isNullOrBlank()) "default" else "custom"}",
        )
        state.loadGeneration++
        watchdogs.cancelAll()
        state.error.value = null
        diagnostics.markLoad() // scope captured codec/audio errors to this stream
        state.videoRes.value = null
        val previousFps = state.videoFps.value // read before the reset: decides the fresh surface below
        state.videoFps.value = null
        state.playbackStarted.value = false
        // The track lists are this load's own. Left in place, the remembered language was applied to the
        // previous engine's list — an id that means nothing to the new one — and marked done before
        // this load had listed a track (a series' language was lost on the ExoPlayer → mpv switch).
        trackManager.audioTrackList.value = emptyList(); state.audioCount.value = 0
        trackManager.subTrackList.value = emptyList(); state.subCount.value = 0
        state.audioOnlyMedia.value = meta.isAudioItem // other items are classified once their tracks are known
        // A genuinely new item resets the failure budget; an auto-retry / software-fallback reload of
        // the SAME item passes resetRetries=false to keep that state — see [ItemState].
        if (resetRetries) {
            // Position and duration are pushed by the engines and were never cleared, so a new item
            // inherited the outgoing one's readout until its own first report arrived. For a second
            // or two after an auto-advance the HUD therefore still saw "8 seconds from the end" and
            // popped the next-episode card for the episode AFTER the one just started. Seeding them
            // from this load's own arguments closes that window. Same-item reloads (retry, engine
            // switch, reconnect) keep their live values — they pass resetRetries=false.
            state.position.value = startPositionMs
            state.duration.value = meta.programmeLengthMs ?: 0L
            state.bufferedMs.value = 0L
            // A/V-sync starts at the Settings default and unremembered, until applyRememberedPrefs
            // below says otherwise. Inside the new-item branch on purpose: a retry, a software
            // fallback or a reconnect is the SAME stream, and resetting there dropped a remembered
            // delay to the global value until the Room read came back (an audible sync jump), and
            // lost an un-remembered nudge outright. Zoom and volume already survive a retry
            // untouched; this is the same rule.
            settingsBinder.applyAudioDelay(settingsBinder.baseAudioDelayMs)
            state.audioDelayRemembered.value = false
            // Decode path for this item, decided BEFORE the reset because it is a compare-then-set: a
            // catch-up archive starts mid-GOP, which SOME hardware decoders can't recover from (audio
            // plays, no video frame ever arrives) — but most cope, and pinning every archive to software
            // cost all of them hardware decoding. So an archive opens in hardware like everything else
            // and only starts in software on a channel already caught failing this session
            // ([tryArchiveSoftwareRescue] does the catching). Everything else follows the user's
            // hardware-decoding setting. (Software renders via GL, broken on the emulator, so skip it there.)
            val wantSoftware = isArchive && !glUnsupported && LiveStreamQuirks.archiveNeedsSoftware(url)
            // A catch-up archive opens on the direct surface like a film. It used to start on the copy path
            // because the direct decoder could freeze on an archive's first frame and hold mpv's core lock;
            // the engine now fails a stalled decoder after 3 s and drops the slices before the first keyframe,
            // and the copy path itself cannot decode 1080i H.264 on the TCL (no output from two buffers, then
            // software at 50 fields a second). The copy rung stays in the rescue ladder behind it.
            val needReconfig = state.item.forceSoftwareThisLoad != wantSoftware || state.item.ccSoftwareOverride ||
                state.item.forceCopyThisLoad
            // THE reset. Everything a new item must not inherit is in [ItemState]; the values that are not
            // simply cleared are handed to the constructor, so the whole thing stays one statement.
            state.item = ItemState(
                altFormatBaseUrl = url,
                archiveThisItem = isArchive,
                forceSoftwareThisLoad = wantSoftware,
            )
            trackManager.sessionExternalSubs.clear() // genuinely new item → its own external-sub session
            trackManager.sessionExternalSubs.addAll(meta.localSubtitles)
            trackManager.applySubtitleDelay(0) // timing never carries onto another item/subtitle
            if (needReconfig) coreSession.mpvAsync { with(settingsBinder) { applyRenderConfig() } }
        }
        // AFTER the per-load defaults above, never before: this reads the item's own remembered zoom /
        // volume / audio delay and applies them over those defaults, so a reset that ran later would
        // undo it. It is asynchronous and generation-guarded, so it still cannot delay the load.
        trackManager.applyRememberedPrefs(meta.contentKey ?: url)
        trackManager.recallTracks(meta.trackKey ?: meta.contentKey ?: url)
        // The decode watchdog's own state rode in [LoadState] above; the StateFlows it feeds are here.
        state.videoAspect.value = null
        state.videoSize.value = null
        state.streamChips.value = emptyList()
        state.subText.value = null
        // ExoPlayer-preferred mode (Settings → Player → Movies & Series player): Movies & Series start
        // on ExoPlayer, with mpv as the automatic fallback (the reverse of the default chain). A per-item gear-toggle pin
        // overrides the setting in either direction. Catch-up stays on mpv (an archive needs mpv's
        // mid-GOP handling and its software rescue rung — timeshift recordings are damaged often enough
        // that starting them on ExoPlayer trades a fast start for a support queue), and same-item mpv
        // retries (resetRetries=false, incl. the Exo→mpv fallback itself) never reroute. The HUD gear
        // toggle still switches a playing archive by hand; only the automatic start is pinned.
        // A back-to-back >1080p (4K-class) load on the SAME reused Surface throws Realtek 0x80001000 / a
        // frame-drop "slideshow" (the VPU buffer queue stays dirty after a heavy session), so such a load
        // gets a freshly recreated SurfaceView. Read and clear the flag HERE, above the engine split: the
        // hardware doesn't care which engine draws, and clearing it below the Exo-primary early return
        // left it set — so it leaked into whatever mpv load came next and forced a pointless recreate
        // there, while the Exo load that actually needed one never got it.
        val forceSurfaceReset = state.forceSurfaceResetNextLoad
        state.forceSurfaceResetNextLoad = false
        // Also after a live channel of 30 fps or less that mpv was still playing: zapped straight on from
        // it on the same surface, a 50 fps channel presented ~37 fps on the TCL (Realtek) — late present
        // fences, mpv dropping frames — until the surface was recreated, while after a 50 fps channel or
        // a stop it presents the full rate. A fresh surface costs that one zap ~0.3 s.
        val afterLowFrameRateLive = isLive && coreSession.mpvHasActiveFile.get() && previousFps != null && previousFps <= LOW_FPS_SURFACE_RESET
        val localAudio = meta.isAudioItem
        if (localAudio) transport.enterAudioOnly()
        else if (wasLocalAudio) transport.exitAudioOnly()
        val needsFreshSurface = !localAudio && (state.lastVideoHeightPx > 1080 || forceSurfaceReset || afterLowFrameRateLive) && state.surfaceAttached
        // Read the stable key first, then the legacy URL key that older builds wrote; a legacy
        // hit is rewritten under the stable key so it survives the next re-sync/Stalker resolve.
        //
        // Only a pin the USER made with the HUD engine toggle may override the setting. Nothing the
        // player learns by itself does: the setting means "start here every time", so a run of failures
        // — which on a public playlist is usually dead links, not this TV — can never quietly retire the
        // chosen engine. The cost is that a genuinely undecodable file pays its fallback on every open;
        // the user's remedy is the toggle, which is one click and visible.
        val pinKey = meta.contentKey
        val pinnedToExo: Boolean? = when {
            pinKey != null && pinKey in settingsBinder.vodPinnedMpv -> false
            pinKey != null && pinKey in settingsBinder.vodPinnedExo -> true
            url in settingsBinder.vodPinnedMpv -> { migrateVodPin(url, pinKey); false }
            url in settingsBinder.vodPinnedExo -> { migrateVodPin(url, pinKey); true }
            else -> null
        }
        // A protected item can only play on ExoPlayer, which has the CDM; mpv has none. That
        // outranks both the setting and a per-item pin, because the alternative is not a slower route
        // but no route at all.
        val drmProtected = state.currentDrm != null
        val route = VodArchiveRouting.decide(
            isArchive = isArchive,
            liveSetting = settingsBinder.liveEngine,
            vodSetting = settingsBinder.vodEngine,
            playlistOverride = settingsBinder.vodEngineOverride,
            pinnedToExo = pinnedToExo,
            drmProtected = drmProtected,
        )
        val startOnExo = route.startOnExo
        settingsBinder.itemEngine = route.itemEngine
        if (!isLive && startOnExo && resetRetries) {
            state.item.exoPrimaryThisItem = true
            state.item.exoVodFallback = true // Exo owns VOD playback as an ENGINE — same HUD interception as fallback
            android.util.Log.i(OwnTVPlayer.TAG, "VOD starting on ExoPlayer (preferred engine setting)")
            state.buffering.value = true
            val surface = state.attachedSurface.takeUnless { localAudio }
            if (surface == null && !localAudio) {
                // First open: the player screen's SurfaceView isn't composed yet — attachSurface flushes.
                state.pendingUrl = url
                state.load.pendingExoStart = true
            } else if (coreSession.initialized && coreSession.mpvHasActiveFile.get()) {
                // A previous item may still be playing on mpv: stop it and free its connection/decoder
                // BEFORE Exo opens (one-connection panels), same ordering as the image-sub handoff.
                val gen = state.loadGeneration
                coreSession.mpvAsync {
                    with(coreSession) { stopWithStopClassification("exo primary vod") }
                    setPropertyString("vo", "null")
                    runCatching { this.detachSurface() }; coreSession.mpvHasSurface = false
                    scope.launch {
                        if (gen != state.loadGeneration) return@launch
                        // Wait for mpv's MediaCodec to finish releasing before Exo claims the decoder —
                        // the same wait every other engine transition already does. Without it, a TV box
                        // with a single hardware decoder hands Exo a codec the outgoing engine still
                        // holds, which fails instantly (Realtek 0x80001000 / a black surface).
                        delay(DECODER_RELEASE_MS)
                        if (gen != state.loadGeneration) return@launch
                        if (needsFreshSurface) {
                            // 4K-class item on a surface the previous heavy session left dirty: recreate the
                            // SurfaceView and let attachSurface route it straight into startExo, exactly as
                            // the manual engine toggle does. Reusing the surface here is what produces the
                            // black picture / slideshow this gate exists to prevent.
                            state.pendingUrl = url
                            state.load.pendingExoStart = true
                            state.surfaceResetToken.value++
                            return@launch
                        }
                        val s = state.attachedSurface.takeUnless { localAudio }
                        if (s == null && !localAudio) return@launch
                        exoHandoff.startExo(url, startPositionMs, s, sub = null)
                        if (startPaused) exoHandoff.exoEngine?.pause()
                    }
                }
            } else if (needsFreshSurface) {
                // Same 4K-class gate with no mpv file to hand off (e.g. Exo→Exo back to back).
                state.pendingUrl = url
                state.load.pendingExoStart = true
                state.surfaceResetToken.value++
            } else {
                exoHandoff.startExo(url, startPositionMs, surface, sub = null)
                if (startPaused) exoHandoff.exoEngine?.pause()
            }
            return
        }
        if (!isLive && !startOnExo && resetRetries) {
            MpvFallbackLog.record(
                context = null,
                scope = if (isArchive) MpvFallbackLog.Scope.ARCHIVE else MpvFallbackLog.Scope.VOD,
                trigger = if (pinnedToExo == false) MpvFallbackLog.Trigger.ROUTE_PIN else MpvFallbackLog.Trigger.ROUTE_SETTING,
                reason = MpvFallbackLog.Reason.USER_PIN_OR_OVERRIDE,
                ffmpegAvailable = FfmpegAudio.available,
                detail = route.itemEngine.name,
            )
        }
        // Mute is a global mpv property, so set it now (applies whenever the file actually loads). The
        // live preview mutes; everything else plays with sound.
        coreSession.mpvAsync { setPropertyBoolean("mute", muted) }
        // Defer the actual loadfile until a surface exists, otherwise mpv inits video output with no
        // surface and falls back to audio-only. attachSurface() flushes the pending load.
        // A back-to-back >1080p (4K-class) load on the SAME reused Surface throws Realtek 0x80001000 / a
        // frame-drop "slideshow" (the VPU buffer queue stays dirty after a heavy session) — so recreate the
        // SurfaceView first and let the fresh surface's attachSurface() flush this load. Covers BOTH VOD
        // auto-play AND live channel zapping (4K→next 4K via D-pad/CH±, which otherwise hangs until you back
        // out and re-enter — a manual surface recreate). Only when the PREVIOUS item was >1080p, so normal
        // playback and the first 4K load are untouched.
        state.mpvLoadCount++
        state.usedFreshSurface = needsFreshSurface
        if (needsFreshSurface) {
            LiveDiagnosticsLog.event("mpv load waits for a fresh surface (previous item ${state.lastVideoHeightPx}p)")
            state.pendingUrl = url
            state.surfaceResetToken.value++
        } else if (state.surfaceAttached || localAudio) {
            coreSession.startLoad(url)
        } else {
            state.pendingUrl = url
        }

        if (!isLive) {
            watchdogs.startVodWatchdog()
        } else {
            watchdogs.startLiveStallWatchdog()
        }
    }

    /**
     * HUD "Retry" on an error. The HUD offers it for *any* failed playback, so this must not assume
     * live: reloading a movie through the live path restarted it at 00:00 with live demuxer settings
     * and the live watchdogs attached, and — with a stale Stalker [PlayerSessionState.reconnectUrlProvider] left over
     * from a previous channel — could even mint and play a live URL instead of the movie.
     */
    fun retry() {
        // After a live give-up [MpvRecoveryCoordinator.abandonLive] has stopped the stream, so the URL is the one it gave up on —
        // Retry used to return here and do nothing on that error screen, on both apps.
        val url = state.currentUrl ?: recoveryCoordinator.abandonedLiveUrl?.also { state.currentUrl = it } ?: return
        recoveryCoordinator.abandonedLiveUrl = null
        reload(url, isLive = state.isLiveContent, resetRetries = true)
    }

    /**
     * Re-fetch the live edge — used by the stall-reconnect watchdogs. Always reloads as live from
     * the edge; see [reload] for the shared body.
     */
    fun reloadLive(url: String, resetRetries: Boolean) = reload(url, isLive = true, resetRetries = resetRetries)

    /**
     * Reload the current item. For an expiring-URL source (Stalker, [PlayerSessionState.reconnectUrlProvider] set) it
     * mints a fresh URL first (a network call on IO); otherwise it reloads [url] directly.
     * `loadGeneration` is captured so a zap/stop during the resolve aborts the reload.
     *
     * Live restarts at the edge; VOD resumes where it stopped, which is the whole point of retrying
     * a movie 40 minutes in. A catch-up archive stays an archive and restarts from its beginning, as
     * [engineSwitchResumePos] does: reloaded as a plain VOD item it lost its probe, its rescue rungs and
     * its engine pin, and resumed at an offset the panel cannot serve.
     */
    fun reload(url: String, isLive: Boolean, resetRetries: Boolean) {
        val archive = !isLive && state.item.archiveThisItem
        val startAt = if (isLive || archive) 0L else state.position.value
        val provider = state.reconnectUrlProvider
        if (provider == null) {
            loadUrl(url, state.currentMetaSnapshot(), isLive = isLive, startPositionMs = startAt, resetRetries = resetRetries, isArchive = archive)
            return
        }
        val gen = state.loadGeneration
        scope.launch {
            val fresh = withContext(Dispatchers.IO) {
                runCatching { provider.freshUrl() }.getOrNull()
            }
            if (gen != state.loadGeneration || state.currentUrl == null) return@launch // zapped/stopped during resolve
            loadUrl(fresh ?: url, state.currentMetaSnapshot(), isLive = isLive, startPositionMs = startAt, resetRetries = resetRetries, isArchive = archive)
        }
    }
}
