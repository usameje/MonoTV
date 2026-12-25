package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.download.RemoteFileRelay
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.MpvFailurePolicy.MAX_PENDING_STOP_CREDITS
import tv.own.owntv.player.MpvFailurePolicy.streamLavfOptionsFor
import tv.own.owntv.player.MpvTimings.MPV_RELEASE_TIMEOUT_MS
import tv.own.owntv.player.MpvTimings.PLAYBACK_WAKE_LOCK_BACKSTOP_MS
import tv.own.owntv.player.MpvTimings.SURFACE_DETACH_WAIT_MS

internal class MpvCoreSession(
    private val context: Context,
    private val settings: SettingsRepository,
    private val diagnostics: PlayerDiagnostics,
    private val proxyHolder: tv.own.owntv.core.network.ProxyConfigHolder,
    private val scope: CoroutineScope,
    private val localFiles: LocalFileSession,
    private val directRender: MutableStateFlow<Boolean>,
    private val settingsBinder: () -> MpvSettingsBinder,
    private val errorFlow: () -> MutableStateFlow<PlaybackFailure?>,
    private val errorInfo: () -> MutableStateFlow<ErrorInfo?>,
    private val load: () -> LoadState,
    private val loadGeneration: () -> Int,
    private val bumpLoadGeneration: () -> Unit,
    private val isLiveContent: () -> Boolean,
    private val exoActive: () -> Boolean,
    private val surfaceAttached: () -> Boolean,
    private val setSurfaceAttached: (Boolean) -> Unit,
    private val attachedSurface: () -> Surface?,
    private val clearPendingUrl: () -> Unit,
    private val setIsPlaying: (Boolean) -> Unit,
    private val bumpSurfaceResetToken: () -> Unit,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val effectiveUserAgent: (String) -> String,
    private val currentHeaders: () -> Map<String, String>,
    private val mediaSpec: () -> MediaSpec?,
    private val onMain: (() -> Unit) -> Unit,
    private val onEndFile: (Int) -> Unit,
    private val onStop: () -> Unit,
    private val eventObserver: () -> MPVLib.EventObserver,
    private val logObserver: () -> MPVLib.LogObserver,
) {
    @Volatile var mpv: MpvCore? = null
        private set
    var initialized = false
        private set

    /** Builds each mpv core, the first and every one after a hard reset. A unit test replaces it. */
    internal var mpvFactory: (Context) -> MpvCore? = LibMpvCore::create

    /**
     * The parts of [ensureInit] that belong to the player object rather than to an mpv core: the
     * logcat diagnostics tail and the `_error` → `_errorInfo` collector. A hard reset destroys the
     * core and clears [initialized] so the core is rebuilt, but these must run exactly once —
     * re-launching the collector left the old one alive, so after N resets a single error wrote N
     * entries into the Settings playback error log and pushed the real history out of its slots
     * ([PlaybackErrorLog] keeps a fixed number of the newest entries).
     */
    private var oneTimeInitDone = false

    /** Whether the mpv core itself holds the attached surface. `surfaceAttached` says a surface exists; the
     *  engine handovers detach mpv from it on the worker and leave that true, so a later mpv load set a
     *  video output on a core with no surface ("Missing surface pointer"). */
    @Volatile var mpvHasSurface = false

    /** Bumped by every surface attach and detach, so a queued attach for a surface that has since gone is
     *  skipped instead of handing mpv a dead surface (and holding up the detach behind it). */
    @Volatile private var surfaceGeneration = 0

    var playerBudget: PlayerBudget? = null

    /** `lowSpec` is the same test [PlayerBudget] uses. */
    val lowSpecDevice: Boolean get() = playerBudget?.lowSpec == true

    @Volatile var cacheTrimmed = false
        private set

    /**
     * All mpv commands/property writes run on this single worker thread, never on the UI thread.
     * libmpv calls are synchronous and can block for seconds while the core is stuck in a stalling
     * network read (flaky live streams) — issuing them from the main thread caused ANRs ("Input
     * dispatching timed out"). A single thread keeps the original call order.
     */
    val mpvExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mpv-cmd").apply { isDaemon = true }
    }

    // App-issued loadfile/stop commands can leave a cleanup END_FILE behind. Track those separately
    // so mpv's event thread can classify them as STOP instead of startup failure or reconnect.
    internal val pendingStopEndFiles = PendingStopCredits(MAX_PENDING_STOP_CREDITS)
    val mpvHasActiveFile = AtomicBoolean(false)

    val entryLock = Any()
    var activeEntry = 0L
    var entryGeneration = -1

    private val releases = AtomicInteger(0)

    /** `stop` was asked for a stream and mpv has not carried it out yet, so the connection may still be open. */
    val releasing: Boolean get() = releases.get() > 0

    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    /** Runs behind the stop just queued on mpv's one thread. */
    fun noteRelease() {
        releases.incrementAndGet()
        runCatching { mpvExecutor.execute { releases.decrementAndGet() } }.onFailure { releases.decrementAndGet() }
    }

    fun bumpSurfaceGeneration(): Int = ++surfaceGeneration

    fun mpvAsync(block: MpvCore.() -> Unit) {
        val m = mpv ?: return
        mpvExecutor.execute {
            if (mpv !== m) return@execute
            runCatching { m.block() }.onFailure { android.util.Log.w(OwnTVPlayer.TAG, "mpv call failed: $it") }
        }
    }

    fun markActiveFile(active: Boolean) {
        mpvHasActiveFile.set(active)
    }

    private fun MpvCore.incrementPendingStopCounter(reason: String): Boolean {
        if (!mpvHasActiveFile.get()) return false
        if (pendingStopEndFiles.credit() == MAX_PENDING_STOP_CREDITS) {
            android.util.Log.w(OwnTVPlayer.TAG, "pendingStopEndFiles at cap $MAX_PENDING_STOP_CREDITS ($reason)")
        }
        return true
    }

    private fun MpvCore.rollbackPendingStopCounter(reason: String) {
        pendingStopEndFiles.rollback()
    }

    fun MpvCore.loadfileWithStopClassification(url: String, reason: String, generation: Int) = synchronized(entryLock) {
        val counted = incrementPendingStopCounter(reason)
        try {
            // A document has no path for mpv to open, so it is handed an already-open descriptor
            // instead. Everything else passes through untouched.
            val playable = localFiles.playableUrl(url)
            // Files attaches its matching subtitles explicitly so both engines use the same tracks.
            val status = if (currentMetaSnapshot().localFile != null) {
                command(arrayOf("loadfile", playable, "replace", "-1", "sub-auto=no"))
            } else {
                command(arrayOf("loadfile", playable))
            }
            check(status > 0) { status }
            activeEntry = status
            entryGeneration = generation
            markActiveFile(true)
        } catch (t: Throwable) {
            if (counted) rollbackPendingStopCounter(reason)
            throw t
        }
    }

    fun MpvCore.stopWithStopClassification(reason: String) {
        val counted = incrementPendingStopCounter(reason)
        try {
            check(command(arrayOf("stop")) >= 0)
            markActiveFile(false)
        } catch (t: Throwable) {
            if (counted) rollbackPendingStopCounter(reason)
            throw t
        }
    }

    fun consumePendingStopEndFile(): Boolean = pendingStopEndFiles.consume()

    /** [audioItem]: the item about to load is audio, which may start the core before any surface exists. */
    fun ensureInit(audioItem: Boolean = currentMetaSnapshot().isAudioItem) {
        if (initialized) return
        val budget = PlayerBudget.of(context)
        playerBudget = budget
        android.util.Log.i(OwnTVPlayer.TAG, "PlayerBudget: $budget")
        val binder = settingsBinder()
        val subtitleFontsDir = binder.prepareSubtitleFontsDir()
        mpv = mpvFactory(context)?.apply {
            with(binder) { applyInitOptions(budget, audioItem, subtitleFontsDir) }
            init()
            // Read back what mpv actually accepted — setOptionString failures are silent, and this
            // line also identifies the running build in logcat captures.
            directRender.value = binder.useDirect()
            android.util.Log.i(
                OwnTVPlayer.TAG,
                "mpv ready: ${getPropertyString("mpv-version")} ffmpeg=${getPropertyString("ffmpeg-version")} " +
                    "af=${getPropertyString("af").orEmpty().ifEmpty { "none" }} " +
                    "lowSpec=${budget.lowSpec} direct=${binder.useDirect()} hwdec=${getPropertyString("hwdec")} " +
                    "fbo=${getPropertyString("fbo-format")} cache=${getPropertyString("demuxer-max-bytes")} " +
                    "audioFormat=${getPropertyString("audio-format")}",
            )
            observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            observeProperty("width", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            observeProperty("height", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            // The display size, for Fit's shape: width/height are the stored frame, which on an
            // anamorphic stream is narrower than the picture it carries.
            observeProperty("dwidth", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            observeProperty("dheight", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            observeProperty("speed", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            observeProperty("container-fps", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            // Whole seconds: as a double it fired on every packet the demuxer took in, each event a JNI
            // crossing and a StateFlow update the HUD collects. The ghost needs no finer step; the stall
            // watchdog reads the exact value itself.
            observeProperty("demuxer-cache-duration", MPVLib.MpvFormat.MPV_FORMAT_INT64) // buffer ghost
            // Decode watchdog input: which decoder is actually active ("mediacodec[-copy]" or "no").
            observeProperty("hwdec-current", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            observeProperty("video-codec", MPVLib.MpvFormat.MPV_FORMAT_STRING) // for the error screen spec line
            // Current subtitle line for the app-drawn overlay (direct mode); fires only on change.
            observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            addObserver(eventObserver())
            addLogObserver(logObserver()) // capture mpv's error output for the on-screen "err: …" detail line
        }
        // Everything below is per-player, not per-mpv-core: run it on the first init only, never again
        // on the re-init that follows a hard reset (see [oneTimeInitDone]).
        if (!oneTimeInitDone) {
            oneTimeInitDone = true
            diagnostics.start() // tail logcat for MediaCodec/AudioTrack errors mpv can't surface
            // When a friendly error is surfaced, expose the real reason beneath it — prefer a system codec/audio
            // error (e.g. MediaCodec 0x80001000) from this stream, else mpv's own last log line.
            scope.launch {
                errorFlow().collect {
                    errorInfo().value = if (it != null) {
                        val raw = diagnostics.recentError() ?: load().lastMpvError
                        val info = ErrorInfo(reason = raw?.let(PlayerErrors::reasonFor), spec = mediaSpec(), raw = raw)
                        // Persist for More → "Error log" (users can't pull logcat after the fact). The TV's failure
                        // card shows none of it, so the log also says which failure it was.
                        PlaybackErrorLog.log(context, if (exoActive()) "exoplayer" else "mpv", isLiveContent(), info.copy(raw = PlaybackErrorLog.errorText(it, raw)))
                        info
                    } else null
                }
            }
        }
        initialized = mpv != null
        // A settings value that arrived while this core was being built (see mpvAudioFilter).
        if (initialized) binder.applyMpvAudioFilter()
    }

    fun startLoad(url: String) {
        clearPendingUrl()
        val gen = loadGeneration()
        mpvAsync {
            // Superseded by a newer load or a stop while waiting in the queue? Skip the dead load —
            // this keeps fast preview-scrolling from grinding through every channel it passed.
            if (gen != loadGeneration()) return@mpvAsync
            // SAFETY: restore the video output before every loadfile. A previous playback's stop/EOF can
            // leave vo="null" (detachSurface, or the end-file handler), and if we loadfile without
            // restoring it, mpv opens audio-only with a blank screen — and EVERY subsequent load inherits
            // the broken state (a single failed episode poisons all later playback until app restart).
            // This is the "played before, now nothing plays" regression: once the VO goes null it stays null.
            val binder = settingsBinder()
            if (surfaceAttached()) {
                // An engine handover detached mpv from the surface and nothing gave it back: give it back
                // now, or the video output below opens on no surface and the load plays audio only.
                val surface = attachedSurface()
                if (!mpvHasSurface && surface != null && !exoActive()) {
                    android.util.Log.w(OwnTVPlayer.TAG, "startLoad: mpv had no surface — re-attaching")
                    runCatching { this.attachSurface(surface) }.onSuccess { mpvHasSurface = true }
                    setOptionString("force-window", "yes")
                }
                setPropertyString("vo", binder.targetVo())
                directRender.value = binder.useDirect()
            }
            with(binder) { applyProbeProfile(url) } // trim the demuxer probe for live (faster zap); full probe for VOD
            // Apply the effective User-Agent for this stream. Per-load so a fallback-UA retry or a
            // newly-configured source UA takes effect without restarting the player. With no user
            // setting, a panel already caught refusing the default identity starts on the fallback one,
            // so only the channel that discovered the block ever pays for the retry.
            setPropertyString("user-agent", effectiveUserAgent(url))
            // Per-channel headers. Always written, so a channel that carries none clears whatever
            // the previous item set — mpv keeps the property across loads otherwise.
            setPropertyString("http-header-fields", StreamHeaders.toMpvHeaderFields(currentHeaders()))
            // reconnect_streamed helps one long-lived raw-TS response, but breaks HLS: EOF is the
            // normal end of a manifest response, so FFmpeg reconnects the same tiny playlist forever.
            setPropertyString(
                "stream-lavf-o",
                streamLavfOptionsFor(url, isLiveContent(), LiveStreamQuirks.isHlsUrl(url) && isLiveContent()),
            )
            // Global proxy (Approach 1): route mpv's own FFmpeg networking through the configured HTTP
            // proxy, or clear it when disabled. Applied per-load so toggling the setting takes effect on
            // the next stream. The URL may embed proxy credentials — it is NEVER logged here.
            // Never for the app's own timeshift server on loopback, which no proxy can reach.
            setPropertyString(
                "http-proxy",
                if (TimeshiftServer.isLocal(url) || RemoteFileRelay.isRemote(url)) "" else proxyHolder.mpvProxyUrl() ?: "",
            )
            // A resumed film opens at its position in one step — see [MpvLoadCommand]. Set on every load,
            // so nothing else inherits it; read back, so a value mpv did not take falls back to the seek.
            val startMs = if (isLiveContent()) 0L else load().pendingSeekMs
            setPropertyString("start", MpvLoadCommand.startOption(startMs))
            load().openedAtStart = startMs > 0 && getPropertyString("start").let { it != null && it != "none" }
            val verify = binder.playbackSettings.value?.verifyMpvCertificates
                ?: kotlinx.coroutines.runBlocking { PlaybackSettings.await(settings).verifyMpvCertificates }
            val configured = runCatching {
                if (verify) check(setOptionString("tls-ca-file", MpvCertificates.file(context).absolutePath) >= 0)
                check(setOptionString("tls-verify", if (verify) "yes" else "no") >= 0)
            }.isSuccess
            if (gen != loadGeneration() || mpv !== this) return@mpvAsync
            if (!configured) {
                onMain { if (gen == loadGeneration()) onEndFile(gen) }
                return@mpvAsync
            }
            loadfileWithStopClassification(url, "replacement loadfile", gen)
            setPropertyBoolean("pause", false)
        }
        // mpv only fires the "pause" observer on a *change*; at startup pause is already false, so the
        // observer never fires and nothing would move this off its initial value. Seed it here —
        // otherwise the HUD sits on a stale paused state while the stream is actually running.
        setIsPlaying(true)
    }

    /**
     * `stop`, then wait until mpv has really finished tearing the stream down.
     *
     * `stop` only *queues* the stop on mpv's single-threaded executor, so a caller that starts another
     * engine straight afterwards races FFmpeg's socket. Queueing a barrier behind the stop and waiting
     * for it is exact: when the barrier runs, mpv has returned from the stop command. That matters on
     * panels that allow one session per account ([LiveStreamQuirks.isSingleSession]) — there the second
     * engine is refused outright while the first is still connected.
     *
     * Bounded: a wedged mpv core must not freeze an engine switch. Returns false if the wait timed out.
     */
    suspend fun stopAndAwaitRelease(timeoutMs: Long = MPV_RELEASE_TIMEOUT_MS): Boolean {
        onStop()
        if (!initialized) return true
        val stopped = CountDownLatch(1)
        val queued = runCatching { mpvExecutor.execute { stopped.countDown() } }.isSuccess
        if (!queued) return true // executor gone: nothing is holding a stream either
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val released = withContext(Dispatchers.IO) { stopped.await(timeoutMs, TimeUnit.MILLISECONDS) }
        // Beside the END_FILE line's own timestamp, this shows whether the provider's connection can
        // outlive the stop command on a one-session panel.
        android.util.Log.i(OwnTVPlayer.TAG, "release wait done in ${android.os.SystemClock.elapsedRealtime() - startedAt}ms released=$released")
        return released
    }

    private fun retireCore(old: MpvCore) {
        old.requestShutdown()
        mpvExecutor.execute {
            old.destroy()
            old.removeObserver(eventObserver())
            old.removeLogObserver(logObserver())
        }
    }

    fun hardReset() {
        val oldMpv = mpv
        mpv = null
        initialized = false
        setSurfaceAttached(false)
        mpvHasSurface = false
        bumpLoadGeneration()
        clearPendingUrl()
        // The core about to be destroyed owes these END_FILEs; the fresh one must not inherit them, or
        // its first genuine failure would be misclassified as our own cleanup.
        pendingStopEndFiles.reset()
        markActiveFile(false)
        oldMpv?.let(::retireCore)
        // Force the UI to recreate the SurfaceView, so the fresh mpv instance gets a clean decoder binding
        // (the old MediaCodec was left dirty by the abort — a back-to-back 4K load on the same Surface
        // would throw Realtek 0x80001000).
        bumpSurfaceResetToken()
    }

    /**
     * The OS signaled serious memory pressure while we're alive: yield before the kernel takes.
     * Shrinks the demuxer cache live (it prunes already-buffered data too). The shrink lasts until the
     * next load, which puts the device budget back ([restoreTrimmedCache]) — it used to stay for the
     * rest of the session, so one Home press left every later stream on a fraction of its cache.
     * Called through [PlaybackEngines.onTrimMemory], which decides which levels count.
     */
    fun onTrimMemory() {
        if (!initialized) return
        cacheTrimmed = true
        mpvAsync {
            setPropertyString("demuxer-max-bytes", PlayerBudget.TRIM_DEMUXER_BYTES)
            setPropertyString("demuxer-max-back-bytes", "8MiB")
        }
    }

    /**
     * One re-size of a film's mpv cache from the bitrate mpv itself measured, [SmartBuffer.REFINE_AFTER_SECS]
     * after the file opened — the load-time cap had to assume the tier's bitrate. Only with a chosen Film
     * buffer (Auto keeps the tier's cap), never for live, and never once a low-memory trim has landed.
     * Called from time-pos events, so it is cheap until the moment it acts, and acts once per load.
     */
    fun maybeRefineFilmCache() {
        val l = load()
        if (l.filmCacheRefined || !l.fileLoaded || isLiveContent() || cacheTrimmed) return
        val userSecs = settingsBinder().playbackSettings.value?.vodBufferSecs ?: 0
        if (userSecs <= 0) { l.filmCacheRefined = true; return }
        if (android.os.SystemClock.elapsedRealtime() - l.fileLoadedAt < SmartBuffer.REFINE_AFTER_SECS * 1000) return
        l.filmCacheRefined = true
        val budget = playerBudget ?: return
        mpvAsync {
            // Re-checked on mpv's executor: a new load or a trim may have been queued since.
            if (load() !== l || cacheTrimmed) return@mpvAsync
            val video = getPropertyString("video-bitrate")?.toLongOrNull()?.takeIf { it > 0 } ?: 0L
            val audio = getPropertyString("audio-bitrate")?.toLongOrNull()?.takeIf { it > 0 } ?: 0L
            val bitrate = (video + audio).takeIf { it > 0 }
            val bytes = SmartBuffer.mpvDemuxerMaxBytes(isLive = false, userSecs, budget, bitrate, trimmed = false)
            setPropertyString("demuxer-max-bytes", bytes)
            android.util.Log.i(OwnTVPlayer.TAG, "film_buffer refined cache=$bytes bitrate=${bitrate ?: -1} buffer=${userSecs}s")
        }
    }

    /** Put the device budget back after an [onTrimMemory]; queued ahead of the load that calls it. */
    fun restoreTrimmedCache() {
        if (!cacheTrimmed) return
        cacheTrimmed = false
        val budget = playerBudget ?: return
        mpvAsync {
            setPropertyString("demuxer-max-bytes", budget.demuxerMaxBytes)
            setPropertyString("demuxer-max-back-bytes", budget.demuxerBackBytes)
        }
    }

    /** Hold (or let go of) a Wi-Fi lock and a partial wake lock — mpv's counterpart of ExoPlayer's
     *  WAKE_MODE_NETWORK, so a film with the screen off keeps its connection on a power-saving phone. */
    fun holdPlaybackLocks(hold: Boolean) {
        if (!hold) {
            wifiLock?.takeIf { it.isHeld }?.release()
            wakeLock?.takeIf { it.isHeld }?.release()
            return
        }
        val wifi = wifiLock ?: (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager)
            ?.createWifiLock(
                if (android.os.Build.VERSION.SDK_INT >= 29) android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                else @Suppress("DEPRECATION") android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "OwnTV:mpv",
            )?.apply { setReferenceCounted(false) }?.also { wifiLock = it }
        val wake = wakeLock ?: (context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)
            ?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "OwnTV:mpv")
            ?.apply { setReferenceCounted(false) }?.also { wakeLock = it }
        runCatching { wifi?.acquire() }
        // Released on pause/stop/error/handover; the timeout is only a backstop against a lost release.
        runCatching { wake?.acquire(PLAYBACK_WAKE_LOCK_BACKSTOP_MS) }
    }

    fun releaseCore() {
        val old = mpv
        mpv = null
        initialized = false
        old?.let(::retireCore)
        mpvExecutor.shutdown()
    }

    fun reattachMpvSurface(surface: Surface) {
        val binder = settingsBinder()
        mpvAsync {
            runCatching { this.attachSurface(surface) }.onSuccess { mpvHasSurface = true } // mpv's attachSurface (the receiver)
            setOptionString("force-window", "yes")
            setPropertyString("vo", binder.targetVo())
        }
        directRender.value = binder.useDirect()
    }

    fun attachSurface(surface: Surface, gen: Int, pendingLoad: Boolean) {
        // On the worker: taking a new surface re-creates mpv's video output, which after a 4K item held
        // the main thread for up to 2 s. The waiting load below queues behind it, so it still opens on
        // the surface.
        mpvAsync {
            if (gen != surfaceGeneration) return@mpvAsync // detached or replaced while queued
            val t0 = android.os.SystemClock.elapsedRealtime()
            attachSurface(surface)
            mpvHasSurface = true
            setOptionString("force-window", "yes")
            setOptionString("vo", settingsBinder().targetVo())
            LiveDiagnosticsLog.event("mpv surface attached in ${android.os.SystemClock.elapsedRealtime() - t0}ms, pending load=$pendingLoad")
        }
    }

    fun setSurfaceSize(width: Int, height: Int) {
        if (initialized) mpvAsync { setPropertyString("android-surface-size", "${width}x$height") }
    }

    fun detachSurface() {
        if (!initialized) return
        val m = mpv ?: return
        // The surface dies when this returns, so mpv must have let go of it first — but on the worker, in
        // order behind any attach (the native side holds one surface at a time and must not be raced),
        // with the main thread waiting for it.
        val t0 = android.os.SystemClock.elapsedRealtime()
        val done = CountDownLatch(1)
        val queued = runCatching {
            mpvExecutor.execute {
                runCatching {
                    m.setPropertyString("vo", "null")
                    m.setOptionString("force-window", "no")
                    m.detachSurface()
                }
                mpvHasSurface = false
                done.countDown()
            }
        }.isSuccess
        val released = !queued || done.await(SURFACE_DETACH_WAIT_MS, TimeUnit.MILLISECONDS)
        LiveDiagnosticsLog.event(
            if (released) "mpv surface detached in ${android.os.SystemClock.elapsedRealtime() - t0}ms"
            else "mpv surface detach still queued after ${SURFACE_DETACH_WAIT_MS}ms — mpv core busy",
        )
    }
}
