package tv.own.owntv.player

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.home.mono.LiveQualityRecorder
import tv.own.owntv.core.home.mono.VideoContentKey
import tv.own.owntv.core.home.mono.VideoResolutionDao
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin
import tv.own.owntv.core.home.mono.VideoResolutionStore
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository

/**
 * The live engine on a real ExoPlayer against a local provider: OK before and after the first picture, a player
 * whose thread hangs, and the clip a provider sends in place of a channel.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LivePlayerHangTest {
    @get:Rule val codecs: ShadowMediaCodecConfig = ShadowMediaCodecConfig.withAllDefaultSupportedCodecs()

    private val media = requireNotNull(javaClass.getResourceAsStream("/media/sample_h264.ts")).readBytes()
    private lateinit var server: HttpServer
    private lateinit var engine: LivePreviewEngine

    /** What the provider was asked for, in order. */
    private val asked = CopyOnWriteArrayList<String>()

    /** Channels answered with the filler clip, with a file of their own, or not at all until released. */
    private val filler = CopyOnWriteArrayList<String>()
    private val ownFile = CopyOnWriteArrayList<String>()
    private val playlist = CopyOnWriteArrayList<String>()
    private val silent = CopyOnWriteArrayList<String>()
    @Volatile private var over = false

    private val hangs = CopyOnWriteArrayList<CountDownLatch>()
    private val players = CopyOnWriteArrayList<HandlerThread>()

    /** The next players built hang from their start. */
    private var buildHanging = 0

    private val scope = CoroutineScope(Dispatchers.Main)

    /** The stored picture sizes, by content key. */
    private val sizes = object : VideoResolutionDao {
        val rows = MutableStateFlow<Map<String, VideoResolutionEntity>>(emptyMap())
        override suspend fun get(sourceId: Long, contentType: String, streamId: String) = rows.value["$sourceId:$contentType:$streamId"]
        override fun observeAll() = rows.map { it.values.toList() }
        override suspend fun upsert(row: VideoResolutionEntity) { rows.value += "${row.sourceId}:${row.contentType}:${row.streamId}" to row }
        override suspend fun deleteBySource(sourceId: Long) = Unit
    }
    private fun size(name: String) = sizes.rows.value["1:LIVE:$name"]?.let { it.width to it.height }

    @Before
    fun setUp() {
        SharedClips.forgetAll()
        LiveStreamQuirks.clearForTest()
        LiveDiagnosticsLog.event(mark)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/", ::answer)
            executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
            start()
        }
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        engine = LivePreviewEngine(
            app, StreamingHttpClient(OkHttpClient()), PlayerDiagnostics(), settings,
            ConnectivityObserver(app), PlaybackPrefsStore(inert(), settings, inert()), fastStart = true,
            liveQuality = LiveQualityRecorder(VideoResolutionStore(sizes, scope)),
        )
        engine.playerFactory = { builder -> build(builder) }
        engine.stuckAfterMs = NEVER
        engine.setSurface(newSurface())
        idle()
    }

    @After
    fun tearDown() {
        over = true
        hangs.forEach { it.countDown() }
        engine.release()
        server.stop(0)
        SharedClips.forgetAll()
    }

    /** A channel without an end; the filler and an own file have a length. */
    private fun answer(ex: HttpExchange) {
        val name = ex.requestURI.path.substringAfterLast('/')
        asked += name
        ex.responseHeaders.add("Content-Type", "video/mp2t")
        runCatching {
            when (name) {
                in filler -> { ex.sendResponseHeaders(200, media.size.toLong()); ex.responseBody.use { it.write(media) } }
                in ownFile -> {
                    val own = media + ByteArray(188) { if (it == 0) 0x47 else 0 }
                    ex.sendResponseHeaders(200, own.size.toLong()); ex.responseBody.use { it.write(own) }
                }
                in playlist -> { ex.sendResponseHeaders(200, PLAYLIST.size.toLong()); ex.responseBody.use { it.write(PLAYLIST) } }
                else -> stream(ex, name)
            }
        }
        ex.close()
    }

    private fun stream(ex: HttpExchange, name: String) {
        while (name in silent && !over) Thread.sleep(5)
        ex.sendResponseHeaders(200, 0)
        ex.responseBody.write(media)
        ex.responseBody.flush()
        // Keeps the line open like a live channel; a closed one is noticed by writing.
        while (!over) { Thread.sleep(5); ex.responseBody.write(NULL_PACKET); ex.responseBody.flush() }
    }

    private fun build(builder: ExoPlayer.Builder): ExoPlayer {
        val thread = HandlerThread("player-${players.size}").apply { start() }
        players += thread
        val player = builder.setPlaybackLooper(thread.looper).build()
        if (buildHanging > 0) { buildHanging--; hang(thread) }
        return player
    }

    /** Blocks the player's own thread, as a hung hardware decoder does. */
    private fun hang(thread: HandlerThread = players.last()): CountDownLatch {
        val latch = CountDownLatch(1)
        hangs += latch
        Handler(thread.looper).post { latch.await() }
        return latch
    }

    private fun play(name: String) = engine.play(
        // By name: the loopback address itself is the engine's own saved copy.
        "http://localhost:${server.address.port}/live/u/p/$name", muted = false, meta = MediaMeta(title = "North", contentKey = "1:LIVE:$name"),
    )
    private fun newSurface() = Surface(SurfaceTexture(0))
    private fun playing() = engine.state.value == LivePreviewEngine.State.PLAYING && engine.hasPicture
    private fun failed() = engine.state.value == LivePreviewEngine.State.ERROR

    /** The page gives a new surface whenever the engine asks for one. */
    private fun giveSurfaces() {
        var seen = engine.surfaceGeneration.value
        scope.launch { engine.surfaceGeneration.collect { if (it != seen) { seen = it; engine.setSurface(newSurface()) } } }
    }

    @Test
    fun okAfterThePictureKeepsTheStream() {
        play("a.ts")
        runUntil { playing() }
        engine.setSurface(null)
        engine.setSurface(newSurface())
        idle()
        settle()
        assertEquals("one request, one player", listOf("a.ts"), asked.toList())
        assertEquals(1, players.size)
        assertEquals(LivePreviewEngine.State.PLAYING, engine.state.value)
    }

    @Test
    fun okBeforeThePictureStartsTheChannelOnTheNewSurface() {
        silent += "a.ts"
        play("a.ts")
        runUntil { asked.size == 1 }
        engine.setSurface(null)
        assertEquals("still opening, not failed", LivePreviewEngine.State.LOADING, engine.state.value)
        settle()
        assertEquals("nothing starts without a surface", 1, asked.size)
        silent.clear()
        engine.setSurface(newSurface())
        runUntil { playing() }
        assertEquals(listOf("a.ts", "a.ts"), asked.toList())
        assertOneStreamAtATime()
    }

    @Test
    fun waitingForThePictureEndsWithItAndCostsNothingOnceItIsThere() {
        silent += "a.ts"
        play("a.ts")
        runUntil { asked.size == 1 }
        var opened = false
        scope.launch { engine.awaitPicture(60_000); opened = true }
        settle()
        assertFalse("no picture yet", opened)
        silent.clear()
        runUntil { opened }
        assertTrue(engine.hasPicture)
        runFor(1_000)
        opened = false
        CoroutineScope(Dispatchers.Unconfined).launch { engine.awaitPicture(60_000); opened = true }
        assertTrue("at once", opened)
    }

    @Test
    fun aHungPlayerIsReplacedOnceAndItsConnectionClosedFirst() {
        giveSurfaces()
        play("a.ts")
        runUntil { playing() }
        val hung = hang()
        engine.stuckAfterMs = 2_000 // found by the regular check, nobody has to press a key
        runUntil { players.size == 2 }
        engine.stuckAfterMs = NEVER
        runUntil { playing() }
        assertEquals(listOf("a.ts", "a.ts"), asked.toList())
        assertOneStreamAtATime()

        // The old one wakes up: it is released and opens nothing.
        hung.countDown()
        settle()
        assertEquals(2, asked.size)
        assertEquals(LivePreviewEngine.State.PLAYING, engine.state.value)
    }

    @Test
    fun aPlayerThatNeverReactsEndsWithTheReasonAndTheNextChannelPlays() {
        giveSurfaces()
        buildHanging = 2
        engine.stuckAfterMs = 2_000
        play("a.ts")
        runUntil { failed() }
        assertEquals("replaced once, not again", 2, players.size)
        assertEquals(PlaybackFailure.DecoderBusy, engine.error.value)
        assertTrue(engine.terminal)

        engine.stuckAfterMs = NEVER
        play("b.ts")
        assertNull(engine.error.value)
        runUntil { playing() }
        assertEquals("the hung ones never asked", listOf("b.ts"), asked.toList())
    }

    @Test
    fun zappingDuringTheRecoveryLandsOnTheLastChannel() {
        giveSurfaces()
        play("a.ts")
        runUntil { playing() }
        hang()
        play("b.ts")
        runFor(1_200)
        play("c.ts")
        play("d.ts")
        runUntil { playing() }
        assertEquals("d.ts", asked.last())
        assertFalse("the channels passed by are not asked for", "b.ts" in asked || "c.ts" in asked)
        assertOneStreamAtATime()
    }

    @Test
    fun aZapNeverHoldsTwoStreams() {
        play("a.ts")
        runUntil { playing() }
        for (next in listOf("b.ts", "c.ts", "d.ts")) {
            play(next)
            runUntil { asked.last() == next && playing() }
        }
        assertOneStreamAtATime()
    }

    @Test
    fun theSameFileOnTwoChannelsIsNoChannel() {
        filler += listOf("a.ts", "b.ts")
        play("a.ts")
        runUntil { playing() }
        play("b.ts")
        runUntil { failed() }
        assertEquals(PlaybackFailure.NotSent, engine.error.value)
        assertTrue(engine.terminal)
        settle()
        assertEquals("asked once, nothing held open", 1, asked.count { it == "b.ts" })
        play("a.ts")
        runUntil { failed() }
        assertEquals("the first one is known now", PlaybackFailure.NotSent, engine.error.value)

        // The provider sends it again: trying again finds out by itself.
        filler.clear()
        engine.retry()
        runUntil { playing() }
        assertNull(engine.error.value)
    }

    @Test
    fun entriesThatShareOneLiveStreamAllPlay() {
        // Every channel of this provider without an end sends the very same bytes, as a mirror or an HD copy does.
        for (entry in listOf("hd.ts", "fhd.ts", "mirror.ts", "hd.ts")) {
            play(entry)
            runUntil { playing() && asked.last() == entry }
            assertNull(engine.error.value)
        }
        assertEquals("a running stream leaves nothing to remember", "", SharedClips.encode())
    }

    @Test
    fun aLivePlaylistSharedByTwoEntriesIsNoFixedFile() {
        // Sent under a stream's type, so only its content tells that it is a playlist.
        playlist += listOf("hd.ts", "fhd.ts")
        for (entry in listOf("hd.ts", "fhd.ts")) {
            play(entry)
            // This provider has nothing playable behind it; what matters is how the answer was read.
            runUntil { failed() }
            assertTrue(entry, entry in asked)
            assertFalse("$entry", engine.error.value == PlaybackFailure.NotSent)
        }
        assertEquals("nothing to remember", "", SharedClips.encode())
    }

    @Test
    fun aFileOfOneChannelOnlyPlays() {
        filler += listOf("a.ts", "b.ts")
        ownFile += "loop.ts"
        play("a.ts"); runUntil { playing() }
        play("b.ts"); runUntil { failed() }
        repeat(2) {
            play("loop.ts")
            runUntil { playing() }
            assertNull(engine.error.value)
        }
    }

    @Test
    fun aChannelThatStalledEarlyStartsOnMoreAndOnTheSamePlayer() {
        play("a.ts"); runUntil { playing() }
        LiveStreamQuirks.rememberEarlyStall("1:LIVE:a.ts")
        play("b.ts"); runUntil { playing() && asked.last() == "b.ts" }
        play("a.ts"); runUntil { playing() && asked.last() == "a.ts" }
        assertEquals(listOf("500ms", "500ms", "1000ms"), lines().filter { "start buffer" in it }.map { it.substringAfterLast(' ') })
        assertEquals("never a new player for it", 1, players.size)
        assertOneStreamAtATime()
    }

    @Test
    fun theFirstPictureInFullScreenIsTimedFromOk() {
        play("a.ts"); runUntil { playing() }
        ZapTiming.okPress.markPress(android.os.SystemClock.elapsedRealtime())
        engine.setSurface(null)
        engine.setSurface(newSurface())
        runUntil { lines().any { "full screen picture" in it } }
        assertFalse("the refill for it is no stall of the channel", LiveStreamQuirks.stallsEarly("1:LIVE:a.ts"))
    }

    @Test
    fun noClipLeavesAQualityAndAStoredOneSurvivesIt() {
        val fullHd = VideoResolutionEntity(1, VideoContentKey.LIVE, "b.ts", 1920, 1080, VideoResolutionOrigin.PLAYBACK, 1)
        filler += listOf("a.ts", "b.ts")
        ownFile += "loop.ts"
        sizes.rows.value = mapOf("1:LIVE:b.ts" to fullHd)
        play("a.ts"); runUntil { playing() }
        runFor(35_000)
        assertNull("the first one to get it still plays it, not recognised yet", size("a.ts"))
        play("b.ts"); runUntil { failed() }
        runFor(35_000)
        assertEquals("recognised", PlaybackFailure.NotSent, engine.error.value)
        play("loop.ts"); runUntil { playing() }
        runFor(35_000)
        assertNull("a file of one channel only", size("loop.ts"))
        assertEquals("the stored size survives", mapOf("1:LIVE:b.ts" to fullHd), sizes.rows.value)
    }

    @Test
    fun aStreamsPictureSizeIsKnownUntilTheChannelIsLeft() {
        play("a.ts"); runUntil { playing() && engine.livePicture.value?.size != null }
        assertEquals(LivePicture("1:LIVE:a.ts", engine.videoSize.value), engine.livePicture.value)
        ownFile += "loop.ts"
        play("loop.ts")
        assertEquals("not the last channel's", LivePicture("1:LIVE:loop.ts", null), engine.livePicture.value)
        runUntil { playing() && engine.videoSize.value != null }
        assertNull(engine.livePicture.value?.size)
        engine.stop()
        assertNull(engine.livePicture.value)
    }

    /** At the moment a stream was asked for, no other one was open. */
    private fun assertOneStreamAtATime() {
        val open = lines().filter { "request sent" in it }.map { it.substringAfter("open=") }
        assertTrue("requests were logged", open.isNotEmpty())
        assertEquals(lines().filter { "connection:" in it }.joinToString("\n"), setOf("1"), open.toSet())
    }

    /** The playback log since this test began. */
    private fun lines() = LiveDiagnosticsLog.snapshot().lines().dropWhile { mark !in it }
    private val mark = "test ${System.nanoTime()}"

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Real time for the other threads, without moving the clock. */
    private fun settle() = repeat(40) { Thread.sleep(5); idle() }

    private fun runFor(ms: Long) {
        repeat((ms / 20).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(1) }
    }

    private fun runUntil(limitMs: Long = 60_000, done: () -> Boolean) {
        var spent = 0L
        while (!done()) {
            check(spent < limitMs) { "not reached: state=${engine.state.value} error=${engine.error.value} asked=$asked players=${players.size}\n" + lines().takeLast(25).joinToString("\n") }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(2)
            spent += 20
        }
    }

    private companion object {
        const val NEVER = 60 * 60_000L
        val PLAYLIST = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\npiece.ts\n".toByteArray()
        val NULL_PACKET = ByteArray(188).also { it[0] = 0x47; it[1] = 0x1F; it[2] = 0xFF.toByte(); it[3] = 0x10 }
    }
}
