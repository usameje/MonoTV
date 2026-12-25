package tv.own.owntv.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.media3.common.util.UnstableApi
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.dao.PlaybackQuirkDao
import tv.own.owntv.core.drm.DrmConfig
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.player.ManifestType
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.MpvTimings.CORE_RESET_SETTLE_MS
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS
import tv.own.owntv.player.MpvTimings.SURFACE_HANDOFF_MS

/**
 * Unit tests for [VodExoHandoff] and [VodEngineSwitch]:
 * - [VodArchiveRouting] + `itemEngine` fallback rules (`MPV_ONLY`, `EXO_ONLY`, `MPV_FIRST`, `EXO_FIRST`),
 * - `fallbackToExoVod` responsive vs stuck-core (`hardReset`) settle waits, generation guards & audio gate,
 * - `fallbackToMpvVod` reverse chain and archive resume-at-0 rule,
 * - `toggleVodEngine` in both directions: subtitle carry-over, archive 0L resume, engine pins & surface reset,
 * - `handoffToExo` image-subtitle flow, `restartExoOnFreshSurface`, `rebuildExoInPlace`, `deactivateExo`, `revertToMpv`,
 * - freeze-frame bitmap replacement & recycling, `startExo` settings propagation & `sessionExternalSubs` re-seeding.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VodExoHandoffTest {
    private lateinit var app: Context
    private lateinit var localeStore: LocaleStore
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        localeStore = LocaleStore.from(app)
        settings = SettingsRepository(app, localeStore)
    }

    private data class LoadCall(
        val url: String,
        val isLive: Boolean,
        val startPositionMs: Long,
        val resetRetries: Boolean,
        val isArchive: Boolean,
    )

    private data class StartExoCall(
        val url: String,
        val pos: Long,
        val surface: Surface?,
        val sub: TrackOption?,
    )

    private inner class Harness(
        val scope: TestScope,
        var isLive: Boolean = false,
        var url: String? = "http://panel.test/movie/u/p/10.mkv",
        var contentKey: String? = "1:MOVIE:10",
        var meta: MediaMeta = MediaMeta(title = "Film", contentKey = "1:MOVIE:10"),
        attachSurface: Boolean = true,
    ) {
        val core = FakeMpvCore()
        val load = LoadState()
        val item = ItemState()
        var gen = 1
        var surface: Surface? = if (attachSurface) Surface(SurfaceTexture(0)) else null
        var surfaceW = 0
        var surfaceH = 0
        var userAgent: String? = "CustomUA/1.0"
        var headers: Map<String, String> = mapOf("Referer" to "http://panel.test/")
        var drm: DrmConfig? = null
        var manifestType: ManifestType? = ManifestType.HLS
        var playerBudget: PlayerBudget? = null
        var pendingUrl: String? = null
        var forceSurfaceResetNextLoad = false
        var mpvHasSurface = true

        val directRender = MutableStateFlow(false)
        val isPlaying = MutableStateFlow(false)
        val position = MutableStateFlow(0L)
        val duration = MutableStateFlow(0L)
        val bufferedMs = MutableStateFlow(0L)
        val buffering = MutableStateFlow(false)
        val error = MutableStateFlow<PlaybackFailure?>(null)
        val volume = MutableStateFlow(80)
        val audioOnly = MutableStateFlow(false)
        val audioOnlyMedia = MutableStateFlow(false)
        val engineChip = MutableStateFlow<String?>("MPV")
        val subText = MutableStateFlow<String?>("old caption")
        val surfaceResetToken = MutableStateFlow(0)
        val currentMeta = MutableStateFlow(meta)
        val videoRes = MutableStateFlow<String?>(null)
        val videoFps = MutableStateFlow<Float?>(null)
        val audioCount = MutableStateFlow(0)
        val subCount = MutableStateFlow(0)
        val heartbeat = MutableSharedFlow<Long>(replay = 1, extraBufferCapacity = 8)

        val stopReasons = mutableListOf<String>()
        val reattachedSurfaces = mutableListOf<Surface>()
        val toasts = mutableListOf<String>()
        val loads = mutableListOf<LoadCall>()
        val startExoCalls = mutableListOf<StartExoCall>()
        val recordedPins = CopyOnWriteArrayList<Pair<String, String?>>()
        var cancelChecksCalls = 0
        var hardResets = 0
        var deactivateCalls = 0
        var audioSafeOverride: Boolean? = null
        var realStartExo = false

        val quirkDao: PlaybackQuirkDao = Proxy.newProxyInstance(
            PlaybackQuirkDao::class.java.classLoader,
            arrayOf(PlaybackQuirkDao::class.java),
        ) { _, method, args ->
            when (method.name) {
                "setEnginePin" -> {
                    recordedPins += (args[0] as String) to (args[3] as String?)
                    Unit
                }
                "observePinned" -> flowOf(emptyList<String>())
                else -> null
            }
        } as PlaybackQuirkDao

        val vodEngineStore = VodEngineStore(app, quirkDao)

        val settingsBinder = MpvSettingsBinder(
            context = app, settings = settings, connectivity = ConnectivityObserver(app),
            vodEngineStore = vodEngineStore, scope = scope, directRender = directRender,
            audioDelayMs = MutableStateFlow(0), seekStepMs = MutableStateFlow(10_000L),
            isInitialized = { true }, isLiveContent = { isLive }, surfaceAttached = { surface != null },
            lowSpecDevice = { false }, playerBudget = { playerBudget }, cacheTrimmed = { false },
            item = { item }, exoActive = { handoff.exoActive }, exoEngine = { handoff.exoEngine },
            setUsedTrimmedProbe = {}, mpvAsync = { block -> core.block() },
            reloadCurrentInPlace = {}, rebuildExoInPlace = { handoff.rebuildExoInPlace() },
            applyMpvVideoQuality = {}, resumeLiveOnNetworkBack = {},
        )

        val trackManager = MpvTrackManager(
            scope = scope, prefsFor = { null }, tracksFor = { null },
            rememberAudioLangStore = { _, _ -> }, rememberSubtitleLangStore = { _, _ -> },
            originalLanguageOf = { null }, audioCount = audioCount, subCount = subCount,
            audioDelayRemembered = MutableStateFlow(false), audioOnly = { audioOnly.value },
            isInitialized = { true }, mpv = { core }, isLiveContent = { isLive },
            currentUrl = { url }, loadGeneration = { gen }, load = { load }, item = { item },
            exoActive = { handoff.exoActive }, exoEngine = { handoff.exoEngine },
            glUnsupported = { false }, preferSdr = { false }, qualityCap = { null },
            softwareAbove1080p = { false }, prefAudioLang = { "" }, applyAudioDelay = {},
            setZoomMode = {}, setVolume = {}, setCcSoftwareOverride = {},
            handoffToExo = { handoff.handoffToExo(it) },
            revertToMpv = { sid -> handoff.revertToMpv(thenSelectSid = sid) },
            toastFailure = {}, mpvAsync = { block -> core.block() },
        )

        val localFiles = LocalFileSession(
            scope = scope, localProgress = null, contentFds = null,
            currentMeta = { meta }, durationMs = { duration.value },
            positionMs = { position.value }, playbackStarted = { false }, onMain = { it() },
        )

        val exoBridge = VodExoBridge(
            scope = scope, isPlaying = isPlaying, buffering = buffering, error = error,
            position = position, duration = duration, bufferedMs = bufferedMs,
            currentMeta = currentMeta, videoRes = videoRes, videoFps = videoFps,
            audioCount = audioCount, subCount = subCount, audioOnly = audioOnly,
            audioOnlyMedia = audioOnlyMedia, audioTrackList = trackManager.audioTrackList,
            subTrackList = trackManager.subTrackList, load = { load }, item = { item },
            isLiveContent = { isLive }, loadGeneration = { gen }, exoActive = { handoff.exoActive },
            itemEngineAllowsHandover = { settingsBinder.itemEngine.allowsHandover },
            mpvFailureBeforeFallback = { handoff.mpvFailureBeforeFallback },
            activeLocalFile = { null }, markLocalExoStarted = {}, setLastVideoHeightPx = {},
            resetConsecutiveHardResets = {}, updateAspect = {},
            resolutionLabel = { h, w -> classifyResolution(w, h) }, updateStreamChips = {},
            setFreezeFrame = { handoff.setFreezeFrame(it) }, onVodFileLoaded = {},
            applyRememberedTracks = {}, onExoVideoQualities = {}, emitPositionDuration = {},
            deactivateExo = { handoff.deactivateExo() },
            fallbackToMpvVod = { engineSwitch.fallbackToMpvVod(it) },
            revertToMpv = { handoff.revertToMpv(error = it) },
            advanceAfterNaturalEnd = {}, heartbeat = heartbeat,
        )

        val handoff: VodExoHandoff = VodExoHandoff(
            context = app, streamingHttp = StreamingHttpClient(OkHttpClient()), scope = scope,
            settingsBinder = settingsBinder, trackManager = trackManager, localFiles = localFiles,
            exoBridge = exoBridge, toastRenderer = PlayerToastRenderer(app, localeStore),
            directRender = directRender, position = position, buffering = buffering, error = error,
            volume = volume, audioOnly = audioOnly, engineChip = engineChip, subText = subText,
            surfaceResetToken = surfaceResetToken, isLiveContent = { isLive }, currentUrl = { url },
            loadGeneration = { gen }, bumpLoadGeneration = { gen++ }, load = { load }, item = { item },
            currentUserAgent = { userAgent }, currentHeaders = { headers }, currentDrm = { drm },
            currentManifestType = { manifestType }, attachedSurface = { surface },
            surfaceWidth = { surfaceW }, surfaceHeight = { surfaceH },
            playerBudget = { playerBudget }, setPlayerBudget = { playerBudget = it },
            setPendingUrl = { pendingUrl = it },
            setForceSurfaceResetNextLoad = { forceSurfaceResetNextLoad = it },
            currentMetaSnapshot = { meta }, cancelErrorAndVideoChecks = { cancelChecksCalls++ },
            toast = { toasts += it },
            loadUrl = { u, _, live, pos, reset -> loads += LoadCall(u, live, pos, reset, false) },
            mpvAsync = { block -> core.block() },
            stopWithStopClassification = { reason -> stopReasons += reason; command(arrayOf("stop")) },
            setMpvHasSurface = { mpvHasSurface = it },
            reattachMpvSurface = { reattachedSurfaces += it },
        )

        val engineSwitch: VodEngineSwitch = VodEngineSwitch(
            scope = scope, vodEngineStore = vodEngineStore, settingsBinder = settingsBinder,
            trackManager = trackManager, position = position, buffering = buffering, error = error,
            surfaceResetToken = surfaceResetToken, isLiveContent = { isLive }, currentUrl = { url },
            currentContentKey = { contentKey }, loadGeneration = { gen }, bumpLoadGeneration = { gen++ },
            load = { load }, item = { item }, exoActive = { handoff.exoActive },
            setMpvFailureBeforeFallback = { handoff.mpvFailureBeforeFallback = it },
            attachedSurface = { surface }, setPendingUrl = { pendingUrl = it },
            setForceSurfaceResetNextLoad = { forceSurfaceResetNextLoad = it },
            currentMetaSnapshot = { meta },
            audioCodecSafeForExo = { audioSafeOverride ?: handoff.audioCodecSafeForExo() },
            cancelErrorAndVideoChecks = { cancelChecksCalls++ },
            hardReset = { hardResets++; gen++ },
            startExo = { u, pos, s, sub ->
                startExoCalls += StartExoCall(u, pos, s, sub)
                if (realStartExo) handoff.startExo(u, pos, s, sub)
            },
            deactivateExo = { deactivateCalls++; handoff.deactivateExo() },
            loadUrl = { u, _, live, pos, reset, archive -> loads += LoadCall(u, live, pos, reset, archive) },
            mpvAsync = { block -> core.block() },
            stopWithStopClassification = { reason -> stopReasons += reason; command(arrayOf("stop")) },
            setMpvHasSurface = { mpvHasSurface = it },
        )
    }

    private fun TestScope.awaitPins(h: Harness, count: Int) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (h.recordedPins.size < count && System.nanoTime() < deadline) {
            runCurrent()
            if (h.recordedPins.size < count) Thread.sleep(10)
        }
        runCurrent()
    }

    @Test
    fun `fallbackToExoVod respects itemEngine, audio gate, and one-shot guard`() = runTest {
        val h = Harness(this)
        // MPV_ONLY blocks fallback.
        h.settingsBinder.itemEngine = EnginePreference.MPV_ONLY
        assertFalse(h.engineSwitch.fallbackToExoVod(PlaybackFailure.MpvOpenDecode, mpvStuck = false))
        assertFalse(h.item.triedExoVodFallback)
        assertTrue(h.stopReasons.isEmpty())

        // Unsafe audio codec blocks fallback even under MPV_FIRST.
        h.settingsBinder.itemEngine = EnginePreference.MPV_FIRST
        h.trackManager.audioTrackList.value = listOf(TrackOption(label = "MLP", mpvId = 1, selected = true, codec = "mlp", lang = "eng"))
        assertFalse(h.engineSwitch.fallbackToExoVod(PlaybackFailure.MpvOpenDecode, mpvStuck = false))
        assertFalse(h.item.triedExoVodFallback)

        // Safe audio + responsive mpv: stops mpv, detaches surface, waits SURFACE_HANDOFF_MS, starts Exo.
        h.trackManager.audioTrackList.value = listOf(TrackOption(label = "AAC", mpvId = 1, selected = true, codec = "aac", lang = "eng"))
        h.load.fileLoaded = true
        h.position.value = 42_000L
        assertTrue(h.engineSwitch.fallbackToExoVod(PlaybackFailure.MpvOpenDecode, mpvStuck = false))
        assertTrue(h.item.triedExoVodFallback)
        assertTrue(h.item.exoVodFallback)
        assertEquals(PlaybackFailure.MpvOpenDecode, h.handoff.mpvFailureBeforeFallback)
        assertEquals(listOf("exo vod fallback"), h.stopReasons)
        assertEquals("null", h.core.props["vo"])
        assertTrue(h.core.surfaceDetached)
        assertFalse(h.mpvHasSurface)
        assertTrue(h.startExoCalls.isEmpty())

        advanceTimeBy(SURFACE_HANDOFF_MS)
        runCurrent()
        assertEquals(1, h.startExoCalls.size)
        assertEquals(42_000L, h.startExoCalls.single().pos)
        assertSame(h.surface, h.startExoCalls.single().surface)

        // Second call is rejected by one-shot triedExoVodFallback guard.
        assertFalse(h.engineSwitch.fallbackToExoVod(PlaybackFailure.MpvOpenDecode, mpvStuck = false))
    }

    @Test
    fun `fallbackToExoVod with stuck mpv hard-resets, waits CORE_RESET_SETTLE_MS, and honors generation`() = runTest {
        val h = Harness(this)
        h.settingsBinder.itemEngine = EnginePreference.MPV_FIRST
        h.load.pendingSeekMs = 15_000L // file not loaded yet → falls back to pendingSeekMs

        assertTrue(h.engineSwitch.fallbackToExoVod(PlaybackFailure.MpvOpenDecode, mpvStuck = true))
        assertEquals(1, h.hardResets)
        assertEquals(0, h.surfaceResetToken.value)

        advanceTimeBy(CORE_RESET_SETTLE_MS - 1)
        runCurrent()
        assertFalse(h.load.pendingExoStart)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(h.url, h.pendingUrl)
        assertEquals(15_000L, h.load.pendingSeekMs)
        assertTrue(h.load.pendingExoStart)
        assertEquals(1, h.surfaceResetToken.value)

        // Superseded during CORE_RESET_SETTLE_MS: deferred Exo start is dropped.
        val h2 = Harness(this)
        assertTrue(h2.engineSwitch.fallbackToExoVod(PlaybackFailure.MpvOpenDecode, mpvStuck = true))
        h2.gen++
        advanceTimeBy(CORE_RESET_SETTLE_MS + 100)
        runCurrent()
        assertFalse(h2.load.pendingExoStart)
        assertEquals(0, h2.surfaceResetToken.value)
    }

    @Test
    fun `EXO_ONLY never falls back to mpv while EXO_FIRST falls back and resets archive to 0L`() = runTest {
        val h = Harness(this)
        h.handoff.exoActive = true
        h.item.exoVodFallback = true
        h.item.exoPrimaryThisItem = true
        h.settingsBinder.itemEngine = EnginePreference.EXO_ONLY

        // Under EXO_ONLY, VodExoBridge surfaces Exo's error directly and never calls fallbackToMpvVod.
        h.exoBridge.onError(PlaybackFailure.ExoPlay("404"))
        runCurrent()
        assertEquals(PlaybackFailure.ExoPlay("404"), h.error.value)
        assertTrue(h.loads.isEmpty())

        // Under EXO_FIRST on an archive, Exo error routes to fallbackToMpvVod at pos 0L.
        val h2 = Harness(this)
        h2.handoff.exoActive = true
        h2.item.exoVodFallback = true
        h2.item.exoPrimaryThisItem = true
        h2.item.archiveThisItem = true
        h2.item.forceSoftwareThisLoad = true
        h2.item.triedCopyRescue = true
        h2.position.value = 90_000L
        h2.settingsBinder.itemEngine = EnginePreference.EXO_FIRST

        h2.exoBridge.onError(PlaybackFailure.ExoDecode("codec"))
        runCurrent()
        assertEquals(PlaybackFailure.ExoDecode("codec"), h2.item.exoFailureBeforeMpv)
        assertFalse(h2.item.exoPrimaryThisItem)
        assertTrue(h2.item.triedExoVodFallback)
        assertFalse(h2.item.forceSoftwareThisLoad)
        assertFalse(h2.item.triedCopyRescue)
        assertEquals(1, h2.deactivateCalls)
        assertEquals(
            LoadCall(h2.url!!, isLive = false, startPositionMs = 0L, resetRetries = false, isArchive = true),
            h2.loads.single(),
        )
    }

    @Test
    fun `toggleVodEngine switches both directions with subtitle carry-over, archive 0L resume, and pins`() = runTest {
        val h = Harness(this)
        val extSub = OwnTVPlayer.ExternalSub("/tmp/movie.srt", "English (OS)", "en")
        h.trackManager.sessionExternalSubs += extSub
        h.trackManager.subTrackList.value = listOf(
            TrackOption(label = "Arabic", mpvId = 1, selected = false, lang = "ar", typeIndex = 0),
            TrackOption(label = "English (OS)", mpvId = 2, selected = true, lang = "en", typeIndex = 1),
        )
        h.load.fileLoaded = true
        h.position.value = 123_000L

        // mpv → ExoPlayer: carries external sub, pins EXO, stops mpv, waits DECODER_RELEASE_MS, arms fresh surface.
        h.engineSwitch.toggleVodEngine()
        assertEquals(extSub, h.item.pendingExoExternalSelect)
        assertTrue(h.item.exoPrimaryThisItem)
        assertTrue(h.item.exoVodFallback)
        assertEquals(EnginePreference.EXO_FIRST, h.settingsBinder.itemEngine)
        assertEquals(listOf("manual engine toggle"), h.stopReasons)
        assertTrue(h.core.surfaceDetached)
        assertFalse(h.mpvHasSurface)

        advanceTimeBy(DECODER_RELEASE_MS)
        runCurrent()
        awaitPins(h, 1)
        assertEquals(h.url, h.pendingUrl)
        assertTrue(h.load.pendingExoStart)
        assertNull(h.load.pendingExoSub) // external sub carried via pendingExoExternalSelect, not pendingExoSub
        assertEquals(123_000L, h.load.pendingSeekMs)
        assertEquals(1, h.surfaceResetToken.value)
        assertEquals(listOf("1:MOVIE:10" to "EXO"), h.recordedPins.toList())

        // Now ExoPlayer → mpv on an archive: resumes at 0L, carries embedded sub ordinal, sets forceSurfaceResetNextLoad.
        h.handoff.exoActive = true
        h.item.archiveThisItem = true
        h.trackManager.subTrackList.value = listOf(
            TrackOption(label = "Arabic", mpvId = 1, selected = true, lang = "ar", typeIndex = 2),
        )
        h.engineSwitch.toggleVodEngine()
        assertEquals(2, h.item.pendingSelectSubOrdinal)
        assertFalse(h.item.exoPrimaryThisItem)
        assertNull(h.item.exoFailureBeforeMpv)
        assertFalse(h.item.triedExoVodFallback)
        assertEquals(EnginePreference.MPV_FIRST, h.settingsBinder.itemEngine)
        assertEquals(1, h.deactivateCalls)

        advanceTimeBy(DECODER_RELEASE_MS)
        runCurrent()
        awaitPins(h, 2)
        assertTrue(h.forceSurfaceResetNextLoad)
        assertEquals(
            LoadCall(h.url!!, isLive = false, startPositionMs = 0L, resetRetries = false, isArchive = true),
            h.loads.single(),
        )
        assertEquals(listOf("1:MOVIE:10" to "EXO", "1:MOVIE:10" to "MPV"), h.recordedPins.toList())

        // Live stream toggle is a no-op.
        h.isLive = true
        h.engineSwitch.toggleVodEngine()
        assertEquals(1, h.loads.size)
    }

    @Test
    fun `handoffToExo, restartExoOnFreshSurface, rebuildExoInPlace, deactivateExo, and revertToMpv preserve handoff invariants`() = runTest {
        val h = Harness(this)
        val pgs = TrackOption(label = "PGS", mpvId = 3, selected = false, image = true, lang = "eng", typeIndex = 0)
        h.trackManager.subTrackList.value = listOf(
            TrackOption(label = "SRT", mpvId = 1, selected = true, image = false, lang = "eng", typeIndex = 0),
            pgs,
        )

        // Unsafe audio rejects image-sub handoff and leaves existing subtitle selection intact.
        h.trackManager.audioTrackList.value = listOf(TrackOption(label = "MLP", mpvId = 1, selected = true, codec = "mlp", lang = "eng"))
        h.handoff.handoffToExo(pgs)
        assertEquals(1, h.toasts.size)
        assertTrue(h.trackManager.subTrackList.value.first { it.mpvId == 1 }.selected)
        assertTrue(h.stopReasons.isEmpty())

        // Safe audio accepts handoff, stops mpv, detaches surface, waits DECODER_RELEASE_MS, arms fresh surface.
        h.trackManager.audioTrackList.value = listOf(TrackOption(label = "AAC", mpvId = 1, selected = true, codec = "aac", lang = "eng"))
        h.position.value = 55_000L
        h.handoff.handoffToExo(pgs)
        assertTrue(h.trackManager.subTrackList.value.first { it.mpvId == 3 }.selected)
        assertEquals(listOf("handoff to exo"), h.stopReasons)
        assertTrue(h.core.surfaceDetached)
        assertFalse(h.mpvHasSurface)
        advanceTimeBy(DECODER_RELEASE_MS)
        runCurrent()
        assertTrue(h.load.pendingExoStart)
        assertEquals(pgs, h.load.pendingExoSub)
        assertEquals(55_000L, h.load.pendingSeekMs)
        assertEquals(1, h.surfaceResetToken.value)

        // rebuildExoInPlace carries active external sub across restartExoOnFreshSurface.
        val ext = OwnTVPlayer.ExternalSub("/tmp/sub.srt", "English (OS)", "en")
        h.trackManager.sessionExternalSubs += ext
        h.trackManager.subTrackList.value = listOf(TrackOption(label = "English (OS)", mpvId = 4, selected = true, lang = "en", typeIndex = 0))
        h.handoff.exoActive = true
        h.load.pendingExoStart = false
        h.handoff.rebuildExoInPlace()
        assertEquals(ext, h.item.pendingExoExternalSelect)
        advanceTimeBy(DECODER_RELEASE_MS)
        runCurrent()
        assertTrue(h.load.pendingExoStart)
        assertNull(h.load.pendingExoSub)
        assertEquals(2, h.surfaceResetToken.value)

        // revertToMpv is blocked when exoVodFallback == true, allowed for image-sub handoff.
        h.item.exoVodFallback = true
        h.handoff.revertToMpv(thenSelectSid = 1)
        assertTrue(h.handoff.exoActive)

        h.item.exoVodFallback = false
        h.handoff.revertToMpv(error = PlaybackFailure.ImageSubtitleAudio, thenSelectSid = 1)
        assertFalse(h.handoff.exoActive)
        assertEquals("MPV", h.engineChip.value)
        assertEquals(listOf(h.surface), h.reattachedSurfaces)
        assertEquals(1, h.item.pendingSelectSid)
        assertEquals(2, h.toasts.size)
        advanceTimeBy(DECODER_RELEASE_MS)
        runCurrent()
        assertTrue(h.forceSurfaceResetNextLoad)
        assertEquals(
            LoadCall(h.url!!, isLive = false, startPositionMs = 55_000L, resetRetries = false, isArchive = false),
            h.loads.single(),
        )
    }

    @Test
    fun `setFreezeFrame recycles replaced bitmaps and startExo propagates settings and external subs`() = runTest {
        val h = Harness(this)
        val first = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
        val second = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)

        h.handoff.setFreezeFrame(first)
        assertSame(first, h.handoff.freezeFrame.value)
        assertFalse(first.isRecycled)

        // Re-setting the same bitmap does not recycle it.
        h.handoff.setFreezeFrame(first)
        assertFalse(first.isRecycled)

        // Replacing recycles previous.
        h.handoff.setFreezeFrame(second)
        assertTrue(first.isRecycled)
        assertSame(second, h.handoff.freezeFrame.value)
        assertFalse(second.isRecycled)

        // Clearing recycles current.
        h.handoff.setFreezeFrame(null)
        assertTrue(second.isRecycled)
        assertNull(h.handoff.freezeFrame.value)

        // startExo propagates autoFrameRateFilms, headers/UA/manifestType, resets audioDone, and reports subtitle identity.
        val ext = OwnTVPlayer.ExternalSub("/tmp/film.srt", "Arabic (OS)", "ar")
        h.trackManager.sessionExternalSubs += ext
        h.item.exoVodFallback = true
        h.item.pendingExoExternalSelect = ext
        h.settingsBinder.autoFrameRateFilms = true
        var activeSubIdentity: String? = null
        h.trackManager.onActiveSubtitleChanged = { activeSubIdentity = it }
        h.trackManager.trackRecall = TrackRecall(key = "1:MOVIE:10").also { it.audioDone = true }

        h.handoff.startExo(h.url!!, pos = 12_000L, surface = null, sub = null)
        assertTrue(h.handoff.exoActive)
        assertEquals("EXO", h.engineChip.value)
        assertTrue(h.exoBridge.exoActiveState.value)
        assertTrue(h.directRender.value)
        assertNull(h.subText.value)
        assertFalse(h.trackManager.trackRecall!!.audioDone)
        assertEquals("path:/tmp/film.srt", activeSubIdentity)

        val engine = h.handoff.exoEngine
        assertNotNull(engine)
        assertTrue(engine!!.autoFrameRateEnabled)
        assertEquals("CustomUA/1.0", engine.userAgent)
        assertEquals(h.headers, engine.httpHeaders)
        assertEquals(ManifestType.HLS, engine.manifestType)

        h.exoBridge.stopExoTick()
        h.handoff.release()
        assertFalse(h.handoff.exoActive)
        assertNull(h.handoff.exoEngine)
    }
}
