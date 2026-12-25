package tv.own.owntv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.player.MpvFailurePolicy.BROKEN_PTS_HITS
import tv.own.owntv.player.MpvFailurePolicy.MAX_LIVE_RECONNECTS
import tv.own.owntv.player.MpvFailurePolicy.TOLERANT_DEMUX_AFTER_RECONNECTS
import tv.own.owntv.player.MpvFailurePolicy.isSessionLimitRefusal
import tv.own.owntv.player.MpvTimings.ARCHIVE_DROP_WINDOW_MS
import tv.own.owntv.player.MpvTimings.ARCHIVE_STALL_MS
import tv.own.owntv.player.MpvTimings.CORE_RESET_SETTLE_MS
import tv.own.owntv.player.MpvTimings.DECODER_GRACE_AFTER_LOAD_MS
import tv.own.owntv.player.MpvTimings.EOF_GRACE_MS
import tv.own.owntv.player.MpvTimings.LIVE_OPEN_TIMEOUT_MS
import tv.own.owntv.player.MpvTimings.LIVE_STALL_LIMIT
import tv.own.owntv.player.MpvTimings.LIVE_STALL_LIMIT_LOW_SPEC
import tv.own.owntv.player.MpvTimings.LIVE_STALL_POLL_LOW_SPEC_MS
import tv.own.owntv.player.MpvTimings.LIVE_STALL_POLL_MS

internal class MpvWatchdogs(
    private val scope: CoroutineScope,
    private val diagnostics: PlayerDiagnostics,
    private val connectivity: tv.own.owntv.core.network.ConnectivityObserver,
    private val mpvStreamInfo: MpvStreamInfo,
    private val isPlaying: MutableStateFlow<Boolean>,
    private val position: StateFlow<Long>,
    private val buffering: MutableStateFlow<Boolean>,
    private val error: MutableStateFlow<PlaybackFailure?>,
    private val errorInfo: MutableStateFlow<ErrorInfo?>,
    private val audioOnly: StateFlow<Boolean>,
    private val audioOnlyMedia: MutableStateFlow<Boolean>,
    private val archiveStalled: MutableSharedFlow<Unit>,
    private val lowSpecDevice: () -> Boolean,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val loadGeneration: () -> Int,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val exoActive: () -> Boolean,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val archiveHlsFallbackUrl: () -> String?,
    private val looksLikeDecoderFailure: (String?) -> Boolean,
    private val hardwareCannotDecodeCurrent: () -> Boolean,
    private val tryArchiveSoftwareRescue: (String) -> Boolean,
    private val tryDecodeRescue: (String) -> Boolean,
    private val fallbackToExoVod: (PlaybackFailure, Boolean) -> Boolean,
    private val vodErrorMessage: (PlaybackFailure) -> PlaybackFailure,
    private val decodeFailureMessage: (String?) -> PlaybackFailure,
    private val mediaSpec: () -> MediaSpec?,
    private val hardReset: () -> Unit,
    private val triggerHardReset: () -> Unit,
    private val showLiveOpenFailure: () -> Unit,
    private val noteNeedsTolerantDemux: (String, String) -> Unit,
    private val reloadLive: (String, Boolean) -> Unit,
    private val loadUrl: (
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        resetRetries: Boolean,
        isArchive: Boolean,
    ) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
    private val stopWithStopClassification: MpvCore.(String) -> Unit,
) {
    private var errorCheckJob: Job? = null
    private var videoCheckJob: Job? = null
    // Live silent-freeze watchdog (see companion constants): polls time-pos while a live stream is playing
    // and reconnects when it stops advancing. item.liveStallReconnects is the consecutive-failure budget; it
    // resets to 0 once playback is healthy again (or on a genuinely new item).
    private var liveStallJob: Job? = null

    /** mpv's own `paused-for-cache`, for the live stall watchdog. The spinner flag is not enough — the
     *  app raises it itself while it waits or reconnects. Main thread. */
    var mpvPausedForCache = false

    /** The live no-progress watchdog's cadence for THIS device — see the companion constants for the
     *  two tiers and the detection time each produces. `lowSpec` is the same test [PlayerBudget] uses. */
    val liveStallPollMs: Long get() = if (lowSpecDevice()) LIVE_STALL_POLL_LOW_SPEC_MS else LIVE_STALL_POLL_MS
    val liveStallLimit: Int get() = if (lowSpecDevice()) LIVE_STALL_LIMIT_LOW_SPEC else LIVE_STALL_LIMIT

    fun cancelAll() {
        errorCheckJob?.cancel()
        videoCheckJob?.cancel()
        liveStallJob?.cancel()
    }

    fun cancelErrorAndVideoChecks() {
        errorCheckJob?.cancel()
        videoCheckJob?.cancel()
    }

    fun cancelErrorCheck() {
        errorCheckJob?.cancel()
    }

    fun cancelVideoCheck() {
        videoCheckJob?.cancel()
    }

    fun scheduleEofGrace(gen: Int, block: suspend () -> Unit) {
        errorCheckJob?.cancel()
        errorCheckJob = scope.launch {
            // Unclassified END_FILE is not always a final failure: slow or flaky live
            // streams can still report FILE_LOADED shortly after. Give mpv a short grace
            // window; FILE_LOADED clears load.expectingPlayback/cancels this path.
            delay(EOF_GRACE_MS)
            if (!load().expectingPlayback || gen != loadGeneration()) return@launch
            block()
        }
    }

    /**
     * mpv complained about this live feed's timestamps. Past [BROKEN_PTS_HITS] that is the pathological
     * feed, not a discontinuity: switch to free-running video timing right away (both properties apply at
     * runtime) and remember the stream so its next open starts that way, `correct-pts` included — that one
     * only takes effect at decoder init, so this load keeps the accurate-PTS decode path.
     */
    fun noteBrokenTimestamp() {
        val currentLoad = load()
        if (currentLoad.brokenPtsHandled || ++currentLoad.brokenPtsHits < BROKEN_PTS_HITS) return
        currentLoad.brokenPtsHandled = true
        currentUrl()?.let { LiveStreamQuirks.rememberBrokenTimestamps(it) }
        LiveDiagnosticsLog.event("mpv reported ${currentLoad.brokenPtsHits} broken video timestamps — switching to free-running video timing")
        mpvAsync {
            setPropertyString("video-sync", "desync")
            setPropertyString("framedrop", "no")
        }
    }

    /**
     * Watch a catch-up archive that is playing for its clock to stop: [ARCHIVE_STALL_MS] at one position
     * while not paused by the user raises [archiveStalled] once, and the watch ends. A user pause, or any
     * movement (a timestamp reset counts), restarts the count. Runs inside the load's watchdog job, so a
     * new load, a stop or an error ends it with the job.
     */
    private suspend fun watchArchiveStall(gen: Int) {
        var lastPos = position.value
        var stillSince = 0L
        var dropsAtStart: Long? = null
        var dropsSince = 0L
        while (gen == loadGeneration()) {
            delay(1000)
            // Frames lost, counted over steady playback only: a pause or a refill starts the window again.
            val tickAt = android.os.SystemClock.elapsedRealtime()
            if (!isPlaying.value || buffering.value) {
                dropsAtStart = null
            } else if (dropsAtStart == null) {
                dropsAtStart = readFrameDrops()
                dropsSince = tickAt
            } else if (tickAt - dropsSince >= ARCHIVE_DROP_WINDOW_MS) {
                val drops = readFrameDrops()
                if (gen != loadGeneration()) return
                if (drops != null && rescueArchiveDrops(drops - dropsAtStart, tickAt - dropsSince)) return
                dropsAtStart = drops
                dropsSince = tickAt
            }
            val pos = position.value
            if (pos != lastPos || !isPlaying.value) {
                lastPos = pos
                stillSince = 0L
                continue
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (stillSince == 0L) stillSince = now
            if (now - stillSince >= ARCHIVE_STALL_MS) {
                android.util.Log.w(OwnTVPlayer.TAG, "archive stalled for ${now - stillSince}ms at ${pos}ms")
                archiveStalled.tryEmit(Unit)
                return
            }
        }
    }

    /** Frames mpv has dropped so far on this load, by the output and by the decoder. */
    private suspend fun readFrameDrops(): Long? = mpvStreamInfo.readOnMpv { m ->
        (m.getPropertyInt("frame-drop-count") ?: 0).toLong() + (m.getPropertyInt("decoder-frame-drop-count") ?: 0)
    }

    /**
     * A catch-up that plays but keeps losing frames ([ArchiveDropCheck]) on the copy path or in software:
     * the direct path already failed it, so it goes to ExoPlayer, which decodes in hardware. Returns true
     * when playback was moved.
     */
    private suspend fun rescueArchiveDrops(dropped: Long, windowMs: Long): Boolean {
        val (hwdec, fps) = mpvStreamInfo.readOnMpv { m -> m.getPropertyString("hwdec-current") to m.getPropertyDouble("container-fps") }
            ?: return false
        if (!ArchiveDropCheck.tooMany(dropped, fps ?: Double.NaN, windowMs)) return false
        val detail = "catch-up dropped $dropped frames in ${windowMs / 1000}s at ${fps}fps on hwdec='$hwdec'"
        return when (ArchiveDropCheck.action(hwdec)) {
            ArchiveDropCheck.Action.EXOPLAYER ->
                fallbackToExoVod(PlaybackFailure.MpvOpenDecode, false).also { handed ->
                    // Only when it happened: an mpv-only engine setting refuses the handover.
                    if (handed) {
                        android.util.Log.w(OwnTVPlayer.TAG, "$detail — handing to ExoPlayer")
                        LiveDiagnosticsLog.event("$detail — handing to ExoPlayer")
                    }
                }
            ArchiveDropCheck.Action.NONE -> false
        }
    }

    // Catch-up/VOD video watchdog: some archive (timeshift) segments start mid-GOP — audio plays
    // but no H.264 frame ever decodes ("non-existing PPS" → blank, no error). If we're clearly
    // playing (time advancing) yet have no video after a grace window, retry once in software
    // (which recovers at the next keyframe) and only then surface a clear error. Live is excluded:
    // it recovers on its own, and audio-only radio channels are legitimate.
    // Three stages, each measured from load.loadStartTime and each with its own recovery:
    //   Stage 1 (no FILE_LOADED after 10s) — the demuxer never opened the file, likely a malformed
    //           MP4 where avformat_find_stream_info hangs.
    //   Stage 2 (loaded, no height and no bitrate after 6s) — moov-at-end: FILE_LOADED fired but the
    //           metadata that follows it never arrived.
    //   Stage 3 (loaded, still no frame after 7s) — the demuxer finished but the decoder stalled.
    // Consecutive hard-reset guard: 3 in a row = error instead of endless destroy/recreate.
    fun startVodWatchdog() {
        val gen = loadGeneration()
        videoCheckJob = scope.launch {
            val watchdog = FilmWatchdog()
            // Check every 1s until we fire or are cancelled
            while (gen == loadGeneration()) {
                delay(1000)
                if (gen != loadGeneration() || isLiveContent()) return@launch
                val currentLoad = load()
                val currentItem = item()
                val now = android.os.SystemClock.elapsedRealtime()
                val elapsed = now - currentLoad.loadStartTime
                val tick = FilmWatchdog.Tick(
                    now = now,
                    elapsedMs = elapsed,
                    heightPx = currentLoad.currentHeightPx,
                    positionMs = position.value,
                    playing = isPlaying.value,
                    buffering = buffering.value,
                    fileLoaded = currentLoad.fileLoaded,
                    decoderHadTime = now - currentLoad.fileLoadedAt > DECODER_GRACE_AFTER_LOAD_MS,
                    // Audio Mode is exempt for the same reason as on live: `vid=no` is the app turning
                    // the picture off on purpose. mpv sets `video-codec` as soon as track selection happens.
                    noVideoTrack = audioOnly.value || currentLoad.currentVideoCodec == null,
                    // A film the panel refused as "account in use" did not hang: END_FILE already took it,
                    // and resetting mpv on top only re-opened it again and again (seen at ~10 s a strike).
                    sessionRefused = isSessionLimitRefusal(currentLoad.lastMpvError),
                    archive = currentItem.archiveThisItem,
                    triedFrozenReset = currentItem.triedFrozenReset,
                    triedOpenReset = currentItem.triedOpenReset,
                    openTimeoutMs = if (archiveHlsFallbackUrl() != null) FilmWatchdog.ARCHIVE_HLS_OPEN_TIMEOUT_MS else FilmWatchdog.OPEN_TIMEOUT_MS,
                )
                // Read off-thread: this loop runs on the main scope, and a blocking JNI read
                // per tick is exactly what the threading rule at the top of this file forbids.
                when (val step = watchdog.step(tick) { mpvStreamInfo.readProperty("video-bitrate")?.toLongOrNull()?.let { it > 0 } ?: false }) {
                    FilmWatchdog.Step.WAIT -> continue
                    FilmWatchdog.Step.PLAYING -> {
                        // Playing normally. An archive is still watched, for a provider that stops sending.
                        if (currentItem.archiveThisItem) watchArchiveStall(gen)
                        return@launch
                    }
                    FilmWatchdog.Step.FROZEN_RESET -> {
                        // Seen on the TCL with catch-up in about one open in four; the retry then plays.
                        // Nothing else watches this: every other check and the decode check wait on the
                        // same mpv core that has stopped answering.
                        currentItem.triedFrozenReset = true
                        android.util.Log.w(OwnTVPlayer.TAG, "watchdog — frozen on the first frame for ${watchdog.stillForMs}ms, silent hard-reset + retry")
                        val url = currentUrl()
                        val archive = currentItem.archiveThisItem
                        currentLoad.expectingPlayback = false
                        buffering.value = true
                        hardReset()
                        if (url != null) {
                            delay(CORE_RESET_SETTLE_MS) // let the fresh mpv core + recreated surface settle
                            // An archive restarts from its beginning — see [reload].
                            loadUrl(url, currentMetaSnapshot(), isLiveContent(), if (archive) 0L else watchdog.openedAtPos, false, archive)
                        }
                        return@launch
                    }
                    FilmWatchdog.Step.FROZEN_AGAIN -> {
                        // Frozen again after a fresh core: for an archive, the engine that waits for a keyframe.
                        if (currentItem.archiveThisItem && fallbackToExoVod(PlaybackFailure.MpvOpenDecode, true)) {
                            android.util.Log.w(OwnTVPlayer.TAG, "watchdog — archive froze twice on mpv, handing to ExoPlayer")
                        }
                        return@launch
                    }
                    FilmWatchdog.Step.NO_VIDEO_TRACK -> {
                        // An audio-only VOD (a radio station filed under Movies, a music-only MP4).
                        android.util.Log.d(OwnTVPlayer.TAG, "watchdog — item has no video track and audio is playing; standing down")
                        // Tell the UI, so the black screen carries an explanation instead of looking broken.
                        // Audio Mode is the user's own doing and already has its own presentation.
                        if (!audioOnly.value) audioOnlyMedia.value = true
                        return@launch
                    }
                    FilmWatchdog.Step.SESSION_REFUSED -> return@launch
                    FilmWatchdog.Step.OPEN_RESET, FilmWatchdog.Step.OPEN_AGAIN -> if (archiveHlsFallbackUrl() != null) {
                        // A catch-up asked for as HLS that has not opened even in its longer allowance: the
                        // same address again, or on ExoPlayer, waits on the same slow playlist. Ask for the
                        // programme as MPEG-TS instead. mpv may be blocked in that read, so it is rebuilt.
                        val tsInstead = archiveHlsFallbackUrl()!!
                        currentItem.triedAltFormat = true
                        android.util.Log.w(OwnTVPlayer.TAG, "watchdog T_OPEN — catch-up as HLS did not open in ${elapsed}ms, asking for MPEG-TS")
                        currentLoad.expectingPlayback = false
                        buffering.value = true
                        hardReset()
                        delay(CORE_RESET_SETTLE_MS)
                        loadUrl(tsInstead, currentMetaSnapshot(), isLiveContent(), 0L, false, true)
                        return@launch
                    } else if (step == FilmWatchdog.Step.OPEN_RESET) {
                        // Stage 1: demuxer hung during probe — stuck, not just slow.
                        // First strike: reset silently and reload the same item once. The common
                        // trigger is auto-play advancing while the provider still holds the finished
                        // episode's connection slot — destroying mpv aborts the stuck request and the
                        // retry then opens cleanly. Only a second hang shows the error.
                        currentItem.triedOpenReset = true
                        android.util.Log.w(OwnTVPlayer.TAG, "watchdog T_OPEN — no FILE_LOADED after ${elapsed}ms, silent hard-reset + retry")
                        val url = currentUrl()
                        val seekMs = currentLoad.pendingSeekMs
                        val archive = currentItem.archiveThisItem
                        currentLoad.expectingPlayback = false
                        buffering.value = true
                        hardReset()
                        if (url != null) {
                            delay(CORE_RESET_SETTLE_MS) // let the fresh mpv core + recreated surface settle
                            loadUrl(url, currentMetaSnapshot(), isLiveContent(), seekMs, false, archive)
                        }
                        return@launch
                    } else {
                        // The archive ladder's missing rung. The decode-failure branch below already
                        // hands a failing archive to ExoPlayer, but a demuxer that never opens at all only
                        // ever hard-reset mpv, three times, and then showed an error: an archive mpv simply
                        // cannot open never reached the engine that might have played it. Measured on a
                        // real panel, a healthy archive opens in 1.5–2.1 s, so ten seconds without
                        // FILE_LOADED is not slowness, it is a dead end.
                        //
                        // `mpvStuck = true` because that is exactly the situation: the core may be blocked
                        // in an HTTP read the panel is never going to answer, and a one-connection provider
                        // would refuse ExoPlayer's open while mpv still holds the slot.
                        if (currentItem.archiveThisItem && fallbackToExoVod(PlaybackFailure.MpvOpenDecode, true)) {
                            android.util.Log.w(OwnTVPlayer.TAG, "watchdog T_OPEN — archive never opened on mpv after ${elapsed}ms, handing to ExoPlayer")
                            return@launch
                        }
                        android.util.Log.w(OwnTVPlayer.TAG, "watchdog T_OPEN — no FILE_LOADED after ${elapsed}ms, HARD-RESETTING mpv")
                        triggerHardReset()
                        return@launch
                    }
                    FilmWatchdog.Step.LOADED_NO_METADATA -> {
                        // Stage 2: moov-at-end detection — FILE_LOADED fired but metadata is missing.
                        // video-bitrate=null means the demuxer can't parse container headers (moov atom
                        // is at end of file + server doesn't support Range requests). This will never fix
                        // itself by retrying.
                        // "Loaded but no height and no bitrate" is ALSO what a failed video DECODER looks
                        // like (MediaCodec err 0xfffffff4 / 0x80001000). Blaming the file there is wrong —
                        // and it dead-ends, while the same screen shows the codec error contradicting it.
                        // So classify first: a decoder signature goes down the decode ladder instead.
                        val decoderErr = currentLoad.lastMpvError ?: diagnostics.recentError()
                        if (looksLikeDecoderFailure(decoderErr) || hardwareCannotDecodeCurrent()) {
                            videoCheckJob?.cancel()
                            if (tryArchiveSoftwareRescue("watchdog: archive decoder failed ('$decoderErr')")) return@launch
                            if (tryDecodeRescue("watchdog MOOV-AT-END but decoder failed ('$decoderErr')")) return@launch
                            android.util.Log.w(OwnTVPlayer.TAG, "decoder failure with no rescue rung left — surfacing decode error")
                            currentLoad.expectingPlayback = false; buffering.value = false
                            if (!isLiveContent() && fallbackToExoVod(PlaybackFailure.MpvOpenDecode, false)) return@launch
                            error.value = vodErrorMessage(decodeFailureMessage(decoderErr))
                            errorInfo.value = ErrorInfo(decoderErr?.let { PlayerErrors.reasonFor(it) }, mediaSpec(), decoderErr)
                            return@launch
                        }
                        // An archive gets the software rescue even with no decoder text to go on: the
                        // hardware failure this catches is SILENT (the decoder accepts the format, audio
                        // plays, no frame ever arrives), and "not formatted for streaming" would be a
                        // dead end for a stream that plays fine one rung down.
                        if (tryArchiveSoftwareRescue("watchdog: archive loaded but produced no video")) {
                            videoCheckJob?.cancel()
                            return@launch
                        }
                        // A catch-up archive is MPEG-TS, never an MP4 missing its fast-start index:
                        // still no picture after the software rescue means mpv can't decode it, so hand it
                        // to ExoPlayer like the other archive rungs, and say "decode" if that is spent too.
                        if (currentItem.archiveThisItem) {
                            videoCheckJob?.cancel()
                            val raw = currentLoad.lastMpvError ?: diagnostics.recentError()
                            android.util.Log.w(OwnTVPlayer.TAG, "watchdog — archive loaded but never produced a picture ('$raw')")
                            currentLoad.expectingPlayback = false; buffering.value = false
                            if (fallbackToExoVod(PlaybackFailure.MpvOpenDecode, false)) return@launch
                            error.value = vodErrorMessage(decodeFailureMessage(raw))
                            errorInfo.value = ErrorInfo(raw?.let { PlayerErrors.reasonFor(it) }, mediaSpec(), raw)
                            return@launch
                        }
                        android.util.Log.w(OwnTVPlayer.TAG, "watchdog MOOV-AT-END — FILE_LOADED but no bitrate/height after ${elapsed}ms, aborting (server lacks Range support)")
                        error.value = vodErrorMessage(PlaybackFailure.NotStreaming)
                        currentLoad.expectingPlayback = false; buffering.value = false
                        videoCheckJob?.cancel()
                        return@launch
                    }
                    FilmWatchdog.Step.NO_FRAME -> {
                        // Stage 3: demuxer finished but no video frame — decoder stalled. For a catch-up
                        // archive that is the mid-GOP signature, and a hard reset only reproduces it:
                        // reopen in software instead (and teach the panel).
                        if (tryArchiveSoftwareRescue("watchdog T_DECODE — archive produced no frame after ${elapsed}ms")) return@launch
                        android.util.Log.w(OwnTVPlayer.TAG, "watchdog T_DECODE — FILE_LOADED but no frame after ${elapsed}ms, HARD-RESETTING mpv")
                        triggerHardReset()
                        return@launch
                    }
                }
            }
        }
    }

    // Live silent-freeze watchdog. A live feed can wedge with the socket still open: mpv keeps
    // pause=false / paused-for-cache=false and emits no END_FILE, but time-pos stops advancing — a
    // frozen channel with no spinner, no retry, no error. paused-for-cache (the buffering spinner) and
    // END_FILE (the reconnect path) only cover the cases mpv actually signals; this covers the silent
    // one. Mirrors the ExoPlayer live engine's progress watchdog so both backends behave the same.
    fun startLiveStallWatchdog() {
        val gen = loadGeneration()
        liveStallJob = scope.launch {
            var lastPos = -1L
            var stalls = 0
            var lastCacheSecs = -1.0
            // Audio-plays-no-video watchdog: position (audio clock) keeps advancing so the freeze
            // check above never trips, yet mpv selected a video track (load.currentVideoCodec != null,
            // set as soon as track selection happens) and never decoded a single frame
            // (load.currentHeightPx stays 0). Legitimate audio-only radio channels have no video track
            // at all, so they never enter this branch. Reuses the same bounded reconnect budget/UX
            // as the freeze watchdog above.
            var noVideoStalls = 0
            val health = LiveHealthClock()
            while (gen == loadGeneration()) {
                delay(liveStallPollMs)
                if (gen != loadGeneration() || !isLiveContent()) return@launch
                val currentLoad = load()
                val currentItem = item()
                if (currentLoad.expectingPlayback) {
                    val openingMs = android.os.SystemClock.elapsedRealtime() - currentLoad.loadStartTime
                    if (openingMs >= LIVE_OPEN_TIMEOUT_MS) {
                        // Only bound the silent hang here. The `.ts`↔`.m3u8` switch belongs to the
                        // END_FILE ladder, which already owns `item.triedAltFormat`; flipping the format
                        // here too made the two paths take turns and doubled the requests a refusing
                        // panel saw.
                        LiveDiagnosticsLog.event("mpv live open timed out after ${openingMs}ms — surfacing error")
                        showLiveOpenFailure()
                        mpvAsync { stopWithStopClassification("live open timeout") }
                        return@launch
                    }
                    continue
                }
                // Only a genuinely-playing mpv live stream can "freeze". Skip while still opening
                // (load.expectingPlayback), while an error is shown, or while paused/handed-off to ExoPlayer.
                if (exoActive() || currentLoad.expectingPlayback || error.value != null || !isPlaying.value) {
                    stalls = 0; lastPos = -1L; noVideoStalls = 0; lastCacheSecs = -1.0
                    health.reset()
                    continue
                }
                // mpv refilling its cache (paused-for-cache; "Pre-buffer 10 s" needs ≥ 10 s of
                // wall-clock on a real-time feed, as long as this watchdog's limit) holds the position still
                // while the stream is alive. A growing cache is that proof; a dead socket grows nothing and
                // still trips. Not progress for the reconnect budget — playback is not holding yet.
                // Exact, not the whole seconds the HUD gets: a slow line that is still refilling may add
                // less than a second per poll, and must not read as a dead one.
                // A read that did not come back says nothing: counted as 0 s, it made the next real
                // value look like a growing cache.
                val cacheSecs = mpvStreamInfo.readProperty("demuxer-cache-duration")?.toDoubleOrNull()
                val refilling = cacheSecs != null && mpvPausedForCache && lastCacheSecs >= 0 && cacheSecs > lastCacheSecs
                if (cacheSecs != null) lastCacheSecs = cacheSecs
                if (refilling) {
                    stalls = 0
                    health.reset()
                    continue
                }
                val pos = position.value
                if (pos > 0 && pos == lastPos) {
                    // No progress since the last poll.
                    health.reset()
                    if (++stalls < liveStallLimit) continue
                    val frozenMs = liveStallLimit * liveStallPollMs
                    if (!connectivity.isOnlineNow()) {
                        // Offline: keep the spinner up and wait for the network rather than burning the
                        // reconnect budget on a dead connection (it resumes once connectivity returns).
                        android.util.Log.w(OwnTVPlayer.TAG, "live stall (mpv, Live) — frozen ~${frozenMs}ms but offline; showing spinner, waiting for network")
                        buffering.value = true
                        stalls = 0
                        continue
                    }
                    if (currentItem.liveStallReconnects < MAX_LIVE_RECONNECTS) {
                        currentItem.liveStallReconnects++
                        android.util.Log.w(OwnTVPlayer.TAG, "live stall (mpv, Live) — no progress for ~${frozenMs}ms, reconnect attempt ${currentItem.liveStallReconnects}/$MAX_LIVE_RECONNECTS")
                        buffering.value = true // spinner while we re-fetch the live edge
                        // Re-fetch in place, preserving the decoder retry budget; reloadLive bumps the
                        // generation, ending this loop, and starts a fresh watchdog for the new load.
                        val stalledUrl = currentUrl() ?: return@launch
                        // A channel that opens and then repeatedly dies mid-stream is the OTHER shape of
                        // the strict-demuxer problem (the END_FILE ladder only sees the ones that never
                        // start). Halfway through the reconnect budget, stop re-fetching the same way and
                        // reopen with error tolerance — reconnecting identically has already failed twice.
                        if (currentItem.liveStallReconnects >= TOLERANT_DEMUX_AFTER_RECONNECTS) {
                            noteNeedsTolerantDemux(stalledUrl, "live stall after ${currentItem.liveStallReconnects} reconnects")
                        }
                        reloadLive(stalledUrl, false)
                        return@launch
                    } else {
                        android.util.Log.w(OwnTVPlayer.TAG, "live stall (mpv, Live) — reconnect budget exhausted after $MAX_LIVE_RECONNECTS attempts, surfacing error")
                        buffering.value = false
                        error.value = PlaybackFailure.LostConnection
                        return@launch
                    }
                } else {
                    // Progress (or not yet started) → healthy on the position check. Clear the stall
                    // count now; the reconnect budget only once playback has held for
                    // LivePreviewEngine.HEALTHY_MS, so a channel that dies seconds after every
                    // reconnect still runs out of attempts.
                    stalls = 0
                    if (currentItem.liveStallReconnects > 0 && health.onProgress(android.os.SystemClock.elapsedRealtime())) {
                        android.util.Log.i(OwnTVPlayer.TAG, "live playback healthy (mpv, Live) after reconnect — budget reset")
                        currentItem.liveStallReconnects = 0
                    }
                    lastPos = pos
                    // Audio is advancing, but a video track was selected and still hasn't produced a
                    // single decoded frame — the "audio plays, no picture" case position-only checks
                    // above can't see. Audio Mode is exempt: `vid=no` is the app deliberately turning
                    // the picture off, and reporting "no video frame" for it would reconnect a healthy
                    // channel and eventually show a decode error over working audio.
                    if (!audioOnly.value && currentLoad.currentVideoCodec != null && currentLoad.currentHeightPx == 0) {
                        if (++noVideoStalls < liveStallLimit) continue
                        val elapsedMs = liveStallLimit * liveStallPollMs
                        LiveDiagnosticsLog.event("no-video (mpv, Live) — audio progressing but no video frame after ~${elapsedMs}ms")
                        if (currentItem.liveStallReconnects < MAX_LIVE_RECONNECTS) {
                            currentItem.liveStallReconnects++
                            noVideoStalls = 0
                            android.util.Log.w(OwnTVPlayer.TAG, "no-video (mpv, Live) — reconnect attempt ${currentItem.liveStallReconnects}/$MAX_LIVE_RECONNECTS")
                            buffering.value = true
                            val stalledUrl = currentUrl() ?: return@launch
                            reloadLive(stalledUrl, false)
                            return@launch
                        } else {
                            android.util.Log.w(OwnTVPlayer.TAG, "no-video (mpv, Live) — reconnect budget exhausted, surfacing error")
                            buffering.value = false
                            error.value = PlaybackFailure.AudioNoVideo
                            return@launch
                        }
                    } else {
                        noVideoStalls = 0
                    }
                }
            }
        }
    }
}
