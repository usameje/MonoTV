package tv.own.owntv.player

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository
import java.lang.reflect.Proxy
import java.time.Duration

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveRecoveryLadderTest {

    private class FakePlayer {
        val calls = mutableListOf<String>()
        var playbackStateValue: Int = Player.STATE_BUFFERING

        val proxy: ExoPlayer = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { self, method, args ->
            when (method.name) {
                "equals" -> args?.get(0) === self
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "FakePlayer@${System.identityHashCode(this)}"
                "getPlaybackState" -> playbackStateValue
                "stop" -> { calls += "stop"; null }
                "prepare" -> { calls += "prepare"; null }
                "setMediaSource" -> { calls += "setMediaSource"; null }
                "setPlayWhenReady" -> { calls += "setPlayWhenReady"; null }
                "removeListener" -> { calls += "removeListener"; null }
                "release" -> { calls += "release"; null }
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    else -> null
                }
            }
        } as ExoPlayer
    }

    private fun httpError(statusCode: Int, url: String = "http://panel.example/live/1.ts"): PlaybackException {
        val cause = HttpDataSource.InvalidResponseCodeException(
            statusCode,
            null,
            null,
            emptyMap(),
            DataSpec(Uri.parse(url)),
            ByteArray(0),
        )
        return PlaybackException("HTTP $statusCode", cause, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
    }

    private fun errorOf(code: Int, message: String = "err", cause: Throwable? = null): PlaybackException =
        PlaybackException(message, cause, code)

    private class Harness(
        url: String = "http://panel.example/live/1.ts",
    ) {
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val connectivity = ConnectivityObserver(app)
        val streamingHttp = StreamingHttpClient(OkHttpClient())
        val handler = Handler(Looper.getMainLooper())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val flows = LiveEngineFlows()
        val session = LiveSessionState().apply { currentUrl = url }
        val fakePlayer = FakePlayer()

        var receivingDataValue = false

        val lifecycle: LiveExoLifecycle = LiveExoLifecycle(
            context = app,
            mainHandler = handler,
            fastStart = false,
            currentUrl = { session.currentUrl },
            currentTune = { session.tune },
            state = { flows.state },
            buffering = { flows.buffering },
            audioOnly = { flows.audioOnly },
            pictureAt = { flows.pictureAt },
            surfaceGeneration = { flows.surfaceGeneration },
            httpStack = { httpStack },
            settingsAndAudio = { settingsAndAudio },
            healthWatchdogs = { healthWatchdogs },
            listener = { observers.listener },
            analytics = { observers.analytics },
            onEnsureFpsMeasurement = {},
            onCancelOpenProgressStall = { healthWatchdogs.cancelOpenProgressStall() },
            onFailTerminally = { r, f -> ladder.failTerminally(r, f) },
            onRebuildDecoderAndSurface = { ladder.rebuildDecoderAndSurface() },
        ).apply {
            player = fakePlayer.proxy
        }

        val liveStreamInfo: LiveStreamInfo = LiveStreamInfo(
            player = { lifecycle.player },
            mainHandler = { handler },
            streamChips = { flows.streamChips },
            videoFps = { flows.videoFps },
            activeRoute = { session.activeRoute },
            tune = { session.tune },
            hwDecodingEnabled = { settingsAndAudio.hwDecodingEnabled },
            audioWatchdog = { healthWatchdogs.audioWatchdog },
            surroundMode = { settingsAndAudio.surroundMode },
            builtLoadControl = { settingsAndAudio.builtLoadControl },
            effectivePrerollSecs = { settingsAndAudio.effectivePrerollSecs() },
            prerollOverrideSecs = { settingsAndAudio.prerollOverrideSecs },
            currentUrl = { session.currentUrl },
            measuredStatsEnabled = { settingsAndAudio.measuredStatsEnabled },
            autoFrameRateEnabled = { lifecycle.autoFrameRateEnabled },
        )

        val httpStack: LiveHttpStack = LiveHttpStack(
            streamingHttp = streamingHttp,
            mainHandler = { handler },
            currentUrl = { session.currentUrl },
            currentTune = { session.tune },
            currentContentKey = { flows.currentMeta.value.contentKey },
            currentDrm = { session.currentDrm },
            currentManifestType = { session.currentManifestType },
            effectiveLiveBufferSecs = { settingsAndAudio.effectiveLiveBufferSecs() },
            activeRoute = { session.activeRoute },
            setActiveRoute = { session.activeRoute = it },
            isLiveContent = { true },
            preferSdr = { settingsAndAudio.preferSdr },
            connections = { lifecycle.connections },
            connectionOwner = { lifecycle.connectionOwner },
            load = { lifecycle.load },
            throughputTracker = { liveStreamInfo.throughputTracker },
            onResponseDeadlineMissed = { ladder.onResponseDeadlineMissed(it) },
            onFailTerminally = { r, f -> ladder.failTerminally(r, f) },
        )

        val settingsAndAudio: LiveSettingsAndAudio = LiveSettingsAndAudio(
            context = app,
            settingsRepo = settings,
            connectivityNow = connectivity,
            playbackPrefs = PlaybackPrefsStore(inert(), settings, inert()),
            player = { lifecycle.player },
            scope = { scope },
            currentUrl = { session.currentUrl },
            currentMeta = { flows.currentMeta },
            currentTune = { session.tune },
            engineId = { "test" },
            volume = { flows.volume },
            videoQualityPick = { flows.videoQualityPick },
            audioDelayMs = { flows.audioDelayMs },
            audioDelayRemembered = { flows.audioDelayRemembered },
            throughputTracker = { liveStreamInfo.throughputTracker },
            httpStack = { httpStack },
            prefsKey = { trackControls.prefsKey() },
            applyRememberedPrefs = { k, v -> trackControls.applyRememberedPrefs(k, v) },
            onResetWatchdogsAndReleasePlayer = {},
            onReplayAfterSettingChange = { _, _, _, _, _, _ -> },
        )

        val trackControls: LiveTrackControls = LiveTrackControls(
            playbackPrefs = PlaybackPrefsStore(inert(), settings, inert()),
            player = { lifecycle.player },
            surface = { lifecycle.surface },
            mainHandler = { handler },
            scope = { scope },
            currentUrl = { session.currentUrl },
            lastTunedUrl = { session.lastTunedUrl },
            currentMeta = { flows.currentMeta },
            currentTune = { session.tune },
            audioOnly = { flows.audioOnly },
            audioOnlyMedia = { flows.audioOnlyMedia },
            zoomMode = { flows.zoomMode },
            volume = { flows.volume },
            audioDelayRemembered = { flows.audioDelayRemembered },
            audioCount = { flows.audioCount },
            subCount = { flows.subCount },
            cues = { flows.cues },
            subtitleOn = { flows.subtitleOn },
            audioUnsupported = { flows.audioUnsupported },
            videoQualities = { flows.videoQualities },
            audioWatchdog = { healthWatchdogs.audioWatchdog },
            isMuted = { settingsAndAudio.muted },
            builtTunneled = { settingsAndAudio.builtTunneled },
            prefSubLang = { settingsAndAudio.prefSubLang },
            adjustVolume = {},
            applyAudioDelay = {},
            applyMute = {},
            ensureQualityPick = {},
        )

        val liveProviderBackOff: LiveProviderBackOff = LiveProviderBackOff(
            context = app,
            player = { lifecycle.player },
            mainHandler = { handler },
            currentUrl = { session.currentUrl },
            currentTune = { session.tune },
            state = { flows.state },
            isPlaying = { flows.isPlaying },
            buffering = { flows.buffering },
            error = { flows.error },
            errorInfo = { flows.errorInfo },
            providerBackOff = { flows.providerBackOff },
            onCancelOpenWatchdog = { healthWatchdogs.cancelOpenWatchdog() },
            onShowReopening = { ladder.showReopening() },
            onReopenLater = { p, u, m, d -> ladder.reopenLater(p, u, m, d) },
            onReopen = { p, u, m -> ladder.reopen(p, u, m) },
        )

        val healthWatchdogs: LiveHealthWatchdogs = LiveHealthWatchdogs(
            context = app,
            connectivity = connectivity,
            settingsScope = { settingsAndAudio.settingsScope },
            player = { lifecycle.player },
            mainHandler = { handler },
            currentUrl = { session.currentUrl },
            currentMeta = { flows.currentMeta },
            currentTune = { session.tune },
            state = { flows.state },
            buffering = { flows.buffering },
            error = { flows.error },
            errorInfo = { flows.errorInfo },
            stalledSinceMs = { flows.stalledSinceMs },
            audioOnly = { flows.audioOnly },
            noVideoDetected = { flows.noVideoDetected },
            smoothnessHint = { flows.smoothnessHint },
            startBuffer = lifecycle.startBuffer,
            pulse = { lifecycle.pulse },
            liveStreamInfo = { liveStreamInfo },
            settingsAndAudio = { settingsAndAudio },
            onReconnect = { r, imm -> ladder.reconnect(r, immediate = imm) },
            onFailLoad = { r -> ladder.failLoad(r) },
            onRebuildDecoderAndRetry = { ladder.rebuildDecoderAndRetry(it) },
            onRebuildDecoderAndSurface = { ladder.rebuildDecoderAndSurface() },
        )

        val ladder: LiveRecoveryLadder = LiveRecoveryLadder(
            context = app,
            diagnostics = quietDiagnostics(),
            mainHandler = handler,
            scope = { scope },
            flows = flows,
            session = session,
            reconnectUrlProvider = { null },
            receivingData = { receivingDataValue },
            lifecycle = { lifecycle },
            liveStreamInfo = { liveStreamInfo },
            httpStack = { httpStack },
            settingsAndAudio = { settingsAndAudio },
            trackControls = { trackControls },
            liveProviderBackOff = { liveProviderBackOff },
            healthWatchdogs = { healthWatchdogs },
        )

        val observers: LiveExoObservers = LiveExoObservers(
            mainHandler = handler,
            diagnostics = quietDiagnostics(),
            flows = flows,
            session = session,
            isLiveContent = true,
            lifecycle = { lifecycle },
            liveStreamInfo = { liveStreamInfo },
            httpStack = { httpStack },
            settingsAndAudio = { settingsAndAudio },
            trackControls = { trackControls },
            liveProviderBackOff = { liveProviderBackOff },
            healthWatchdogs = { healthWatchdogs },
            recoveryLadder = { ladder },
            onUpdateLivePicture = {},
        )

        fun close() {
            healthWatchdogs.cancelAll()
            liveProviderBackOff.cancelProviderBackOff()
            settingsAndAudio.cancelSettings()
            scope.cancel()
        }
    }

    private val harnesses = mutableListOf<Harness>()
    private fun harness(url: String = "http://panel.example/live/1.ts") = Harness(url).also { harnesses += it }

    @Before
    fun setUp() {
        LiveStreamQuirks.clearForTest()
    }

    @After
    fun tearDown() {
        harnesses.forEach { it.close() }
        harnesses.clear()
        LiveStreamQuirks.clearForTest()
    }

    @Test
    fun `start-failure rungs follow exact before, 429 backoff, after, and error priority`() {
        // 1. REDIRECT_HLS beats DROP_HOST_HLS_LESSON, SESSION_WAIT, and after-rungs.
        val h1 = harness()
        h1.session.tune.responseWasHls = true
        h1.session.tune.hlsFromHostLesson = true
        h1.session.tune.sessionLimitSeen = true
        h1.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(h1.session.tune.redirectedHlsRetryDone)
        assertTrue(h1.session.tune.forceHlsForCurrentLoad)
        assertFalse(h1.session.tune.hlsLessonIgnored)
        assertFalse(h1.session.tune.sessionLimitRetryDone)
        assertEquals(LivePreviewEngine.State.LOADING, h1.flows.state.value)

        // 2. DROP_HOST_HLS_LESSON beats REDIRECT_DASH and SESSION_WAIT.
        val h2 = harness()
        h2.session.tune.hlsFromHostLesson = true
        h2.session.tune.responseWasDash = true
        h2.session.tune.sessionLimitSeen = true
        h2.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertFalse(h2.session.tune.hlsFromHostLesson)
        assertTrue(h2.session.tune.hlsLessonIgnored)
        assertFalse(h2.session.tune.redirectedDashRetryDone)
        assertFalse(h2.session.tune.sessionLimitRetryDone)

        // 3. REDIRECT_DASH beats SESSION_WAIT.
        val h3 = harness()
        h3.session.tune.responseWasDash = true
        h3.session.tune.sessionLimitSeen = true
        h3.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(h3.session.tune.redirectedDashRetryDone)
        assertTrue(h3.session.tune.forceDashForCurrentLoad)
        assertFalse(h3.session.tune.sessionLimitRetryDone)

        // 4. SESSION_WAIT beats 429 provider back-off.
        val h4 = harness()
        h4.session.tune.sessionLimitSeen = true
        h4.session.tune.providerRetryAfterSecs = 5
        h4.observers.listener.onPlayerError(httpError(429))
        assertTrue(h4.session.tune.sessionLimitRetryDone)
        assertNull("429 back-off must not run when SESSION_WAIT matches", h4.flows.providerBackOff.value)

        // 5. 429 provider back-off runs between before() and after(), beating FALLBACK_USER_AGENT.
        val h5 = harness()
        h5.session.tune.providerRetryAfterSecs = 4
        h5.observers.listener.onPlayerError(httpError(429))
        assertEquals(4, h5.flows.providerBackOff.value?.secondsLeft)
        assertFalse(h5.session.tune.uaRetryDone)

        // 6. FALLBACK_USER_AGENT runs before ALT_FORMAT / DIRECT_SOURCE on identity refusal (403).
        val h6 = harness()
        h6.session.tunedDirectSource = "http://direct.example/live/1.ts"
        h6.observers.listener.onPlayerError(httpError(403))
        assertTrue(h6.session.tune.uaRetryDone)
        assertEquals(HttpClient.FALLBACK_USER_AGENT, h6.httpStack.currentUa)
        assertFalse(h6.session.tune.altFormatRetryDone)
        assertFalse(h6.session.tune.directSourceRetryDone)

        // 7. DECODER_EXHAUSTED fails load with DecoderExhausted rather than rebuilding.
        val h7 = harness()
        val exhaustedCause = IllegalStateException("no more instances available")
        h7.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, cause = exhaustedCause))
        assertEquals(0, h7.session.tune.decoderRebuilds)
        assertTrue(h7.session.tune.gaveUp)
        assertEquals(LivePreviewEngine.State.ERROR, h7.flows.state.value)
        assertEquals(PlaybackFailure.DecoderExhausted, h7.flows.error.value)

        // 8. REBUILD_DECODER runs before ALT_FORMAT / DIRECT_SOURCE on non-exhausted decoder failure.
        val h8 = harness()
        h8.session.tunedDirectSource = "http://direct.example/live/1.ts"
        h8.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertEquals(1, h8.session.tune.decoderRebuilds)
        assertEquals(1, h8.flows.surfaceGeneration.value)
        assertTrue(h8.lifecycle.awaitingFreshSurface)
        assertFalse(h8.session.tune.altFormatRetryDone)
        assertFalse(h8.session.tune.directSourceRetryDone)

        // 9. ALT_FORMAT runs before DIRECT_SOURCE on format failure.
        val h9 = harness("http://panel.example/live/1.ts")
        h9.session.tunedDirectSource = "http://direct.example/live/1.ts"
        h9.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(h9.session.tune.altFormatRetryDone)
        assertEquals("http://panel.example/live/1.m3u8", h9.session.currentUrl)
        assertFalse(h9.session.tune.directSourceRetryDone)

        // 10. DIRECT_SOURCE runs as the last rung before failing to ERROR.
        val h10 = harness("http://panel.example/live/1.ts")
        h10.session.tune.altFormatRetryDone = true
        h10.session.tunedDirectSource = "http://direct.example/live/1.ts"
        h10.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(h10.session.tune.directSourceRetryDone)
        assertEquals("http://direct.example/live/1.ts", h10.session.currentUrl)
        assertEquals(LivePreviewEngine.State.LOADING, h10.flows.state.value)

        // 11. All rungs spent → surfaces State.ERROR with error and errorInfo.
        val h11 = harness()
        h11.session.tune.altFormatRetryDone = true
        h11.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertEquals(LivePreviewEngine.State.ERROR, h11.flows.state.value)
        assertFalse(h11.flows.isPlaying.value)
        assertFalse(h11.flows.buffering.value)
        assertNotNull(h11.flows.error.value)
        assertNotNull(h11.flows.errorInfo.value)
    }

    @Test
    fun `reconnectPending prevents double reconnect on onPlayerError followed by STATE_IDLE`() {
        val h = harness()
        h.session.tune.hasPlayed = true
        h.flows.state.value = LivePreviewEngine.State.PLAYING

        h.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(1, h.session.tune.retryCount)
        assertTrue(h.session.tune.reconnectPending)
        val firstReload = h.ladder.pendingReload
        assertNotNull(firstReload)

        // ExoPlayer commonly fires STATE_IDLE right after onPlayerError for the same failure.
        h.observers.listener.onPlaybackStateChanged(Player.STATE_IDLE)
        assertEquals("STATE_IDLE must not burn a second reconnect attempt", 1, h.session.tune.retryCount)
        assertTrue(h.session.tune.reconnectPending)
        assertTrue(h.flows.buffering.value)
        assertEquals(firstReload, h.ladder.pendingReload)

        // A second non-answer error while reconnectPending is true also must not double-fire.
        h.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(1, h.session.tune.retryCount)
    }

    @Test
    fun `answer after outage pulls pending reconnect reload forward immediately`() {
        val h = harness()
        h.session.tune.hasPlayed = true
        h.flows.state.value = LivePreviewEngine.State.PLAYING

        h.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(1, h.session.tune.retryCount)
        assertTrue(h.session.tune.reconnectPending)
        assertNotNull(h.ladder.pendingReload)

        // An HTTP response or BEHIND_LIVE_WINDOW proves the network returned: pull pendingReload forward now.
        h.observers.listener.onPlayerError(errorOf(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
        shadowOf(Looper.getMainLooper()).idle()

        assertNull("pulled-forward reload must have executed", h.ladder.pendingReload)
        assertFalse(h.session.tune.reconnectPending)
        assertEquals(1, h.session.tune.retryCount)
        assertTrue("reprepare must have run on pulled-forward reload", "prepare" in h.fakePlayer.calls)
    }

    @Test
    fun `stoppingIntentionally suppresses reconnect on STATE_IDLE`() {
        val h = harness()
        h.session.tune.hasPlayed = true
        h.session.tune.stoppingIntentionally = true
        h.flows.buffering.value = true

        h.observers.listener.onPlaybackStateChanged(Player.STATE_IDLE)

        assertFalse(h.session.tune.stoppingIntentionally)
        assertFalse(h.flows.buffering.value)
        assertEquals(0, h.session.tune.retryCount)
        assertFalse(h.session.tune.reconnectPending)
    }

    @Test
    fun `failLoad stops active player, clears back-off, and respects ladderSpent bounds`() {
        val h = harness()
        h.fakePlayer.playbackStateValue = Player.STATE_READY
        h.session.tune.answered = true
        h.session.tune.providerRetryAfterSecs = 5
        assertTrue(h.liveProviderBackOff.maybeBackOffForProvider(httpError(429)))

        h.ladder.failLoad("stream broken")

        assertTrue(h.session.tune.gaveUp)
        assertNull(h.flows.providerBackOff.value)
        assertEquals(LivePreviewEngine.State.ERROR, h.flows.state.value)
        assertTrue(h.session.tune.stoppingIntentionally)
        assertTrue("stop" in h.fakePlayer.calls)

        // ladderSpent triggers at MAX_RECONNECTS or RECONNECT_GIVE_UP_MS.
        val h2 = harness()
        assertFalse(h2.ladder.ladderSpent(10_000L))
        h2.session.tune.retryCount = LivePreviewPolicies.MAX_RECONNECTS
        assertTrue(h2.ladder.ladderSpent(10_000L))

        val h3 = harness()
        h3.session.tune.failingSinceMs = 1_000L
        assertFalse(h3.ladder.ladderSpent(1_000L + LivePreviewPolicies.RECONNECT_GIVE_UP_MS - 1))
        assertTrue(h3.ladder.ladderSpent(1_000L + LivePreviewPolicies.RECONNECT_GIVE_UP_MS))

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
    }
}
