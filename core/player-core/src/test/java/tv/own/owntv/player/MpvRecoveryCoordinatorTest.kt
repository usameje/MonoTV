package tv.own.owntv.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS
import tv.own.owntv.player.MpvTimings.EOF_GRACE_MS
import tv.own.owntv.player.MpvTimings.FALLBACK_RETRY_DELAY_MS
import tv.own.owntv.player.MpvTimings.RENDER_RECONFIG_MS

/**
 * Unit tests for [MpvRecoveryCoordinator] and [MpvDecodeRescue]:
 * - [StartFailureLadder] integration on VOD, live, and catch-up archive,
 * - hard-refusal retry cap (`HARD_REFUSAL_MAX_RETRIES = 1`) and 403/458 handling,
 * - VOD mid-stream reload budget earned back after 60 s of playback,
 * - `SleepTimer.ItemEnd` (`stopAtItemEnd`) suppressing auto-next and emitting `stoppedAtItemEnd`,
 * - archive natural end emitting `archiveEnded` (never `queueEnded`),
 * - decode rescue ladder (archive software → copy → software) & hard-reset thrash guard.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvRecoveryCoordinatorTest {
    private lateinit var app: Context
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        LiveStreamQuirks.clearForTest()
        app = RuntimeEnvironment.getApplication()
        setOnline(true)
        settings = SettingsRepository(app, LocaleStore.from(app))
    }

    private fun setOnline(online: Boolean) {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) {
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    private data class LoadCall(
        val url: String,
        val isLive: Boolean,
        val startPositionMs: Long,
        val resetRetries: Boolean,
    )

    private data class ReloadCall(
        val url: String,
        val isLive: Boolean,
        val resetRetries: Boolean,
    )

    private inner class Harness(
        val scope: TestScope,
        var isLive: Boolean = true,
        var url: String? = "http://panel.test/live/u/p/101.ts",
        var userAgent: String? = null,
        var lastHeightPx: Int = 1080,
        var glUnsupported: Boolean = false,
        var meta: MediaMeta = MediaMeta(title = "Item"),
    ) {
        val core = FakeMpvCore()
        val load = LoadState(expectingPlayback = true)
        val item = ItemState(altFormatBaseUrl = url)
        var gen = 1
        var resolvingQueue = false

        val isPlaying = MutableStateFlow(true)
        val position = MutableStateFlow(0L)
        val duration = MutableStateFlow(0L)
        val buffering = MutableStateFlow(false)
        val error = MutableStateFlow<PlaybackFailure?>(null)
        val errorInfo = MutableStateFlow<ErrorInfo?>(null)
        val playbackStarted = MutableStateFlow(false)
        val directRender = MutableStateFlow(false)
        val queueEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val archiveEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopsAtItemEnd = MutableStateFlow(false)
        val stoppedAtItemEnd = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

        val loads = mutableListOf<LoadCall>()
        val reloads = mutableListOf<ReloadCall>()
        val liveReloads = mutableListOf<Pair<String, Boolean>>()
        val exoFallbacks = mutableListOf<Pair<PlaybackFailure, Boolean>>()
        var fallbackToExoResult = false
        var hardResets = 0
        var stops = 0
        var nextCalls = 0
        var videoCheckCancels = 0
        var localSaves = 0

        val queue = PlaybackQueue(
            activeLocalFile = { null },
            currentUrl = { url },
            onLoadItem = {},
            onQueueItemChanged = {},
        )

        val binder = MpvSettingsBinder(
            context = app,
            settings = settings,
            connectivity = ConnectivityObserver(app),
            vodEngineStore = VodEngineStore(app, inert()),
            scope = scope,
            directRender = directRender,
            audioDelayMs = MutableStateFlow(0),
            seekStepMs = MutableStateFlow(10_000L),
            isInitialized = { true },
            isLiveContent = { isLive },
            surfaceAttached = { true },
            lowSpecDevice = { false },
            playerBudget = { null },
            cacheTrimmed = { false },
            item = { item },
            exoActive = { false },
            exoEngine = { null },
            setUsedTrimmedProbe = {},
            mpvAsync = { block -> core.block() },
            reloadCurrentInPlace = {},
            rebuildExoInPlace = {},
            applyMpvVideoQuality = {},
            resumeLiveOnNetworkBack = {},
        )

        val decodeRescue = MpvDecodeRescue(
            context = app,
            scope = scope,
            settingsBinder = binder,
            buffering = buffering,
            position = position,
            isLiveContent = { isLive },
            currentUrl = { url },
            loadGeneration = { gen },
            load = { load },
            item = { item },
            lastVideoHeightPx = { lastHeightPx },
            glUnsupported = { glUnsupported },
            currentMetaSnapshot = { meta },
            resolutionLabel = { h -> classifyResolution(0, h) },
            loadUrl = { u, _, live, pos, reset -> loads += LoadCall(u, live, pos, reset) },
            mpvAsync = { block -> core.block() },
        )

        val coordinator = MpvRecoveryCoordinator(
            context = app,
            scope = scope,
            connectivity = ConnectivityObserver(app),
            diagnostics = quietDiagnostics(),
            settingsBinder = binder,
            decodeRescue = decodeRescue,
            queue = queue,
            isPlaying = isPlaying,
            position = position,
            duration = duration,
            buffering = buffering,
            error = error,
            errorInfo = errorInfo,
            playbackStarted = playbackStarted,
            queueEnded = queueEnded,
            archiveEnded = archiveEnded,
            stopsAtItemEnd = stopsAtItemEnd,
            stoppedAtItemEnd = stoppedAtItemEnd,
            isLiveContent = { isLive },
            currentUrl = { url },
            currentUserAgent = { userAgent },
            setCurrentUserAgent = { userAgent = it },
            loadGeneration = { gen },
            load = { load },
            item = { item },
            isResolvingQueue = { resolvingQueue },
            currentMetaSnapshot = { meta },
            mediaSpec = { null },
            saveLocalPosition = { localSaves++ },
            scheduleEofGrace = { g, block ->
                scope.launch {
                    kotlinx.coroutines.delay(EOF_GRACE_MS)
                    if (!load.expectingPlayback || g != gen) return@launch
                    block()
                }
            },
            cancelVideoCheck = { videoCheckCancels++ },
            fallbackToExoVod = { f, stuck -> exoFallbacks += f to stuck; fallbackToExoResult },
            hardReset = { hardResets++ },
            loadUrl = { u, _, live, pos, reset -> loads += LoadCall(u, live, pos, reset) },
            reload = { u, live, reset -> reloads += ReloadCall(u, live, reset) },
            reloadLive = { u, reset -> liveReloads += u to reset },
            stop = { stops++; url = null },
            next = { nextCalls++ },
        )
    }

    @Test
    fun `live start-failure ladder walks auto-retry, alt-format, tolerant-demux, software rescue, and UA fallback`() = runTest {
        val h = Harness(this, isLive = true, url = "http://panel.test/live/u/p/101.ts")

        // Attempt 1: auto-retry 1/3 (full probe)
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + MpvFailurePolicy.backoffMs(1) + 10)
        assertEquals(1, h.item.autoRetries)
        assertTrue(h.item.forceFullProbe)
        assertEquals("http://panel.test/live/u/p/101.ts", h.loads.last().url)

        // Attempt 2 (autoRetries >= 1): switches .ts -> .m3u8 and resets autoRetries
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + FALLBACK_RETRY_DELAY_MS + 10)
        assertTrue(h.item.triedAltFormat)
        assertEquals(0, h.item.autoRetries)
        assertEquals("http://panel.test/live/u/p/101.m3u8", h.loads.last().url)

        // Exhaust auto-retries on the .m3u8 format -> tolerant demux
        h.url = "http://panel.test/live/u/p/101.m3u8"
        h.item.autoRetries = MpvFailurePolicy.maxRetries(isLive = true)
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + FALLBACK_RETRY_DELAY_MS + 10)
        assertTrue(h.item.triedTolerantDemux)
        assertTrue(h.item.tolerantDemuxThisLoad)
        assertEquals("http://panel.test/live/u/p/101.m3u8", h.loads.last().url)

        // Next failure: software rescue (non-decoder failure skips copy rung)
        h.load.expectingPlayback = true
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + RENDER_RECONFIG_MS + 10)
        assertTrue(h.item.forceSoftwareThisLoad)
        assertEquals("http://panel.test/live/u/p/101.m3u8", h.loads.last().url)

        // Software already active -> UA fallback once
        h.load.expectingPlayback = true
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + FALLBACK_RETRY_DELAY_MS + 10)
        assertTrue(h.item.triedUaFallback)
        assertTrue(h.item.uaFallbackPending)
        assertEquals(HttpClient.FALLBACK_USER_AGENT, h.userAgent)

        // Everything spent -> surfaces StreamUnavailable(triedFallbackUa = true)
        h.load.expectingPlayback = true
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + 10)
        assertEquals(PlaybackFailure.StreamUnavailable(customUserAgentHint = true), h.error.value)
        assertFalse(h.buffering.value)
    }

    @Test
    fun `hard refusal 404 caps retries at HARD_REFUSAL_MAX_RETRIES and skips tolerant demux, decode rescue, and UA retry`() = runTest {
        val h = Harness(this, isLive = true, url = "http://panel.test/live/u/p/999")
        h.load.lastMpvError = "ffmpeg: http: HTTP error 404 Not Found"

        // First failure: exactly 1 auto-retry allowed by HARD_REFUSAL_MAX_RETRIES = 1
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + MpvFailurePolicy.backoffMs(1) + 10)
        assertEquals(1, h.item.autoRetries)
        assertEquals(1, h.loads.size)

        // Second failure: no tolerant demux, no decode rescue, no UA retry — error surfaced immediately
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + FALLBACK_RETRY_DELAY_MS + RENDER_RECONFIG_MS + 10)
        assertEquals(1, h.loads.size)
        assertFalse(h.item.triedTolerantDemux)
        assertFalse(h.item.forceSoftwareThisLoad)
        assertFalse(h.item.triedUaFallback)
        assertEquals(PlaybackFailure.StreamUnavailable(customUserAgentHint = false), h.error.value)
    }

    @Test
    fun `403 account refusal skips format swap and decode rescue but retries once with fallback UA`() = runTest {
        val h = Harness(this, isLive = true, url = "http://panel.test/live/u/p/101.ts")
        h.load.lastMpvError = "ffmpeg: http: HTTP error 403 Forbidden"
        h.item.autoRetries = 1 // already spent the 1 refusal retry

        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(EOF_GRACE_MS + FALLBACK_RETRY_DELAY_MS + 10)
        assertFalse("refusedByAccount suppresses format swap", h.item.triedAltFormat)
        assertFalse(h.item.triedTolerantDemux)
        assertFalse(h.item.forceSoftwareThisLoad)
        assertTrue(h.item.triedUaFallback)
        assertEquals(HttpClient.FALLBACK_USER_AGENT, h.userAgent)
        assertEquals("http://panel.test/live/u/p/101.ts", h.loads.single().url)
    }

    @Test
    fun `VOD early END_FILE before FILE_LOADED hard-resets unless refused by 458 session limit`() = runTest {
        // Session limit (458) on VOD: no hard reset, no Exo fallback — immediate error
        val h458 = Harness(this, isLive = false, url = "http://panel.test/movie/10.mkv")
        h458.load.fileLoaded = false
        h458.load.expectingPlayback = true
        h458.load.lastMpvError = "ffmpeg: http: HTTP error 458"

        h458.coordinator.onEndFile(h458.gen)
        runCurrent()
        assertEquals(0, h458.hardResets)
        assertTrue(h458.exoFallbacks.isEmpty())
        assertEquals(PlaybackFailure.AccountInUse, h458.error.value)

        // Ordinary early END_FILE on VOD: tries Exo fallback, then hard-reset; 3rd trips thrash guard
        val h = Harness(this, isLive = false, url = "http://panel.test/movie/10.mkv")
        h.load.fileLoaded = false
        h.load.expectingPlayback = true
        h.coordinator.onEndFile(h.gen)
        assertEquals(1, h.exoFallbacks.size)
        assertTrue(h.exoFallbacks.single().second)
        assertEquals(1, h.hardResets)
        assertEquals(PlaybackFailure.FileCorrupt, h.error.value)

        h.coordinator.triggerHardReset()
        assertEquals(2, h.hardResets)
        h.coordinator.triggerHardReset()
        assertEquals("3rd consecutive hardReset aborts via thrash guard", 2, h.hardResets)
        assertEquals(1, h.videoCheckCancels)
        assertEquals(PlaybackFailure.MultipleVideos, h.error.value)
    }

    @Test
    fun `archive HLS refused early falls back to TS and path-style catchup takes timeshift php rung`() = runTest {
        // Early END_FILE on archive requested as .m3u8 -> switches to .ts without hardReset
        val hls = Harness(this, isLive = false, url = "http://panel.test/timeshift/u/p/30/2026-11-19:09-30/1.m3u8")
        hls.item.archiveThisItem = true
        hls.load.fileLoaded = false
        hls.load.expectingPlayback = true
        hls.coordinator.onEndFile(hls.gen)
        advanceTimeBy(FALLBACK_RETRY_DELAY_MS + 10)
        assertEquals(0, hls.hardResets)
        assertTrue(hls.item.triedAltFormat)
        assertEquals("http://panel.test/timeshift/u/p/30/2026-11-19:09-30/1.ts", hls.loads.single().url)

        // Archive path-style .ts failing after FILE_LOADED (expectingPlayback still true) -> timeshift.php rung
        val php = Harness(this, isLive = false, url = "http://panel.test/timeshift/u/p/30/2026-11-19:09-30/1.ts")
        php.item.archiveThisItem = true
        php.load.fileLoaded = true
        php.load.expectingPlayback = true
        php.coordinator.onEndFile(php.gen)
        advanceTimeBy(EOF_GRACE_MS + FALLBACK_RETRY_DELAY_MS + 10)
        assertTrue(php.item.triedCatchupPhpForm)
        assertTrue(php.loads.single().url.contains("streaming/timeshift.php?"))
    }

    @Test
    fun `VOD mid-stream reload budget is earned back after 60 seconds of playback`() = runTest {
        val h = Harness(this, isLive = false, url = "http://panel.test/movie/10.mkv")
        h.load.fileLoaded = true
        h.load.expectingPlayback = false
        h.duration.value = 3_600_000L

        // First mid-stream drop at 2:00 -> reloads (1/1)
        h.position.value = 120_000L
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        assertEquals(1, h.reloads.size)
        assertEquals(1, h.item.midStreamReloads)
        assertEquals(120_000L, h.item.midStreamReloadAtMs)

        // Second drop after 70 seconds of progress -> budget earned back, reloads again (1/1)
        h.position.value = 190_000L
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        assertEquals(2, h.reloads.size)
        assertEquals(1, h.item.midStreamReloads)
        assertEquals(190_000L, h.item.midStreamReloadAtMs)

        // Third drop only 10 seconds later -> budget spent, surfaces LostConnection
        h.position.value = 200_000L
        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        assertEquals(2, h.reloads.size)
        assertEquals(PlaybackFailure.LostConnection, h.error.value)
        assertFalse(h.isPlaying.value)
        assertFalse(h.buffering.value)
    }

    @Test
    fun `stopAtItemEnd suppresses auto-next and emits stoppedAtItemEnd`() = runTest {
        val h = Harness(this, isLive = false, url = "http://panel.test/ep1.mkv")
        h.queue.prepareQueue(
            items = listOf(
                PlaylistItem("http://panel.test/ep1.mkv", MediaMeta(title = "Ep 1")),
                PlaylistItem("http://panel.test/ep2.mkv", MediaMeta(title = "Ep 2")),
            ),
            startIndex = 0,
            userAgent = null,
            preserveAudioOrder = false,
        )
        h.load.fileLoaded = true
        h.load.expectingPlayback = false
        h.duration.value = 2_700_000L
        h.position.value = 2_699_000L
        h.stopsAtItemEnd.value = true

        var stoppedCount = 0
        var queueEndedCount = 0
        val job1 = launch { h.stoppedAtItemEnd.collect { stoppedCount++ } }
        val job2 = launch { h.queueEnded.collect { queueEndedCount++ } }
        runCurrent()

        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(DECODER_RELEASE_MS + 100)

        assertFalse(h.stopsAtItemEnd.value)
        assertEquals(1, stoppedCount)
        assertEquals(0, h.nextCalls)
        assertEquals(0, queueEndedCount)
        job1.cancel(); job2.cancel()
    }

    @Test
    fun `archive natural end emits archiveEnded and never queueEnded`() = runTest {
        val h = Harness(this, isLive = false, url = "http://panel.test/timeshift/u/p/30/2026-11-19:09-30/1.ts")
        h.item.archiveThisItem = true
        h.load.fileLoaded = true
        h.load.expectingPlayback = false
        h.duration.value = 1_800_000L
        h.position.value = 1_799_000L

        var archiveEndedCount = 0
        var queueEndedCount = 0
        val job1 = launch { h.archiveEnded.collect { archiveEndedCount++ } }
        val job2 = launch { h.queueEnded.collect { queueEndedCount++ } }
        runCurrent()

        h.coordinator.onEndFile(h.gen)
        advanceTimeBy(DECODER_RELEASE_MS + 10)

        assertEquals(1, archiveEndedCount)
        assertEquals(0, queueEndedCount)
        job1.cancel(); job2.cancel()
    }

    @Test
    fun `decode rescue walks copy then software, archive rescue remembers quirk, and abandonLive saves URL`() = runTest {
        val h = Harness(this, isLive = false, url = "http://panel.test/movie/10.mkv")
        h.position.value = 45_000L

        // Rung 1: copy rescue preserves VOD resume position
        assertTrue(h.decodeRescue.tryDecodeRescue("decoder failed"))
        advanceTimeBy(RENDER_RECONFIG_MS + 10)
        assertTrue(h.item.triedCopyRescue)
        assertTrue(h.item.forceCopyThisLoad)
        assertEquals(45_000L, h.loads.last().startPositionMs)

        // Rung 2: copy spent -> software rescue
        assertTrue(h.decodeRescue.tryDecodeRescue("copy failed"))
        advanceTimeBy(RENDER_RECONFIG_MS + 10)
        assertTrue(h.item.forceSoftwareThisLoad)
        assertEquals(45_000L, h.loads.last().startPositionMs)

        // Archive rescue remembers channel and restarts at 0L
        val arch = Harness(this, isLive = false, url = "http://panel.test/timeshift/u/p/30/2026-11-19:09-30/1.ts")
        arch.item.archiveThisItem = true
        arch.position.value = 30_000L
        assertTrue(arch.decodeRescue.tryArchiveSoftwareRescue("mid-gop"))
        advanceTimeBy(RENDER_RECONFIG_MS + 10)
        assertTrue(LiveStreamQuirks.archiveNeedsSoftware("http://panel.test/timeshift/u/p/30/2026-11-19:09-30/1.ts"))
        assertEquals(0L, arch.loads.single().startPositionMs)

        // abandonLive stops, saves URL, and sets failure; resumeLiveOnNetworkBack reconnects parked live
        val live = Harness(this, isLive = true, url = "http://panel.test/live/u/p/55.ts")
        live.playbackStarted.value = true
        live.item.liveStallReconnects = 4
        live.error.value = PlaybackFailure.LostConnection
        live.coordinator.resumeLiveOnNetworkBack()
        assertEquals(0, live.item.liveStallReconnects)
        assertNull(live.error.value)
        assertEquals(listOf("http://panel.test/live/u/p/55.ts" to false), live.liveReloads)

        live.coordinator.abandonLive("timed out")
        assertEquals(1, live.stops)
        assertEquals("http://panel.test/live/u/p/55.ts", live.coordinator.abandonedLiveUrl)
        assertEquals(PlaybackFailure.Channel, live.error.value)
    }

    @Suppress("UNCHECKED_CAST")
    private inline fun <reified T> inert(): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf(T::class.java),
    ) { _, method, _ ->
        when (method.returnType) {
            Boolean::class.javaPrimitiveType -> false
            Int::class.javaPrimitiveType -> 0
            Long::class.javaPrimitiveType -> 0L
            else -> null
        }
    } as T
}
