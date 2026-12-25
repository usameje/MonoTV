package tv.own.owntv.player

import android.content.ComponentCallbacks2
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Contract tests for Step 20's unified [PlaybackEngine] interface across [OwnTVPlayer],
 * [LivePreviewEngine], [PlaybackEngines], and [PlaybackSession].
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackEngineContractTest {

    @Test
    fun `OwnTVPlayer subtitleOutput transitions preserve SubtitleOutput None for 4K direct scan-out`() {
        val exoActive = MutableStateFlow(false)
        val exoSubOn = MutableStateFlow(false)
        val exoCues = MutableStateFlow<List<Cue>>(emptyList())
        val subText = MutableStateFlow<String?>(null)
        val output = ownTvSubtitleOutput(exoActive, exoSubOn, exoCues, subText)

        // Default / GL mode: None (never mounts an overlay over SurfaceView).
        assertEquals(SubtitleOutput.None, output.value)

        // Direct mpv text subtitle line.
        subText.value = "Hello world"
        assertEquals(SubtitleOutput.Text("Hello world"), output.value)

        // ExoPlayer handoff with subtitles OFF: must emit None (never Cues(emptyList())).
        exoActive.value = true
        exoSubOn.value = false
        assertEquals(SubtitleOutput.None, output.value)

        // ExoPlayer handoff with subtitles ON: emits Cues.
        val cue = Cue.Builder().setText("Image or text cue").build()
        exoSubOn.value = true
        exoCues.value = listOf(cue)
        assertEquals(SubtitleOutput.Cues(listOf(cue)), output.value)

        // Disabling subtitles returns to None.
        exoSubOn.value = false
        assertEquals(SubtitleOutput.None, output.value)

        // Returning to mpv with subText cleared stays None.
        exoActive.value = false
        subText.value = null
        assertEquals(SubtitleOutput.None, output.value)
    }

    @Test
    fun `liveSubtitleOutput emits None whenever subtitleOn is false`() {
        val subtitleOn = MutableStateFlow(false)
        val cues = MutableStateFlow<List<Cue>>(emptyList())
        val output = liveSubtitleOutput(subtitleOn, cues)

        assertEquals(SubtitleOutput.None, output.value)

        val cue = Cue.Builder().setText("Live CC").build()
        cues.value = listOf(cue)
        // Even if stale cues exist while subtitleOn is false, overlay remains unmounted.
        assertEquals(SubtitleOutput.None, output.value)

        subtitleOn.value = true
        assertEquals(SubtitleOutput.Cues(listOf(cue)), output.value)

        subtitleOn.value = false
        assertEquals(SubtitleOutput.None, output.value)
    }

    @Test
    fun `OwnTVPlayer implements PlaybackEngine playbackState, subtitleOutput, backendLabel, and subtitleHooks`() {
        val h = MpvHarness()
        val engine: PlaybackEngine = h.player

        assertEquals(PlaybackState.IDLE, engine.playbackState.value)
        assertEquals(SubtitleOutput.None, engine.subtitleOutput.value)
        assertEquals("MPV", engine.backendLabel.value)
        @Suppress("DEPRECATION")
        assertEquals("MPV", engine.engineChip.value)
        assertTrue(engine.audioDelayAvailable())
        assertFalse(engine.canTogglePlaybackBackend())

        var vodLoadedCount = 0
        val activeSubs = mutableListOf<String?>()
        val delayChanges = mutableListOf<Int>()
        engine.subtitleHooks = object : SubtitleHooks {
            override fun onVodFileLoaded() { vodLoadedCount++ }
            override fun onActiveSubtitleChanged(identity: String?) { activeSubs += identity }
            override fun onSubtitleDelayUserChange(offsetMs: Int) { delayChanges += offsetMs }
        }

        engine.play(
            PlaybackRequest(
                url = "http://panel.test/movie/1.mkv",
                meta = MediaMeta(title = "Dune", contentKey = "1:MOVIE:1"),
                isLive = false,
            ),
        )
        h.settle()
        assertEquals(PlaybackState.LOADING, engine.playbackState.value)
        assertTrue(engine.canTogglePlaybackBackend())

        h.opened(positionSecs = 5, durationSecs = 600)
        assertEquals(PlaybackState.PLAYING, engine.playbackState.value)
        assertEquals(1, vodLoadedCount)

        h.core.property("sub-text", "Line one")
        h.settle()
        assertEquals(SubtitleOutput.Text("Line one"), engine.subtitleOutput.value)

        h.core.property("sub-text", "")
        h.settle()
        assertEquals(SubtitleOutput.None, engine.subtitleOutput.value)

        engine.adjustSubtitleDelay(250)
        assertEquals(listOf(250), delayChanges)

        h.core.property("paused-for-cache", true)
        h.settle()
        assertEquals(PlaybackState.LOADING, engine.playbackState.value)

        h.core.property("paused-for-cache", false)
        h.settle()
        assertEquals(PlaybackState.PLAYING, engine.playbackState.value)

        engine.stop()
        h.settle()
        assertEquals(PlaybackState.IDLE, engine.playbackState.value)

        engine.play(PlaybackRequest(url = "http://panel.test/live/1.ts", isLive = true))
        h.settle()
        assertEquals(PlaybackState.LOADING, engine.playbackState.value)

        engine.abandon("ladder gave up")
        h.settle()
        assertEquals(PlaybackState.ERROR, engine.playbackState.value)

        // Legacy forwarding wrapper delegates to OwnTVPlayer's PlaybackEngine implementation.
        @Suppress("DEPRECATION")
        val wrapped: PlaybackEngine = MpvPlaybackEngine(h.player)
        assertEquals(engine.backendLabel.value, wrapped.backendLabel.value)
        assertEquals(engine.playbackState.value, wrapped.playbackState.value)
        assertEquals(engine.subtitleOutput.value, wrapped.subtitleOutput.value)
        assertTrue(wrapped.audioDelayAvailable())
    }

    @Test
    fun `ownTvPlaybackState maps Exo handoff buffering and playing cleanly`() {
        assertEquals(
            PlaybackState.LOADING,
            resolveOwnTvPlaybackState(error = null, active = true, buffering = true, playbackStarted = false, exoActive = true),
        )
        assertEquals(
            PlaybackState.PLAYING,
            resolveOwnTvPlaybackState(error = null, active = true, buffering = false, playbackStarted = false, exoActive = true),
        )
        assertEquals(
            PlaybackState.ERROR,
            resolveOwnTvPlaybackState(
                error = PlaybackFailure.ExoPlay("404"),
                active = false,
                buffering = false,
                playbackStarted = false,
                exoActive = false,
            ),
        )
    }

    @Test
    fun `LivePreviewEngine implements PlaybackEngine and maps State to PlaybackState`() {
        assertEquals(PlaybackState.IDLE, LivePreviewEngine.State.IDLE.toPlaybackState())
        assertEquals(PlaybackState.LOADING, LivePreviewEngine.State.LOADING.toPlaybackState())
        assertEquals(PlaybackState.PLAYING, LivePreviewEngine.State.PLAYING.toPlaybackState())
        assertEquals(PlaybackState.ERROR, LivePreviewEngine.State.ERROR.toPlaybackState())

        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val live = LivePreviewEngine(
            context = app,
            streamingHttp = StreamingHttpClient(OkHttpClient()),
            diagnostics = quietDiagnostics(),
            settings = settings,
            connectivity = ConnectivityObserver(app),
            playbackPrefs = PlaybackPrefsStore(inert(), settings, inert()),
        )
        try {
            val engine: PlaybackEngine = live
            assertEquals(PlaybackState.IDLE, engine.playbackState.value)
            assertEquals(SubtitleOutput.None, engine.subtitleOutput.value)
            assertEquals("EXO", engine.backendLabel.value)
            @Suppress("DEPRECATION")
            assertEquals("EXO", engine.engineChip.value)
            assertTrue(engine.isLiveContent)
            assertFalse(engine.hasActiveStream)
            assertFalse(engine.canTogglePlaybackBackend())
            assertEquals(live.surfaceGeneration.value, engine.surfaceResetToken.value)
        } finally {
            live.release()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun `PlaybackEngines forwards memory pressure and lifecycle across PlaybackEngine instances`() {
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val primary = RecordingEngine()
        val live = RecordingEngine()
        val pool = LiveEnginePool {
            LivePreviewEngine(
                context = app,
                streamingHttp = StreamingHttpClient(OkHttpClient()),
                diagnostics = quietDiagnostics(),
                settings = settings,
                connectivity = ConnectivityObserver(app),
                playbackPrefs = PlaybackPrefsStore(inert(), settings, inert()),
            )
        }
        val engines = PlaybackEngines(app, primary, live, pool)

        // LOW forwards critical=false to both engines.
        engines.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(listOf(false), primary.memoryPressures)
        assertEquals(listOf(false), live.memoryPressures)

        // CRITICAL forwards critical=true to both engines.
        engines.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(listOf(false, true), primary.memoryPressures)
        assertEquals(listOf(false, true), live.memoryPressures)

        // UI_HIDDEN is ignored.
        engines.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(2, primary.memoryPressures.size)
        assertEquals(2, live.memoryPressures.size)

        engines.onAppBackgrounded()
        engines.onAppForegrounded()
        engines.discardBackgroundRestore()
        engines.stopAll()

        assertEquals(listOf("bg", "fg", "discard", "stop"), primary.lifecycle)
        assertEquals(listOf("bg", "fg", "discard", "stop"), live.lifecycle)
    }

    @Test
    fun `PlaybackSession attaches OwnTVPlayer directly as PlaybackEngine`() {
        val h = MpvHarness()
        val session = PlaybackSession(h.app)
        assertFalse(session.active.value)
        session.attach(h.player)
        assertTrue(session.active.value)
        session.attach(null)
        assertFalse(session.active.value)
    }

    @Test
    @Suppress("DEPRECATION")
    fun `TrackOption id and deprecated mpvId alias agree`() {
        val track = TrackOption(label = "English", id = 7, selected = true, lang = "en")
        assertEquals(7, track.id)
        assertEquals(7, track.mpvId)
    }

    private class RecordingEngine : PlaybackEngine {
        val memoryPressures = mutableListOf<Boolean>()
        val lifecycle = mutableListOf<String>()

        override val isPlaying = MutableStateFlow(false)
        override val buffering = MutableStateFlow(false)
        override val error = MutableStateFlow<PlaybackFailure?>(null)
        override val currentMeta = MutableStateFlow(MediaMeta())
        override val isLiveContent = false
        override val videoRes = MutableStateFlow<String?>(null)
        override val volume = MutableStateFlow(100)
        override val zoomMode = MutableStateFlow(ZoomMode.FIT)
        override val audioCount = MutableStateFlow(0)
        override val subCount = MutableStateFlow(0)

        override fun onMemoryPressure(critical: Boolean) { memoryPressures += critical }
        override fun onAppBackgrounded() { lifecycle += "bg" }
        override fun onAppForegrounded() { lifecycle += "fg" }
        override fun discardBackgroundRestore() { lifecycle += "discard" }
        override fun stop() { lifecycle += "stop" }

        override fun togglePlayPause() {}
        override fun setZoomMode(mode: ZoomMode) {}
        override fun adjustVolume(delta: Int) {}
        override fun toggleMute() {}
        override fun retry() {}
        override fun selectAudio(id: Int) {}
        override fun selectSubtitle(id: Int) {}
        override fun disableSubtitles() {}
        override fun audioTracks(): List<TrackOption> = emptyList()
        override fun textTracks(): List<TrackOption> = emptyList()
    }
}
