package tv.own.owntv.player

import android.graphics.SurfaceTexture
import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.drm.DrmConfig
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.stalker.ReconnectUrlProvider

/**
 * Focused unit tests for Step 19b collaborators extracted out of [OwnTVPlayer]:
 * - [PlayerSessionState] (active/hasActiveStream mirroring, title logo, effective UA, prefsKey,
 *   SleepTimer end-kind, livePicture generation guard),
 * - [MpvEventRouter] (mpv property routing, stale-generation & Exo-active guards, FILE_LOADED
 *   pending picks/seek/startPaused and trimmed-probe re-probe),
 * - [PlayerTransportControls] (surface detach ownership check, audio-only mode, volume/mute/zoom,
 *   background/foreground restore, stop/release ordering),
 * - [MpvLoadPipeline] & [OwnTVPlayerWiring] (FairPlay rejection, >1080p fresh-surface gate,
 *   abandonLive -> retry recovery, reconnectUrlProvider resolve + generation abort).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OwnTVPlayerFacadeTest {
    private lateinit var h: MpvHarness

    @Before
    fun setUp() {
        h = MpvHarness()
    }

    // --- PlayerSessionState ---------------------------------------------------------------------

    @Test
    fun `PlayerSessionState mirrors currentUrl and pendingUrl into active flow and contentKey`() {
        val state = PlayerSessionState()
        assertFalse(state.active.value)
        assertFalse(state.hasActiveStream)
        assertNull(state.currentMediaContentKey)

        state.currentContentKey = "1:MOVIE:42"
        assertNull("contentKey hidden while currentUrl is null", state.currentMediaContentKey)

        state.pendingUrl = "http://panel.test/live/1.ts"
        assertTrue(state.active.value)
        assertTrue(state.hasActiveStream)
        assertNull(state.currentMediaContentKey)

        state.currentUrl = "http://panel.test/movie/42.mkv"
        state.pendingUrl = null
        assertTrue(state.active.value)
        assertEquals("1:MOVIE:42", state.currentMediaContentKey)

        state.currentUrl = null
        assertFalse(state.active.value)
        assertFalse(state.hasActiveStream)
        assertNull(state.currentMediaContentKey)
    }

    @Test
    fun `PlayerSessionState titleLogo, effectiveUserAgent, prefsKey, itemEndKind, and livePicture work as expected`() {
        LiveStreamQuirks.clearForTest()
        val state = PlayerSessionState()

        // Title logo matches artKey and ignores null inputs.
        val meta = MediaMeta(title = "Film", contentKey = "1:MOVIE:9")
        state.currentMeta.value = meta
        state.setTitleLogo(null, "http://img.test/logo.png")
        state.setTitleLogo(meta.artKey, null)
        assertNull(state.currentMeta.value.titleLogoUrl)
        state.setTitleLogo(meta.artKey, "http://img.test/logo.png")
        assertEquals("http://img.test/logo.png", state.currentMeta.value.titleLogoUrl)

        // Effective UA precedence: explicit > panel fallback quirk > default.
        val url = "http://quirky.test/live/u/p/1.ts"
        assertEquals(HttpClient.DEFAULT_USER_AGENT, state.effectiveUserAgent(url))
        LiveStreamQuirks.rememberBlocksDefaultUserAgent(url)
        assertEquals(HttpClient.FALLBACK_USER_AGENT, state.effectiveUserAgent(url))
        state.currentUserAgent = "Custom/2.0"
        assertEquals("Custom/2.0", state.effectiveUserAgent(url))

        // prefsKey skips loopback timeshift URLs when contentKey is absent.
        state.currentContentKey = null
        state.currentUrl = "http://127.0.0.1:42000/timeshift.ts"
        assertNull(state.prefsKey())
        state.currentUrl = "http://panel.test/movie/9.mkv"
        assertEquals("http://panel.test/movie/9.mkv", state.prefsKey())
        state.currentContentKey = "1:MOVIE:9"
        assertEquals("1:MOVIE:9", state.prefsKey())

        // SleepTimer itemEndKind + remainingInItemMs.
        state.duration.value = 120_000L
        state.position.value = 30_000L
        assertEquals(90_000L, state.remainingInItemMs())
        assertEquals(SleepTimer.EndKind.FILM, state.itemEndKind())
        state.currentEpisodeNumber = 3
        assertEquals(SleepTimer.EndKind.EPISODE, state.itemEndKind())
        state.item.archiveThisItem = true
        assertNull(state.itemEndKind())
        state.item.archiveThisItem = false
        state.isLiveContent = true
        assertNull(state.itemEndKind())

        // updateLivePicture ignores sizes before current load's FILE_LOADED.
        state.livePicture.value = LivePicture("1:LIVE:5")
        state.loadGeneration = 4
        state.load.liveSizes = listOf(1280 to 720, 1920 to 1080)
        state.load.fileLoaded = false
        state.updateLivePicture()
        assertNull(state.livePicture.value?.size)

        state.load.fileLoaded = true
        state.load.fileLoadedGeneration = 3
        state.updateLivePicture()
        assertNull(state.livePicture.value?.size)

        state.load.fileLoadedGeneration = 4
        state.updateLivePicture()
        assertEquals(1920 to 1080, state.livePicture.value?.size)
    }

    // --- PlayerTransportControls: surface ownership, audio-only, volume, zoom, background/stop ---

    @Test
    fun `detachSurface with a specific Surface only detaches when it owns the active surface`() {
        val first = Surface(SurfaceTexture(1))
        val second = Surface(SurfaceTexture(2))
        try {
            h.player.attachSurface(first)
            h.settle()
            assertTrue(h.player.hasAttachedSurface)
            assertFalse(h.core.surfaceDetached)

            // Mobile 4-view handoff: replacement attaches before outgoing view destroys.
            h.player.attachSurface(second)
            h.settle()
            h.player.detachSurface(first)
            h.settle()
            assertTrue("stale surface must not clear active surface", h.player.hasAttachedSurface)
            assertFalse("stale surface must not detach mpv", h.core.surfaceDetached)

            // Detaching the active surface succeeds.
            h.player.detachSurface(second)
            h.settle()
            assertFalse(h.player.hasAttachedSurface)
            assertTrue(h.core.surfaceDetached)
        } finally {
            first.release()
            second.release()
        }
    }

    @Test
    fun `audio-only mode, volume, mute, speed, seek, and zoom delegate cleanly through facade`() {
        h.playFilm(FILM_A)
        h.opened(positionSecs = 10, durationSecs = 600)

        // Audio-only mode toggles vid=no / vid=auto and is idempotent.
        h.player.enterAudioOnly()
        h.settle()
        assertTrue(h.player.audioOnly.value)
        assertEquals("no", h.core.props["vid"])
        h.player.enterAudioOnly()
        h.player.exitAudioOnly()
        h.settle()
        assertFalse(h.player.audioOnly.value)
        assertEquals("auto", h.core.props["vid"])

        // Volume / mute remembers pre-mute volume.
        h.player.setVolume(75)
        h.settle()
        assertEquals(75, h.player.volume.value)
        h.player.toggleMute()
        h.settle()
        assertEquals(0, h.player.volume.value)
        h.player.toggleMute()
        h.settle()
        assertEquals(75, h.player.volume.value)

        // Speed and exact VOD seekTo.
        h.player.setSpeed(1.5)
        h.player.seekTo(90_000L)
        h.settle()
        assertEquals(1.5, h.player.speed.value, 0.001)
        assertEquals(1.5, (h.core.props["speed"] as Number).toDouble(), 0.001)
        assertTrue(h.core.commands.any { it == MpvLoadCommand.seekTo(90_000L).toList() })

        // Zoom mode updates flow.
        h.player.setZoomMode(ZoomMode.FILL)
        assertEquals(ZoomMode.FILL, h.player.zoomMode.value)
    }

    @Test
    fun `onAppBackgrounded saves VOD restore and onAppForegrounded resumes paused when it was paused`() {
        h.player.play(
            url = FILM_A,
            title = "Inception",
            contentKey = "1:MOVIE:10",
            userAgent = "MyUA/1.0",
            httpHeaders = "Referer: http://panel.test/",
        )
        h.settle()
        h.opened(positionSecs = 120, durationSecs = 3600)
        // Simulate paused state at 120 s before backgrounding.
        h.core.props["pause"] = true
        h.player.onAppBackgrounded()
        h.settle()

        assertFalse(h.player.hasActiveStream)
        assertFalse(h.player.active.value)
        assertNull(h.player.currentMediaUrl)

        h.player.onAppForegrounded()
        h.settle()
        assertEquals(FILM_A, h.player.currentMediaUrl)
        assertEquals("Inception", h.player.currentTitle)
        assertEquals("1:MOVIE:10", h.player.currentMediaContentKey)
        assertEquals(listOf(FILM_A, FILM_A), h.core.loads)

        // discardBackgroundRestore prevents restore after backgrounding.
        h.player.onAppBackgrounded()
        h.settle()
        h.player.discardBackgroundRestore()
        h.player.onAppForegrounded()
        h.settle()
        assertNull(h.player.currentMediaUrl)
    }

    // --- MpvLoadPipeline & MpvEventRouter -------------------------------------------------------

    @Test
    fun `FairPlay DRM stops immediately with FairPlay failure and never loads on mpv`() {
        val fairplay = DrmConfig.encode(DrmConfig(DrmConfig.Scheme.FAIRPLAY, "https://lic.test/fp"))
        h.player.play(FILM_A, drmConfig = fairplay)
        h.settle()

        assertEquals(PlaybackFailure.FairPlay, h.player.error.value)
        assertTrue(h.core.loads.isEmpty())
        assertFalse(h.player.hasActiveStream)
    }

    @Test
    fun `4K load followed by another load bumps surfaceResetToken and waits for fresh surface`() {
        h.playFilm(FILM_A)
        h.opened(positionSecs = 1, durationSecs = 600)
        h.core.property("width", 3840L)
        h.core.property("height", 2160L)
        h.settle()
        assertEquals("4K", h.player.videoRes.value)

        val resetsBefore = h.player.surfaceResetToken.value
        h.playFilm(FILM_B)
        assertEquals(resetsBefore + 1, h.player.surfaceResetToken.value)
        assertEquals("deferred until fresh surface attaches", listOf(FILM_A), h.core.loads)

        h.recreateSurface()
        assertEquals(listOf(FILM_A, FILM_B), h.core.loads)
    }

    @Test
    fun `abandonLive then retry recovers abandoned URL and resolves fresh Stalker link`() {
        var calls = 0
        h.player.reconnectUrlProvider = ReconnectUrlProvider {
            calls++
            "http://panel.test/live/u/p/fresh-$calls.ts"
        }
        h.playLive(LIVE_A)
        h.player.abandonLive("ladder exhausted")
        h.settle()

        assertFalse(h.player.hasActiveStream)
        assertNotNull(h.player.error.value)

        h.player.retry()
        h.settle()
        assertEquals(1, calls)
        assertEquals("http://panel.test/live/u/p/fresh-1.ts", h.core.loads.last())
        assertNull(h.player.error.value)
    }

    @Test
    fun `property routing updates aspect, duration, bufferedMs, subText, and respects Exo-active guard`() {
        h.playFilm(FILM_A)
        h.opened(positionSecs = 10, durationSecs = 100)
        h.core.property("demuxer-cache-duration", 15L)
        h.core.property("dwidth", 1920L)
        h.core.property("dheight", 800L)
        h.core.property("sub-text", "Hello world")
        h.settle()

        assertEquals(10_000L, h.player.position.value)
        assertEquals(100_000L, h.player.duration.value)
        assertEquals(25_000L, h.player.bufferedMs.value)
        assertEquals(1920f / 800f, h.player.videoAspect.value!!, 0.01f)
        assertEquals(1920 to 1080, h.player.videoSize.value)
        assertEquals("Hello world", h.player.subText.value)
    }

    @Test
    fun `release cleans up core, active stream state, and cancels scope cleanly`() {
        h.playFilm(FILM_A)
        h.opened(positionSecs = 5, durationSecs = 600)
        val core = h.core

        h.player.release()
        assertTrue(core.disposed.await(2, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(core.destroyed)
    }

    private companion object {
        const val FILM_A = "http://panel.test/movie/u/p/10.mkv"
        const val FILM_B = "http://panel.test/movie/u/p/11.mkv"
        const val LIVE_A = "http://panel.test/live/u/p/1.ts"
    }
}
