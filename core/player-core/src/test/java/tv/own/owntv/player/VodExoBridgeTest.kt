package tv.own.owntv.player

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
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
import org.robolectric.annotation.Config
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFileProgress
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS

/**
 * Unit tests for [VodExoBridge]:
 * - position / duration / buffered mirroring and `programmeLengthMs` guard,
 * - `localExoStarted` flag and [LocalFileSession] progress-saving integration,
 * - video size, anamorphic pixel ratio, delayed 2-beat stream-chip refresh, and generation/active guards,
 * - track/subtitle/cue/audio-only/first-frame mirroring into player StateFlows,
 * - `onError` routing across `EXO_ONLY`, `EXO_FIRST`, `MPV_FIRST` fallback, and image-sub handoff,
 * - `onEnded` `reachedEnd` gating + [MpvRecoveryCoordinator] natural-end / `stopAtItemEnd` / archive / queue handling,
 * - `startExoTick`, `stopExoTick`, and `resetOnDeactivate` lifecycle cleanup.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VodExoBridgeTest {
    private lateinit var app: Context
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        settings = SettingsRepository(app, LocaleStore.from(app))
    }

    private inner class Harness(
        val scope: TestScope,
        var isLive: Boolean = false,
        var exoActive: Boolean = true,
        var allowsHandover: Boolean = true,
        var mpvFailureBeforeFallback: PlaybackFailure? = null,
    ) {
        val load = LoadState()
        val item = ItemState()
        var gen = 1

        val isPlaying = MutableStateFlow(false)
        val buffering = MutableStateFlow(true)
        val error = MutableStateFlow<PlaybackFailure?>(null)
        val position = MutableStateFlow(0L)
        val duration = MutableStateFlow(0L)
        val bufferedMs = MutableStateFlow(0L)
        val currentMeta = MutableStateFlow(MediaMeta(title = "Film"))
        val videoRes = MutableStateFlow<String?>(null)
        val videoFps = MutableStateFlow<Float?>(null)
        val audioCount = MutableStateFlow(0)
        val subCount = MutableStateFlow(0)
        val audioOnly = MutableStateFlow(false)
        val audioOnlyMedia = MutableStateFlow(false)
        val audioTrackList = MutableStateFlow<List<TrackOption>>(emptyList())
        val subTrackList = MutableStateFlow<List<TrackOption>>(emptyList())
        val heartbeat = MutableSharedFlow<Long>(replay = 1, extraBufferCapacity = 8)

        val savedLocalProgress = mutableListOf<LocalFileProgress>()
        val localFiles = LocalFileSession(
            scope = scope,
            localProgress = null,
            contentFds = null,
            currentMeta = { currentMeta.value },
            durationMs = { duration.value },
            positionMs = { position.value },
            playbackStarted = { false },
            onMain = { it() },
            saveProgress = { savedLocalProgress += it },
            nowMs = { 1_000L },
        )

        var lastVideoHeightPx = 0
        var resetHardResetsCalls = 0
        var aspectUpdates = 0
        var chipUpdates = 0
        var freezeFrameClearedCount = 0
        var vodFileLoadedCalls = 0
        var applyRememberedTracksCalls = 0
        var lastQualities: List<Int>? = null
        var emitPositionDurationCalls = 0
        var deactivateCalls = 0
        val fallbackToMpvErrors = mutableListOf<PlaybackFailure>()
        val revertToMpvErrors = mutableListOf<PlaybackFailure>()
        var advanceNaturalEndCalls = 0
        var onAdvanceNaturalEnd: (() -> Unit)? = null

        val bridge = VodExoBridge(
            scope = scope,
            isPlaying = isPlaying,
            buffering = buffering,
            error = error,
            position = position,
            duration = duration,
            bufferedMs = bufferedMs,
            currentMeta = currentMeta,
            videoRes = videoRes,
            videoFps = videoFps,
            audioCount = audioCount,
            subCount = subCount,
            audioOnly = audioOnly,
            audioOnlyMedia = audioOnlyMedia,
            audioTrackList = audioTrackList,
            subTrackList = subTrackList,
            load = { load },
            item = { item },
            isLiveContent = { isLive },
            loadGeneration = { gen },
            exoActive = { exoActive },
            itemEngineAllowsHandover = { allowsHandover },
            mpvFailureBeforeFallback = { mpvFailureBeforeFallback },
            activeLocalFile = { localFiles.activeLocalFile.value },
            markLocalExoStarted = { localFiles.localExoStarted = true },
            setLastVideoHeightPx = { lastVideoHeightPx = it },
            resetConsecutiveHardResets = { resetHardResetsCalls++ },
            updateAspect = { aspectUpdates++ },
            resolutionLabel = { h, w -> classifyResolution(w, h) },
            updateStreamChips = { chipUpdates++ },
            setFreezeFrame = { bmp: Bitmap? -> if (bmp == null) freezeFrameClearedCount++ },
            onVodFileLoaded = { vodFileLoadedCalls++ },
            applyRememberedTracks = { applyRememberedTracksCalls++ },
            onExoVideoQualities = { lastQualities = it },
            emitPositionDuration = { emitPositionDurationCalls++ },
            deactivateExo = {
                deactivateCalls++
                exoActive = false
                bridgeRef().resetOnDeactivate()
            },
            fallbackToMpvVod = { fallbackToMpvErrors += it },
            revertToMpv = { revertToMpvErrors += it },
            advanceAfterNaturalEnd = {
                advanceNaturalEndCalls++
                onAdvanceNaturalEnd?.invoke()
            },
            heartbeat = heartbeat,
        )

        private fun bridgeRef(): VodExoBridge = bridge
    }

    @Test
    fun `onPositionDuration mirrors position duration buffered and preserves programmeLengthMs`() = runTest {
        val h = Harness(this)

        h.bridge.onPositionDuration(positionMs = 15_000L, durationMs = 120_000L, bufferedMs = 45_000L)
        assertEquals(15_000L, h.position.value)
        assertEquals(120_000L, h.duration.value)
        assertEquals(45_000L, h.bufferedMs.value)

        // Unknown/zero duration does not overwrite a known duration.
        h.bridge.onPositionDuration(positionMs = 20_000L, durationMs = 0L, bufferedMs = 50_000L)
        assertEquals(20_000L, h.position.value)
        assertEquals(120_000L, h.duration.value)
        assertEquals(50_000L, h.bufferedMs.value)

        // Archive programme with guide programmeLengthMs keeps guide length untouched.
        h.currentMeta.value = MediaMeta(title = "News", programmeLengthMs = 1_800_000L)
        h.duration.value = 1_800_000L
        h.bridge.onPositionDuration(positionMs = 30_000L, durationMs = 999_000L, bufferedMs = 60_000L)
        assertEquals(30_000L, h.position.value)
        assertEquals(1_800_000L, h.duration.value)
        assertEquals(60_000L, h.bufferedMs.value)
    }

    @Test
    fun `onPositionDuration sets localExoStarted only when local file is playing past zero`() = runTest {
        val h = Harness(this)
        val localMeta = MediaMeta(
            title = "Local Movie",
            localFile = LocalFile(
                location = "/movies/local.mkv",
                name = "local.mkv",
                kind = LocalFileKind.VIDEO,
                sizeBytes = 8192L,
                modifiedAt = 0L,
            ),
            localProfileId = 7L,
        )
        h.currentMeta.value = localMeta
        h.localFiles.trackLocalFile(localMeta)

        // Not playing yet -> localExoStarted stays false and save skips.
        h.bridge.onPlayingChanged(false)
        h.bridge.onPositionDuration(positionMs = 5_000L, durationMs = 100_000L, bufferedMs = 10_000L)
        assertFalse(h.localFiles.localExoStarted)
        h.localFiles.saveLocalPosition()
        assertTrue(h.savedLocalProgress.isEmpty())

        // Playing at position 0 -> still false.
        h.bridge.onPlayingChanged(true)
        h.bridge.onPositionDuration(positionMs = 0L, durationMs = 100_000L, bufferedMs = 10_000L)
        assertFalse(h.localFiles.localExoStarted)

        // Playing past 0 -> sets localExoStarted so LocalFileSession saves progress.
        h.bridge.onPositionDuration(positionMs = 12_000L, durationMs = 100_000L, bufferedMs = 25_000L)
        assertTrue(h.localFiles.localExoStarted)
        h.localFiles.saveLocalPosition()
        assertEquals(1, h.savedLocalProgress.size)
        assertEquals(12_000L, h.savedLocalProgress.single().positionMs)
        assertEquals(100_000L, h.savedLocalProgress.single().durationMs)

        h.localFiles.stop()
    }

    @Test
    fun `onVideoSize updates dimensions aspect chips and retries chips after two beats`() = runTest {
        val h = Harness(this)
        h.heartbeat.tryEmit(0L)

        // Anamorphic 720x576 with pixelRatio 1.4222 -> displayWidthPx = round(720 * 1.4222) = 1024.
        h.bridge.onVideoSize(width = 720, height = 576, pixelRatio = 1.4222f)
        runCurrent()
        assertEquals(720, h.load.currentWidthPx)
        assertEquals(576, h.load.currentHeightPx)
        assertEquals(1024, h.load.displayWidthPx)
        assertEquals(576, h.load.displayHeightPx)
        assertEquals(576, h.lastVideoHeightPx)
        assertEquals(1, h.resetHardResetsCalls)
        assertEquals(1, h.aspectUpdates)
        assertEquals(1, h.chipUpdates)
        assertEquals(classifyResolution(720, 576), h.videoRes.value)

        // Replay beat 0 was dropped; emitting beat 1 completes drop(1).first() and refreshes chips.
        h.heartbeat.tryEmit(1L)
        runCurrent()
        assertEquals(2, h.chipUpdates)

        // Invalid pixelRatio falls back to 1f, and stale generation suppresses the delayed chip refresh.
        h.bridge.onVideoSize(width = 1920, height = 1080, pixelRatio = Float.NaN)
        runCurrent()
        assertEquals(1920, h.load.displayWidthPx)
        assertEquals(1080, h.lastVideoHeightPx)
        assertEquals(3, h.chipUpdates)
        h.gen++
        h.heartbeat.tryEmit(2L)
        runCurrent()
        assertEquals(3, h.chipUpdates)
    }

    @Test
    fun `onFirstFrame tracks cues fps qualities and audioOnlyMedia mirror into flows`() = runTest {
        val h = Harness(this)

        // Image-sub handoff (exoVodFallback = false): onFirstFrame clears buffering/freeze but skips onVodFileLoaded;
        // onTextTracks is ignored so mpv's list stays intact.
        h.item.exoVodFallback = false
        h.bridge.onFirstFrame()
        assertFalse(h.buffering.value)
        assertEquals(1, h.freezeFrameClearedCount)
        assertEquals(0, h.vodFileLoadedCalls)

        val subTracks = listOf(TrackOption("English", 1, selected = true, labelKind = TrackLabelKind.SUBTITLE))
        h.bridge.onTextTracks(subTracks)
        assertTrue(h.subTrackList.value.isEmpty())
        assertEquals(0, h.subCount.value)

        // Engine fallback/preferred mode (exoVodFallback = true): both onFirstFrame and onTextTracks apply.
        h.item.exoVodFallback = true
        h.bridge.onFirstFrame()
        assertEquals(1, h.vodFileLoadedCalls)

        val audioTracks = listOf(TrackOption("English 5.1", 1, selected = true, labelKind = TrackLabelKind.AUDIO))
        h.bridge.onAudioTracks(audioTracks)
        assertEquals(audioTracks, h.audioTrackList.value)
        assertEquals(1, h.audioCount.value)
        assertEquals(1, h.applyRememberedTracksCalls)

        h.bridge.onTextTracks(subTracks)
        assertEquals(subTracks, h.subTrackList.value)
        assertEquals(1, h.subCount.value)
        assertEquals(2, h.applyRememberedTracksCalls)

        val cue = Cue.Builder().setText("Hello").build()
        h.bridge.onCues(listOf(cue))
        assertEquals(listOf(cue), h.bridge.exoCues.value)

        h.bridge.onSubtitleSelected(true)
        assertTrue(h.bridge.exoSubtitleOn.value)

        h.bridge.onVideoFps(23.976f)
        assertEquals(23.976f, h.videoFps.value)
        assertEquals(1, h.chipUpdates)

        h.bridge.onVideoQualities(listOf(1080, 720))
        assertEquals(listOf(1080, 720), h.lastQualities)

        // audioOnlyMedia updates only when not already in user audioOnly mode.
        h.audioOnly.value = true
        h.bridge.onAudioOnlyMedia(true)
        assertFalse(h.audioOnlyMedia.value)
        h.audioOnly.value = false
        h.bridge.onAudioOnlyMedia(true)
        assertTrue(h.audioOnlyMedia.value)
    }

    @Test
    fun `onError routes across exo-only, exo-primary fallback, both-engines failure, and image-sub revert`() = runTest {
        // 1. EXO_ONLY (primary + !allowsHandover) -> single-engine error, deactivates Exo.
        val exoOnly = Harness(this, allowsHandover = false)
        exoOnly.item.exoVodFallback = true
        exoOnly.item.exoPrimaryThisItem = true
        exoOnly.isPlaying.value = true
        exoOnly.buffering.value = true
        exoOnly.bridge.markActive()

        exoOnly.bridge.onError(PlaybackFailure.AudioNoVideo)
        runCurrent()
        assertEquals(1, exoOnly.deactivateCalls)
        assertFalse(exoOnly.bridge.exoActiveState.value)
        assertFalse(exoOnly.isPlaying.value)
        assertFalse(exoOnly.buffering.value)
        assertEquals(PlaybackFailure.AudioNoVideo, exoOnly.error.value)
        assertTrue(exoOnly.fallbackToMpvErrors.isEmpty())
        assertTrue(exoOnly.revertToMpvErrors.isEmpty())

        // 2. EXO_FIRST (primary + allowsHandover) -> hands over to mpv.
        val exoPrimary = Harness(this, allowsHandover = true)
        exoPrimary.item.exoVodFallback = true
        exoPrimary.item.exoPrimaryThisItem = true
        exoPrimary.bridge.onError(PlaybackFailure.DecoderBusy)
        runCurrent()
        assertEquals(listOf(PlaybackFailure.DecoderBusy), exoPrimary.fallbackToMpvErrors)
        assertNull(exoPrimary.error.value)

        // 3. MPV_FIRST fallback (exoVodFallback && !exoPrimaryThisItem) -> combined both-engines error.
        val bothFailed = Harness(this, mpvFailureBeforeFallback = PlaybackFailure.MpvOpenDecode)
        bothFailed.item.exoVodFallback = true
        bothFailed.item.exoPrimaryThisItem = false
        bothFailed.isPlaying.value = true
        bothFailed.bridge.markActive()
        bothFailed.bridge.onError(PlaybackFailure.AudioNoVideo)
        runCurrent()
        assertEquals(1, bothFailed.deactivateCalls)
        assertFalse(bothFailed.isPlaying.value)
        assertFalse(bothFailed.buffering.value)
        assertEquals(PlaybackFailure.BothEnginesMpvFirst(PlaybackFailure.AudioNoVideo), bothFailed.error.value)

        // 4. Image-subtitle handoff (!exoVodFallback) -> revertToMpv with error.
        val imageSub = Harness(this)
        imageSub.item.exoVodFallback = false
        imageSub.bridge.onError(PlaybackFailure.AudioNoVideo)
        runCurrent()
        assertEquals(listOf(PlaybackFailure.AudioNoVideo), imageSub.revertToMpvErrors)
    }

    @Test
    fun `startExoTick emits on heartbeat while active and stops on stopExoTick or resetOnDeactivate`() = runTest {
        val h = Harness(this)
        h.bridge.markActive()
        h.bridge.onSubtitleSelected(true)
        h.bridge.onCues(listOf(Cue.Builder().setText("Line").build()))

        h.bridge.startExoTick()
        h.heartbeat.tryEmit(1L)
        runCurrent()
        assertEquals(1, h.emitPositionDurationCalls)

        // When exoActive flips false, ticks no-op.
        h.exoActive = false
        h.heartbeat.tryEmit(2L)
        runCurrent()
        assertEquals(1, h.emitPositionDurationCalls)

        // Re-active emits again until resetOnDeactivate cancels tick and clears Exo overlay flows.
        h.exoActive = true
        h.heartbeat.tryEmit(3L)
        runCurrent()
        assertEquals(2, h.emitPositionDurationCalls)

        h.bridge.resetOnDeactivate()
        assertFalse(h.bridge.exoActiveState.value)
        assertFalse(h.bridge.exoSubtitleOn.value)
        assertTrue(h.bridge.exoCues.value.isEmpty())

        h.heartbeat.tryEmit(4L)
        runCurrent()
        assertEquals(2, h.emitPositionDurationCalls)

        // stopExoTick also cancels an active tick job.
        h.bridge.startExoTick()
        h.heartbeat.tryEmit(5L)
        runCurrent()
        assertEquals(3, h.emitPositionDurationCalls)
        h.bridge.stopExoTick()
        h.heartbeat.tryEmit(6L)
        runCurrent()
        assertEquals(3, h.emitPositionDurationCalls)
    }

    @Test
    fun `onEnded gates on exoActive, non-live, and reachedEnd`() = runTest {
        val h = Harness(this)
        h.duration.value = 100_000L
        h.position.value = 50_000L

        // Mid-film -> reachedEnd is false -> does not advance.
        h.bridge.onEnded()
        runCurrent()
        assertEquals(0, h.advanceNaturalEndCalls)

        // At end, but live -> ignored.
        h.position.value = 99_500L
        h.isLive = true
        h.bridge.onEnded()
        runCurrent()
        assertEquals(0, h.advanceNaturalEndCalls)

        // At end, non-live, but exo inactive -> ignored.
        h.isLive = false
        h.exoActive = false
        h.bridge.onEnded()
        runCurrent()
        assertEquals(0, h.advanceNaturalEndCalls)

        // At end, non-live, exo active -> advances.
        h.exoActive = true
        h.bridge.onEnded()
        runCurrent()
        assertEquals(1, h.advanceNaturalEndCalls)
    }

    @Test
    fun `onEnded integrates with recoveryCoordinator for stopAtItemEnd, episode queue, and archive`() = runTest {
        val h = Harness(this)
        val queueEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val archiveEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopsAtItemEnd = MutableStateFlow(false)
        val stoppedAtItemEnd = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        var stops = 0
        var nextCalls = 0
        val queue = PlaybackQueue(
            activeLocalFile = { null },
            currentUrl = { "https://example.com/ep1.mkv" },
            onLoadItem = {},
            onQueueItemChanged = {},
        )
        val binder = MpvSettingsBinder(
            context = app, settings = settings, connectivity = ConnectivityObserver(app),
            vodEngineStore = VodEngineStore(app, inert()), scope = this,
            directRender = MutableStateFlow(false), audioDelayMs = MutableStateFlow(0),
            seekStepMs = MutableStateFlow(10_000L), isInitialized = { true }, isLiveContent = { false },
            surfaceAttached = { true }, lowSpecDevice = { false }, playerBudget = { null },
            cacheTrimmed = { false }, item = { h.item }, exoActive = { h.exoActive }, exoEngine = { null },
            setUsedTrimmedProbe = {}, mpvAsync = {}, reloadCurrentInPlace = {}, rebuildExoInPlace = {},
            applyMpvVideoQuality = {}, resumeLiveOnNetworkBack = {},
        )
        val decodeRescue = MpvDecodeRescue(
            context = app, scope = this, settingsBinder = binder, buffering = h.buffering,
            position = h.position, isLiveContent = { false }, currentUrl = { "https://example.com/ep1.mkv" },
            loadGeneration = { h.gen }, load = { h.load }, item = { h.item }, lastVideoHeightPx = { 1080 },
            glUnsupported = { false }, currentMetaSnapshot = { h.currentMeta.value },
            resolutionLabel = { null }, loadUrl = { _, _, _, _, _ -> }, mpvAsync = {},
        )
        val recovery = MpvRecoveryCoordinator(
            context = app, scope = this, connectivity = ConnectivityObserver(app),
            diagnostics = PlayerDiagnostics(), settingsBinder = binder, decodeRescue = decodeRescue,
            queue = queue, isPlaying = h.isPlaying, position = h.position, duration = h.duration,
            buffering = h.buffering, error = h.error, errorInfo = MutableStateFlow(null),
            playbackStarted = MutableStateFlow(false), queueEnded = queueEnded, archiveEnded = archiveEnded,
            stopsAtItemEnd = stopsAtItemEnd, stoppedAtItemEnd = stoppedAtItemEnd,
            isLiveContent = { false }, currentUrl = { "https://example.com/ep1.mkv" },
            currentUserAgent = { null }, setCurrentUserAgent = {}, loadGeneration = { h.gen },
            load = { h.load }, item = { h.item }, isResolvingQueue = { false },
            currentMetaSnapshot = { h.currentMeta.value }, mediaSpec = { null },
            saveLocalPosition = {}, scheduleEofGrace = { _, _ -> }, cancelVideoCheck = {},
            fallbackToExoVod = { _, _ -> false }, hardReset = {}, loadUrl = { _, _, _, _, _ -> },
            reload = { _, _, _ -> }, reloadLive = { _, _ -> }, stop = { stops++ }, next = { nextCalls++ },
        )
        h.onAdvanceNaturalEnd = recovery::advanceAfterNaturalEnd

        val queueEvents = mutableListOf<Unit>()
        val archiveEvents = mutableListOf<Unit>()
        val sleepStopEvents = mutableListOf<Unit>()
        val j1 = launch { queueEnded.collect { queueEvents += it } }
        val j2 = launch { archiveEnded.collect { archiveEvents += it } }
        val j3 = launch { stoppedAtItemEnd.collect { sleepStopEvents += it } }
        runCurrent()

        h.duration.value = 100_000L
        h.position.value = 99_500L

        // 1. Episode queue with stopAtItemEnd = true suppresses auto-next and emits stoppedAtItemEnd.
        queue.prepareQueue(
            items = listOf(
                PlaylistItem("https://example.com/ep1.mkv", MediaMeta(title = "Ep 1")),
                PlaylistItem("https://example.com/ep2.mkv", MediaMeta(title = "Ep 2")),
            ),
            startIndex = 0,
            userAgent = null,
            preserveAudioOrder = false,
        )
        stopsAtItemEnd.value = true
        h.bridge.onEnded()
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        runCurrent()
        assertFalse(stopsAtItemEnd.value)
        assertEquals(0, stops)
        assertEquals(0, nextCalls)
        assertEquals(1, sleepStopEvents.size)

        // 2. Episode queue with stopAtItemEnd = false advances to next episode after DECODER_RELEASE_MS.
        h.bridge.onEnded()
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        runCurrent()
        assertEquals(1, nextCalls)

        // 3. Catch-up archive with no queue emits archiveEnded and never queueEnded.
        queue.clear()
        h.item.archiveThisItem = true
        h.bridge.onEnded()
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        runCurrent()
        assertEquals(1, archiveEvents.size)
        assertTrue(queueEvents.isEmpty())

        // 4. Single film (no queue, not an archive) does not emit queueEnded/archiveEnded or advance.
        h.item.archiveThisItem = false
        h.bridge.onEnded()
        advanceTimeBy(DECODER_RELEASE_MS + 10)
        runCurrent()
        assertEquals(1, nextCalls)
        assertEquals(1, archiveEvents.size)
        assertTrue(queueEvents.isEmpty())

        j1.cancel(); j2.cancel(); j3.cancel()
    }

    @Test
    fun `Exo-first VOD keeps SubtitleOutput None for 4K direct scan-out while subs are off and emits Cues in-place when selected`() = runTest {
        val h = Harness(this)
        h.item.exoVodFallback = true
        h.item.exoPrimaryThisItem = true
        val subText = MutableStateFlow<String?>(null)
        val output = ownTvSubtitleOutput(
            exoActive = h.bridge.exoActiveState,
            exoSubtitleOn = h.bridge.exoSubtitleOn,
            exoCues = h.bridge.exoCues,
            subText = subText,
        )

        h.bridge.markActive()
        assertEquals("4K direct scan-out requires SubtitleOutput.None when subtitles are off", SubtitleOutput.None, output.value)

        // Selecting an Arabic SRT or PGS track renders via SubtitleOutput.Cues without leaving ExoPlayer.
        val cue = Cue.Builder().setText("مرحبا بالعالم").build()
        h.bridge.onTextTracks(
            listOf(
                TrackOption(label = "Arabic SRT", id = 0, selected = true, image = false, lang = "ar", typeIndex = 0),
                TrackOption(label = "English PGS", id = 1, selected = false, image = true, lang = "en", typeIndex = 1),
            ),
        )
        h.bridge.onSubtitleSelected(true)
        h.bridge.onCues(listOf(cue))
        assertEquals(SubtitleOutput.Cues(listOf(cue)), output.value)

        // Turning subtitles off returns immediately to SubtitleOutput.None so zero overlay sits over SurfaceView.
        h.bridge.onSubtitleSelected(false)
        assertEquals(SubtitleOutput.None, output.value)
    }

    private inline fun <reified T : Any> inert(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T
}
