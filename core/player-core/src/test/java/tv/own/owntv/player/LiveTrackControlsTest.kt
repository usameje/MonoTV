package tv.own.owntv.player

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository
import java.lang.reflect.Proxy
import java.time.Duration

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveTrackControlsTest {

    private var savedFailedThisSession = Tunneling.failedThisSession
    private val scopesToCancel = mutableListOf<CoroutineScope>()
    private val settingsToCancel = mutableListOf<LiveSettingsAndAudio>()

    @After
    fun tearDown() {
        Tunneling.failedThisSession = savedFailedThisSession
        settingsToCancel.forEach { it.cancelSettings() }
        scopesToCancel.forEach { it.cancel() }
    }

    private class FakePlayerState {
        var volume: Float = 1f
        var playbackState: Int = Player.STATE_READY
        var params: TrackSelectionParameters = TrackSelectionParameters.DEFAULT
        var clearedSurfaceCount: Int = 0
        val callOrder = mutableListOf<String>()
    }

    private fun fakePlayer(state: FakePlayerState): ExoPlayer =
        Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { _, method, args ->
            when (method.name) {
                "setVolume" -> { state.volume = args[0] as Float; null }
                "getVolume" -> state.volume
                "getTrackSelectionParameters" -> state.params
                "setTrackSelectionParameters" -> {
                    state.callOrder += "setTrackSelectionParameters"
                    state.params = args[0] as TrackSelectionParameters
                    null
                }
                "getAudioSessionId" -> C.AUDIO_SESSION_ID_UNSET
                "getPlaybackState" -> state.playbackState
                "clearVideoSurface" -> {
                    state.callOrder += "clearVideoSurface"
                    state.clearedSurfaceCount++
                    null
                }
                "setVideoSurface" -> {
                    state.callOrder += "setVideoSurface"
                    null
                }
                "isTunnelingEnabled" -> false
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    else -> null
                }
            }
        } as ExoPlayer

    private fun newSettingsAndAudio(
        player: ExoPlayer? = null,
        tune: TuneState = TuneState(),
    ): LiveSettingsAndAudio {
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scopesToCancel += it }
        val prefs = PlaybackPrefsStore(inert(), settings, inert())
        val httpStack = LiveHttpStack(
            streamingHttp = StreamingHttpClient(OkHttpClient()),
            mainHandler = { Handler(Looper.getMainLooper()) },
            currentUrl = { "http://panel.example/live/1.ts" },
            currentTune = { tune },
            currentContentKey = { "live:1" },
            currentDrm = { null },
            currentManifestType = { null },
            effectiveLiveBufferSecs = { null },
            activeRoute = { StreamRoute.PROGRESSIVE },
            setActiveRoute = {},
            isLiveContent = { true },
            preferSdr = { false },
            connections = { LiveConnections(log = {}, nowMs = { 0L }) },
            connectionOwner = { LiveConnections.Owner() },
            load = { LiveConnections.Load() },
            throughputTracker = { ThroughputTracker() },
            onResponseDeadlineMissed = {},
            onFailTerminally = { _, _ -> },
        )
        return LiveSettingsAndAudio(
            context = app,
            settingsRepo = settings,
            connectivityNow = ConnectivityObserver(app),
            playbackPrefs = prefs,
            player = { player },
            scope = { scope },
            currentUrl = { "http://panel.example/live/1.ts" },
            currentMeta = { MutableStateFlow(MediaMeta()) },
            currentTune = { tune },
            engineId = { "test" },
            volume = { MutableStateFlow(100) },
            videoQualityPick = { MutableStateFlow(null) },
            audioDelayMs = { MutableStateFlow(0) },
            audioDelayRemembered = { MutableStateFlow(false) },
            throughputTracker = { ThroughputTracker() },
            httpStack = { httpStack },
            prefsKey = { "live:1" },
            applyRememberedPrefs = { _, _ -> },
            onResetWatchdogsAndReleasePlayer = {},
            onReplayAfterSettingChange = { _, _, _, _, _, _ -> },
        ).also { settingsToCancel += it }
    }

    private fun newTrackControls(
        player: ExoPlayer? = null,
        surface: () -> Surface? = { null },
        tune: TuneState = TuneState(),
        currentUrl: () -> String? = { "http://panel.example/live/1.ts" },
        audioOnly: MutableStateFlow<Boolean> = MutableStateFlow(false),
        audioOnlyMedia: MutableStateFlow<Boolean> = MutableStateFlow(false),
    ): LiveTrackControls {
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scopesToCancel += it }
        val prefs = PlaybackPrefsStore(inert(), settings, inert())
        val handler = Handler(Looper.getMainLooper())
        return LiveTrackControls(
            playbackPrefs = prefs,
            player = { player },
            surface = surface,
            mainHandler = { handler },
            scope = { scope },
            currentUrl = currentUrl,
            lastTunedUrl = currentUrl,
            currentMeta = { MutableStateFlow(MediaMeta()) },
            currentTune = { tune },
            audioOnly = { audioOnly },
            audioOnlyMedia = { audioOnlyMedia },
            zoomMode = { MutableStateFlow(ZoomMode.FIT) },
            volume = { MutableStateFlow(100) },
            audioDelayRemembered = { MutableStateFlow(false) },
            audioCount = { MutableStateFlow(0) },
            subCount = { MutableStateFlow(0) },
            cues = { MutableStateFlow(emptyList()) },
            subtitleOn = { MutableStateFlow(false) },
            audioUnsupported = { MutableStateFlow(false) },
            videoQualities = { MutableStateFlow(emptyList()) },
            audioWatchdog = { AudioWatchdog() },
            isMuted = { false },
            builtTunneled = { false },
            prefSubLang = { "" },
            adjustVolume = {},
            applyAudioDelay = {},
            applyMute = {},
            ensureQualityPick = {},
        )
    }

    // --- Mute / passthrough track-disable rule ---

    @Test
    fun `muted stream with video disables audio track for passthrough-safe mute`() {
        val state = FakePlayerState()
        val tune = TuneState(hasVideoTrack = true, hasAudioTrack = true)
        val sa = newSettingsAndAudio(player = fakePlayer(state), tune = tune)

        sa.muted = true
        sa.applyMute(force = true)

        assertEquals(0f, state.volume, 0f)
        assertTrue(sa.audioTrackDisabled)
        assertTrue(C.TRACK_TYPE_AUDIO in state.params.disabledTrackTypes)
    }

    @Test
    fun `muted audio-only radio keeps audio track enabled with volume 0`() {
        val state = FakePlayerState()
        val tune = TuneState(hasVideoTrack = false, hasAudioTrack = true)
        val sa = newSettingsAndAudio(player = fakePlayer(state), tune = tune)

        sa.muted = true
        sa.applyMute(force = true)

        assertEquals(0f, state.volume, 0f)
        assertFalse(sa.audioTrackDisabled)
        assertFalse(C.TRACK_TYPE_AUDIO in state.params.disabledTrackTypes)
    }

    @Test
    fun `unmuting re-enables audio track and restores unity player volume`() {
        val state = FakePlayerState()
        val tune = TuneState(hasVideoTrack = true, hasAudioTrack = true)
        val sa = newSettingsAndAudio(player = fakePlayer(state), tune = tune)

        sa.muted = true
        sa.applyMute(force = true)
        assertTrue(C.TRACK_TYPE_AUDIO in state.params.disabledTrackTypes)

        sa.muted = false
        sa.applyMute()

        assertEquals(1f, state.volume, 0f)
        assertFalse(sa.audioTrackDisabled)
        assertFalse(C.TRACK_TYPE_AUDIO in state.params.disabledTrackTypes)
    }

    // --- Tunneling gating ---

    @Test
    fun `wantTunneling requires setting, tunnelingAllowed, and no session failure`() {
        val sa = newSettingsAndAudio()
        Tunneling.failedThisSession = false

        sa.tunneledSetting = false
        sa.setTunnelingAllowed(true)
        assertFalse(sa.wantTunneling())

        sa.tunneledSetting = true
        sa.setTunnelingAllowed(false)
        assertFalse(sa.wantTunneling())

        sa.setTunnelingAllowed(true)
        Tunneling.failedThisSession = true
        assertFalse(sa.wantTunneling())

        Tunneling.failedThisSession = false
        assertEquals(Tunneling.supported, sa.wantTunneling())
    }

    // --- audioOnlyMedia classification timing guard ---

    @Test
    fun `audioOnlyMedia waits for confirmation window before marking radio stream`() {
        val state = FakePlayerState().apply { playbackState = Player.STATE_READY }
        val tune = TuneState(hasAudioTrack = true, hasVideoTrack = false)
        val audioOnlyMedia = MutableStateFlow(false)
        val tc = newTrackControls(player = fakePlayer(state), tune = tune, audioOnlyMedia = audioOnlyMedia)

        tc.updateAudioOnlyClassification()
        assertFalse("must not flash immediately", audioOnlyMedia.value)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LivePreviewPolicies.AUDIO_ONLY_CONFIRM_MS - 1))
        assertFalse("must still wait before full window", audioOnlyMedia.value)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
        assertTrue("confirmed after AUDIO_ONLY_CONFIRM_MS", audioOnlyMedia.value)
    }

    @Test
    fun `audioOnlyMedia stays false if video arrives or audio-only mode starts before confirmation`() {
        val state = FakePlayerState().apply { playbackState = Player.STATE_READY }
        val tune = TuneState(hasAudioTrack = true, hasVideoTrack = false)
        val audioOnly = MutableStateFlow(false)
        val audioOnlyMedia = MutableStateFlow(false)
        val tc = newTrackControls(
            player = fakePlayer(state),
            tune = tune,
            audioOnly = audioOnly,
            audioOnlyMedia = audioOnlyMedia,
        )

        tc.updateAudioOnlyClassification()
        // Video track arrives mid-window
        tune.hasVideoTrack = true
        tc.updateAudioOnlyClassification()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LivePreviewPolicies.AUDIO_ONLY_CONFIRM_MS))
        assertFalse(audioOnlyMedia.value)

        // Radio stream, but user enters Audio Mode before confirmation
        tune.hasVideoTrack = false
        tc.updateAudioOnlyClassification()
        tc.enterAudioOnly()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LivePreviewPolicies.AUDIO_ONLY_CONFIRM_MS))
        assertFalse(audioOnlyMedia.value)
        assertTrue(C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)

        tc.exitAudioOnly()
        assertFalse(audioOnly.value)
        assertTrue("video stays disabled until a surface attaches", C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)

        tc.onSurfaceAttached()
        assertFalse(C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)
    }

    @Test
    fun `exitAudioOnly binds surface before re-enabling video track and defers when surface is null`() {
        val state = FakePlayerState()
        val audioOnly = MutableStateFlow(false)
        var attached: Surface? = null
        val tc = newTrackControls(
            player = fakePlayer(state),
            surface = { attached },
            audioOnly = audioOnly,
        )

        // Leave Audio Mode while surface is unmounted: video must stay disabled until surface attaches.
        tc.enterAudioOnly()
        assertTrue(C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)
        tc.onSurfaceAttached()
        assertTrue("onSurfaceAttached while still audio-only must keep video off", C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)

        tc.exitAudioOnly()
        assertFalse(audioOnly.value)
        assertTrue(C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)

        tc.onSurfaceAttached()
        assertFalse(C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)

        // When a surface is already attached, exitAudioOnly binds the surface BEFORE re-enabling video.
        val surface = Surface(SurfaceTexture(0))
        try {
            attached = surface
            tc.enterAudioOnly()
            state.callOrder.clear()

            tc.exitAudioOnly()

            assertFalse(C.TRACK_TYPE_VIDEO in state.params.disabledTrackTypes)
            assertEquals(listOf("setVideoSurface", "setTrackSelectionParameters"), state.callOrder)
        } finally {
            surface.release()
        }
    }
}
