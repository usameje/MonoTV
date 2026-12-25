package tv.own.owntv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.stalker.ReconnectUrlProvider

@OptIn(ExperimentalCoroutinesApi::class)
class MpvLiveProbesTest {

    @Before
    fun setUp() {
        LiveStreamQuirks.clearForTest()
    }

    @After
    fun tearDown() {
        LiveStreamQuirks.clearForTest()
    }

    private fun TestScope.newProbes(
        load: LoadState = LoadState(expectingPlayback = true),
        item: ItemState = ItemState(),
        currentUrl: () -> String? = { TS_URL },
        isLiveContent: () -> Boolean = { true },
        loadGeneration: () -> Int = { 1 },
        currentHeaders: () -> Map<String, String> = { emptyMap() },
        effectiveUserAgent: (String) -> String = { "TestUA" },
        reconnectUrlProvider: () -> ReconnectUrlProvider? = { null },
        stopMpv: (reason: String, onStopped: () -> Unit) -> Unit = { _, onStopped -> onStopped() },
        reloadLive: (url: String) -> Unit = {},
        openHls: (url: String) -> Unit = {},
        showLiveOpenFailure: () -> Unit = {},
        applyMpvVideoQuality: () -> Unit = {},
        responseStartFetcher: ((String, Map<String, String>, String) -> LiveStreamQuirks.ResponseStart?)? = { _, _, _ -> null },
        playlistFetcher: ((String, Map<String, String>, String) -> String?)? = { _, _, _ -> null },
    ): MpvLiveProbes = MpvLiveProbes(
        streamingHttp = StreamingHttpClient(OkHttpClient()),
        scope = this,
        ioDispatcher = StandardTestDispatcher(testScheduler),
        load = { load },
        item = { item },
        currentUrl = currentUrl,
        isLiveContent = isLiveContent,
        loadGeneration = loadGeneration,
        currentHeaders = currentHeaders,
        effectiveUserAgent = effectiveUserAgent,
        reconnectUrlProvider = reconnectUrlProvider,
        stopMpv = stopMpv,
        reloadLive = reloadLive,
        openHls = openHls,
        showLiveOpenFailure = showLiveOpenFailure,
        applyMpvVideoQuality = applyMpvVideoQuality,
        responseStartFetcher = responseStartFetcher,
        playlistFetcher = playlistFetcher,
    )

    @Test
    fun `checkEarlyEof awaits confirmed mpv stop before probing HTTP`() = runTest {
        val events = mutableListOf<String>()
        val load = LoadState(expectingPlayback = true)
        val item = ItemState()
        val openedHls = mutableListOf<String>()
        var finishStop: (() -> Unit)? = null

        val probes = newProbes(
            load = load,
            item = item,
            stopMpv = { reason, onStopped ->
                events += "stop-queued:$reason"
                finishStop = {
                    events += "stop-confirmed"
                    onStopped()
                }
            },
            openHls = { openedHls += it; events += "open-hls:$it" },
            responseStartFetcher = { _, _, _ ->
                events += "http-probe"
                LiveStreamQuirks.ResponseStart.HLS_PLAYLIST
            },
        )

        probes.noteEofReconnect(offset = 222L)
        testScheduler.runCurrent()

        // Stop has been queued, but mpv has not confirmed it yet: HTTP probe must NOT have fired.
        assertEquals(listOf("stop-queued:live eof check"), events)
        assertFalse(load.expectingPlayback)
        assertTrue(item.eofChecked)

        // Confirm the stop; now the HTTP probe runs, learns the redirect, and reopens as .m3u8.
        finishStop!!.invoke()
        advanceUntilIdle()

        assertEquals(
            listOf(
                "stop-queued:live eof check",
                "stop-confirmed",
                "http-probe",
                "open-hls:$HLS_URL",
            ),
            events,
        )
        assertTrue(LiveStreamQuirks.isKnownHls(TS_URL))
        assertTrue(item.triedAltFormat)
        assertEquals(listOf(HLS_URL), openedHls)
    }

    @Test
    fun `checkEarlyEof skips HTTP probe and reloads live if mpv stop times out`() = runTest {
        var probeCalled = false
        val reloaded = mutableListOf<String>()

        val probes = newProbes(
            stopMpv = { _, _ -> /* stop never confirmed */ },
            reloadLive = { reloaded += it },
            responseStartFetcher = { _, _, _ ->
                probeCalled = true
                LiveStreamQuirks.ResponseStart.HLS_PLAYLIST
            },
        )

        probes.checkEarlyEof(TS_URL, gen = 1)

        assertFalse(probeCalled)
        assertEquals(listOf(TS_URL), reloaded)
        assertFalse(LiveStreamQuirks.isKnownHls(TS_URL))
    }

    @Test
    fun `checkEarlyEof HLS_PLAYLIST mints fresh URL via reconnectUrlProvider before reopening m3u8`() = runTest {
        val openedHls = mutableListOf<String>()
        val item = ItemState()
        val mintedTs = "http://panel.test/live/u/p/42.ts?token=fresh"

        val probes = newProbes(
            item = item,
            reconnectUrlProvider = { ReconnectUrlProvider { mintedTs } },
            openHls = { openedHls += it },
            responseStartFetcher = { _, _, _ -> LiveStreamQuirks.ResponseStart.HLS_PLAYLIST },
        )

        probes.checkEarlyEof(TS_URL, gen = 1)

        assertTrue(LiveStreamQuirks.isKnownHls(TS_URL))
        assertTrue(item.triedAltFormat)
        assertEquals(listOf("http://panel.test/live/u/p/42.m3u8?token=fresh"), openedHls)
    }

    @Test
    fun `checkEarlyEof OTHER fails immediately without reloading`() = runTest {
        var failed = 0
        val reloaded = mutableListOf<String>()
        val openedHls = mutableListOf<String>()

        val probes = newProbes(
            reloadLive = { reloaded += it },
            openHls = { openedHls += it },
            showLiveOpenFailure = { failed++ },
            responseStartFetcher = { _, _, _ -> LiveStreamQuirks.ResponseStart.OTHER },
        )

        probes.checkEarlyEof(TS_URL, gen = 1)

        assertEquals(1, failed)
        assertTrue(reloaded.isEmpty())
        assertTrue(openedHls.isEmpty())
    }

    @Test
    fun `checkEarlyEof MPEG_TS and null reload live without marking HLS redirect`() = runTest {
        val reloaded = mutableListOf<String>()
        var response: LiveStreamQuirks.ResponseStart? = LiveStreamQuirks.ResponseStart.MPEG_TS

        val probes = newProbes(
            reloadLive = { reloaded += it },
            responseStartFetcher = { _, _, _ -> response },
        )

        probes.checkEarlyEof(TS_URL, gen = 1)
        response = null
        probes.checkEarlyEof(TS_URL, gen = 1)

        assertEquals(listOf(TS_URL, TS_URL), reloaded)
        assertFalse(LiveStreamQuirks.isKnownHls(TS_URL))
    }

    @Test
    fun `checkEarlyEof aborts on generation mismatch before stop, after timeout, and after HTTP fetch`() = runTest {
        var gen = 2
        var stopCalled = false
        var probeCalled = false
        var reloadCalled = false
        var openHlsCalled = false
        var failedCalled = false

        // Stale before stop: does nothing at all.
        val staleBefore = newProbes(
            loadGeneration = { gen },
            stopMpv = { _, onStopped -> stopCalled = true; onStopped() },
            reloadLive = { reloadCalled = true },
            responseStartFetcher = { _, _, _ -> probeCalled = true; LiveStreamQuirks.ResponseStart.HLS_PLAYLIST },
        )
        staleBefore.checkEarlyEof(TS_URL, gen = 1)
        assertFalse(stopCalled)
        assertFalse(probeCalled)
        assertFalse(reloadCalled)

        // Generation changes while stop is waiting and times out: aborts without reloading.
        gen = 1
        val staleAfterTimeout = newProbes(
            loadGeneration = { gen },
            stopMpv = { _, _ -> gen = 2 },
            reloadLive = { reloadCalled = true },
            responseStartFetcher = { _, _, _ -> probeCalled = true; LiveStreamQuirks.ResponseStart.HLS_PLAYLIST },
        )
        staleAfterTimeout.checkEarlyEof(TS_URL, gen = 1)
        assertFalse(probeCalled)
        assertFalse(reloadCalled)

        // Generation changes during HTTP fetch: aborts without acting on the response.
        gen = 1
        val item = ItemState()
        val staleAfterFetch = newProbes(
            item = item,
            loadGeneration = { gen },
            reloadLive = { reloadCalled = true },
            openHls = { openHlsCalled = true },
            showLiveOpenFailure = { failedCalled = true },
            responseStartFetcher = { _, _, _ ->
                gen = 2
                LiveStreamQuirks.ResponseStart.HLS_PLAYLIST
            },
        )
        staleAfterFetch.checkEarlyEof(TS_URL, gen = 1)
        assertFalse(LiveStreamQuirks.isKnownHls(TS_URL))
        assertFalse(item.triedAltFormat)
        assertFalse(reloadCalled)
        assertFalse(openHlsCalled)
        assertFalse(failedCalled)
    }

    @Test
    fun `noteEofReconnect skips one-use Stalker links and only checks once per item`() = runTest {
        var stops = 0
        val item = ItemState()
        var provider: ReconnectUrlProvider? = ReconnectUrlProvider { TS_URL }

        val probes = newProbes(
            item = item,
            reconnectUrlProvider = { provider },
            stopMpv = { _, onStopped -> stops++; onStopped() },
            responseStartFetcher = { _, _, _ -> LiveStreamQuirks.ResponseStart.MPEG_TS },
        )

        // One-use link: skipped, item.eofChecked stays false.
        probes.noteEofReconnect(222L)
        advanceUntilIdle()
        assertEquals(0, stops)
        assertFalse(item.eofChecked)

        // Non-one-use link: checked once, second EOF ignored.
        provider = null
        probes.noteEofReconnect(222L)
        probes.noteEofReconnect(222L)
        advanceUntilIdle()
        assertEquals(1, stops)
        assertTrue(item.eofChecked)
    }

    @Test
    fun `preferSdrVariants filters HDR master playlist to SDR track ids and applies mpv video quality`() = runTest {
        val load = LoadState()
        var qualityApplied = 0
        val capturedHeaders = mutableListOf<Pair<Map<String, String>, String>>()
        val bitrates = mapOf(1 to 20_000_000L, 2 to 12_000_000L, 3 to 5_000_000L)

        val probes = newProbes(
            load = load,
            currentUrl = { HLS_URL },
            currentHeaders = { mapOf("Referer" to "http://panel.test/") },
            effectiveUserAgent = { "CustomUA" },
            applyMpvVideoQuality = { qualityApplied++ },
            playlistFetcher = { _, headers, ua ->
                capturedHeaders += headers to ua
                MIXED_MASTER
            },
        )

        probes.preferSdrVariants(HLS_URL, gen = 1, bitrates = bitrates)
        advanceUntilIdle()

        assertEquals(setOf(2, 3), load.sdrTrackIds)
        assertEquals(1, qualityApplied)
        assertEquals(listOf(mapOf("Referer" to "http://panel.test/") to "CustomUA"), capturedHeaders)
    }

    @Test
    fun `preferSdrVariants skips Stalker one-use links when reconnectUrlProvider is set`() = runTest {
        val load = LoadState()
        var playlistFetched = false
        var qualityApplied = 0

        val probes = newProbes(
            load = load,
            currentUrl = { HLS_URL },
            reconnectUrlProvider = { ReconnectUrlProvider { HLS_URL } },
            applyMpvVideoQuality = { qualityApplied++ },
            playlistFetcher = { _, _, _ ->
                playlistFetched = true
                MIXED_MASTER
            },
        )

        probes.preferSdrVariants(HLS_URL, gen = 1, bitrates = mapOf(1 to 20_000_000L, 2 to 12_000_000L))
        advanceUntilIdle()

        assertFalse(playlistFetched)
        assertNull(load.sdrTrackIds)
        assertEquals(0, qualityApplied)
    }

    @Test
    fun `preferSdrVariants aborts when generation changes during playlist fetch`() = runTest {
        val load = LoadState()
        var gen = 1
        var qualityApplied = 0

        val probes = newProbes(
            load = load,
            currentUrl = { HLS_URL },
            loadGeneration = { gen },
            applyMpvVideoQuality = { qualityApplied++ },
            playlistFetcher = { _, _, _ ->
                gen = 2
                MIXED_MASTER
            },
        )

        probes.preferSdrVariants(HLS_URL, gen = 1, bitrates = mapOf(1 to 20_000_000L, 2 to 12_000_000L))
        advanceUntilIdle()

        assertNull(load.sdrTrackIds)
        assertEquals(0, qualityApplied)
    }

    private companion object {
        const val TS_URL = "http://panel.test/live/u/p/42.ts"
        const val HLS_URL = "http://panel.test/live/u/p/42.m3u8"
        val MIXED_MASTER = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=20000000,VIDEO-RANGE=PQ
            hdr/2160.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=12000000,VIDEO-RANGE=SDR
            sdr/2160.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000
            sdr/1080.m3u8
        """.trimIndent()
    }
}
