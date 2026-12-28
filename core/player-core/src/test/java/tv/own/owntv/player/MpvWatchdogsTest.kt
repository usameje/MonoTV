package tv.own.owntv.player

import android.content.Context
import java.lang.reflect.Proxy
import java.util.concurrent.Executor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.MpvFailurePolicy.BROKEN_PTS_HITS
import tv.own.owntv.player.MpvTimings.EOF_GRACE_MS
import tv.own.owntv.player.MpvTimings.LIVE_FPS_PROBE_EVERY_MS
import tv.own.owntv.player.MpvTimings.LIVE_FPS_PROBE_MS
import tv.own.owntv.player.MpvTimings.LIVE_STALL_LIMIT
import tv.own.owntv.player.MpvTimings.LIVE_STALL_LIMIT_LOW_SPEC
import tv.own.owntv.player.MpvTimings.LIVE_STALL_POLL_LOW_SPEC_MS
import tv.own.owntv.player.MpvTimings.LIVE_STALL_POLL_MS

/**
 * Unit tests for [MpvWatchdogs] and [MpvPostOpenChecks]:
 * - live stall device-tier cadence (`liveStallPollMs` / `liveStallLimit`),
 * - broken-PTS threshold (`BROKEN_PTS_HITS = 20`) and free-running timing switch,
 * - EOF grace scheduling and cancellation,
 * - live FPS two-consecutive-agreement consensus against [MeasuredFps] / `STANDARD_FPS`,
 * - decode-guard trip conditions (`hwdec == "no"` + `height > 1080` + `!softwareAbove1080p`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvWatchdogsTest {
    private lateinit var app: Context
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        AudioOutputPolicy.clearLatch()
        LiveStreamQuirks.clearForTest()
        app = RuntimeEnvironment.getApplication()
        settings = SettingsRepository(app, LocaleStore.from(app))
    }

    private inner class Harness(
        val scope: TestScope,
        var lowSpec: Boolean = false,
        var isLive: Boolean = true,
        var url: String? = "https://example.com/live/101.ts",
    ) {
        val core = FakeMpvCore()
        val load = LoadState()
        val item = ItemState()
        var gen = 1
        val isPlaying = MutableStateFlow(true)
        val position = MutableStateFlow(10_000L)
        val buffering = MutableStateFlow(false)
        val error = MutableStateFlow<PlaybackFailure?>(null)
        val errorInfo = MutableStateFlow<ErrorInfo?>(null)
        val audioOnly = MutableStateFlow(false)
        val audioOnlyMedia = MutableStateFlow(false)
        val archiveStalled = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val directRender = MutableStateFlow(false)
        val videoFps = MutableStateFlow<Float?>(null)
        val streamChips = MutableStateFlow<List<String>>(emptyList())
        val videoRes = MutableStateFlow<String?>(null)
        val videoChainFailed = CompletableDeferred<Unit>()

        var fallbackToExoResult = false
        val exoFallbacks = mutableListOf<Pair<PlaybackFailure, Boolean>>()
        val stops = mutableListOf<String>()
        var pendingUrlCleared = false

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
            lowSpecDevice = { lowSpec },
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

        val streamInfo = MpvStreamInfo(
            mpv = { core },
            mpvExecutor = Executor { it.run() },
            load = { load },
            item = { item },
            streamChips = streamChips,
            videoRes = videoRes,
            videoFps = videoFps,
            directRender = directRender,
            exoActive = { false },
            exoCurrentFps = { null },
            exoCurrentBitrateMbps = { null },
            exoStreamInfo = { emptyList() },
            currentUrl = { url },
            isLiveContent = { isLive },
            prerollOverrideSecs = { null },
            multichannelAllowed = { false },
        )

        val watchdogs = MpvWatchdogs(
            scope = scope,
            diagnostics = quietDiagnostics(),
            connectivity = ConnectivityObserver(app),
            mpvStreamInfo = streamInfo,
            isPlaying = isPlaying,
            position = position,
            buffering = buffering,
            error = error,
            errorInfo = errorInfo,
            audioOnly = audioOnly,
            audioOnlyMedia = audioOnlyMedia,
            archiveStalled = archiveStalled,
            lowSpecDevice = { lowSpec },
            isLiveContent = { isLive },
            currentUrl = { url },
            loadGeneration = { gen },
            load = { load },
            item = { item },
            exoActive = { false },
            currentMetaSnapshot = { MediaMeta() },
            archiveHlsFallbackUrl = { null },
            looksLikeDecoderFailure = { false },
            hardwareCannotDecodeCurrent = { false },
            tryArchiveSoftwareRescue = { false },
            tryDecodeRescue = { false },
            fallbackToExoVod = { f, stuck -> exoFallbacks += f to stuck; fallbackToExoResult },
            vodErrorMessage = { it },
            decodeFailureMessage = { PlaybackFailure.MpvOpenDecode },
            mediaSpec = { null },
            hardReset = {},
            triggerHardReset = {},
            showLiveOpenFailure = {},
            noteNeedsTolerantDemux = { _, _ -> },
            reloadLive = { _, _ -> },
            loadUrl = { _, _, _, _, _, _ -> },
            mpvAsync = { block -> core.block() },
            stopWithStopClassification = { reason -> stops += reason },
        )

        val postOpenChecks = MpvPostOpenChecks(
            context = app,
            scope = scope,
            settingsBinder = binder,
            mpvStreamInfo = streamInfo,
            toastRenderer = PlayerToastRenderer(app, LocaleStore.from(app)),
            directRender = directRender,
            isPlaying = isPlaying,
            position = position,
            buffering = buffering,
            error = error,
            videoFps = videoFps,
            isLiveContent = { isLive },
            currentUrl = { url },
            loadGeneration = { gen },
            bumpLoadGeneration = { gen++ },
            load = { load },
            item = { item },
            exoActive = { false },
            videoChainFailed = { videoChainFailed },
            mpvLoadCount = { 1 },
            usedFreshSurface = { false },
            currentMetaSnapshot = { MediaMeta() },
            androidDisplayHz = { "60Hz" },
            resolutionLabel = { h, w -> classifyResolution(w, h) },
            hardwareCannotDecodeCurrent = { false },
            tryArchiveSoftwareRescue = { false },
            trySoftwareRescue = { false },
            tryDecodeRescue = { false },
            fallbackToExoVod = { f, stuck -> exoFallbacks += f to stuck; fallbackToExoResult },
            vodErrorMessage = { it },
            maxRetries = { 2 },
            backoffMs = { 1_000L },
            toast = {},
            cancelErrorCheck = { watchdogs.cancelErrorCheck() },
            clearPendingUrl = { pendingUrlCleared = true },
            resetConsecutiveHardResets = {},
            loadUrl = { _, _, _, _, _ -> },
            mpvAsync = { block -> core.block() },
            stopWithStopClassification = { reason -> stops += reason },
        )
    }

    @Test
    fun `live stall cadence selects standard vs low-spec device tier`() = runTest {
        val h = Harness(this, lowSpec = false)
        assertEquals(LIVE_STALL_POLL_MS, h.watchdogs.liveStallPollMs)
        assertEquals(LIVE_STALL_LIMIT, h.watchdogs.liveStallLimit)

        h.lowSpec = true
        assertEquals(LIVE_STALL_POLL_LOW_SPEC_MS, h.watchdogs.liveStallPollMs)
        assertEquals(LIVE_STALL_LIMIT_LOW_SPEC, h.watchdogs.liveStallLimit)
    }

    @Test
    fun `noteBrokenTimestamp switches to free-running timing only on hit 20 and is one-shot`() = runTest {
        val h = Harness(this)
        repeat(BROKEN_PTS_HITS - 1) {
            h.watchdogs.noteBrokenTimestamp()
        }
        assertFalse(h.load.brokenPtsHandled)
        assertEquals(BROKEN_PTS_HITS - 1, h.load.brokenPtsHits)
        assertNull(h.core.props["video-sync"])
        assertNull(h.core.props["framedrop"])

        h.watchdogs.noteBrokenTimestamp()
        assertTrue(h.load.brokenPtsHandled)
        assertEquals(BROKEN_PTS_HITS, h.load.brokenPtsHits)
        assertEquals("desync", h.core.props["video-sync"])
        assertEquals("no", h.core.props["framedrop"])
        assertTrue(LiveStreamQuirks.hasBrokenTimestamps(h.url!!))

        // Further hits after handling are ignored.
        h.core.props.clear()
        h.watchdogs.noteBrokenTimestamp()
        assertEquals(BROKEN_PTS_HITS, h.load.brokenPtsHits)
        assertTrue(h.core.props.isEmpty())
    }

    @Test
    fun `scheduleEofGrace cancels previous job and skips when generation or expectingPlayback changes`() = runTest {
        val h = Harness(this)
        h.load.expectingPlayback = true
        var fired = 0
        h.watchdogs.scheduleEofGrace(h.gen) { fired++ }
        advanceTimeBy(EOF_GRACE_MS - 1)
        runCurrent()
        assertEquals(0, fired)

        h.watchdogs.cancelErrorCheck()
        advanceTimeBy(EOF_GRACE_MS)
        runCurrent()
        assertEquals(0, fired)

        // Fresh schedule fires after EOF_GRACE_MS when still expecting playback on same generation.
        h.watchdogs.scheduleEofGrace(h.gen) { fired++ }
        advanceTimeBy(EOF_GRACE_MS)
        runCurrent()
        assertEquals(1, fired)

        // Stale generation is ignored.
        h.watchdogs.scheduleEofGrace(h.gen) { fired++ }
        h.gen++
        advanceTimeBy(EOF_GRACE_MS)
        runCurrent()
        assertEquals(1, fired)
    }

    @Test
    fun `live FPS probe publishes snapped broadcast rate only after two agreeing readings`() = runTest {
        val h = Harness(this, isLive = true)
        h.binder.measuredStreamStats = true
        h.core.props["pause"] = "no"
        h.core.props["seeking"] = "no"
        h.core.props["estimated-vf-fps"] = "25.02"

        h.postOpenChecks.startLiveFpsProbe()
        // First sample after LIVE_FPS_PROBE_MS: no consensus yet.
        advanceTimeBy(LIVE_FPS_PROBE_MS)
        runCurrent()
        assertNull(h.videoFps.value)

        // Second agreeing sample after LIVE_FPS_PROBE_EVERY_MS: snaps to 25f.
        advanceTimeBy(LIVE_FPS_PROBE_EVERY_MS)
        runCurrent()
        assertEquals(25f, h.videoFps.value)
    }

    @Test
    fun `live FPS probe runs for a channel with AFR and measured stats off`() = runTest {
        val h = Harness(this, isLive = true)
        h.binder.autoFrameRateLive = false
        h.binder.measuredStreamStats = false
        h.core.props["estimated-vf-fps"] = "50.0"

        h.postOpenChecks.startLiveFpsProbe()
        advanceTimeBy(LIVE_FPS_PROBE_MS + LIVE_FPS_PROBE_EVERY_MS * 3)
        runCurrent()
        assertEquals(50f, h.videoFps.value)
    }

    @Test
    fun `FPS probe stays silent for a film when neither AFR nor measured stats is enabled`() = runTest {
        val h = Harness(this, isLive = false)
        h.binder.autoFrameRateFilms = false
        h.binder.measuredStreamStats = false
        h.core.props["estimated-vf-fps"] = "50.0"

        h.postOpenChecks.startLiveFpsProbe()
        advanceTimeBy(LIVE_FPS_PROBE_MS + LIVE_FPS_PROBE_EVERY_MS * 3)
        runCurrent()
        assertNull(h.videoFps.value)
    }

    @Test
    fun `enforceDecodeGuard trips on software above 1080p and respects softwareAbove1080p and height cap`() = runTest {
        // 1. <= 1080p software is allowed.
        val h1080 = Harness(this, isLive = true)
        h1080.load.currentHwdec = "no"
        h1080.load.currentHeightPx = 1080
        h1080.postOpenChecks.enforceDecodeGuard()
        assertFalse(h1080.load.decodeGuardTripped)
        assertNull(h1080.error.value)

        // 2. > 1080p hardware is allowed.
        val hHw = Harness(this, isLive = true)
        hHw.load.currentHwdec = "mediacodec-copy"
        hHw.load.currentHeightPx = 2160
        hHw.postOpenChecks.enforceDecodeGuard()
        assertFalse(hHw.load.decodeGuardTripped)
        assertNull(hHw.error.value)

        // 3. > 1080p software with softwareAbove1080p enabled is allowed.
        val hAllowed = Harness(this, isLive = true)
        hAllowed.binder.softwareAbove1080p = true
        hAllowed.load.currentHwdec = "no"
        hAllowed.load.currentHeightPx = 2160
        hAllowed.postOpenChecks.enforceDecodeGuard()
        assertFalse(hAllowed.load.decodeGuardTripped)

        // 4. > 1080p software with hwDecoding=true trips with HardwareFallback and stops mpv.
        val hTrip = Harness(this, isLive = true)
        hTrip.binder.hwDecoding = true
        hTrip.load.currentHwdec = "no"
        hTrip.load.currentWidthPx = 3840
        hTrip.load.currentHeightPx = 2160
        hTrip.postOpenChecks.enforceDecodeGuard()
        runCurrent()
        assertTrue(hTrip.load.decodeGuardTripped)
        assertEquals(2, hTrip.gen)
        assertTrue(hTrip.pendingUrlCleared)
        assertEquals(listOf("decodeGuard"), hTrip.stops)
        assertFalse(hTrip.isPlaying.value)
        assertEquals(PlaybackFailure.HardwareFallback("4K"), hTrip.error.value)

        // 5. > 1080p software with hwDecoding=false trips with HardwareDisabled.
        val hDisabled = Harness(this, isLive = true)
        hDisabled.binder.hwDecoding = false
        hDisabled.load.currentHwdec = "no"
        hDisabled.load.currentWidthPx = 3840
        hDisabled.load.currentHeightPx = 2160
        hDisabled.postOpenChecks.enforceDecodeGuard()
        runCurrent()
        assertEquals(PlaybackFailure.HardwareDisabled("4K"), hDisabled.error.value)

        // 6. VOD hands off to ExoPlayer instead of erroring when fallback succeeds.
        val hVod = Harness(this, isLive = false)
        hVod.fallbackToExoResult = true
        hVod.load.currentHwdec = "no"
        hVod.load.currentWidthPx = 3840
        hVod.load.currentHeightPx = 2160
        hVod.postOpenChecks.enforceDecodeGuard()
        runCurrent()
        assertTrue(hVod.load.decodeGuardTripped)
        assertEquals(1, hVod.exoFallbacks.size)
        assertTrue(hVod.stops.isEmpty())
        assertNull(hVod.error.value)
    }

    private inline fun <reified T : Any> inert(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ ->
            when (m.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as T
}
