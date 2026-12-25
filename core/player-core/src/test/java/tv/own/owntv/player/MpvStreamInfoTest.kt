package tv.own.owntv.player

import java.util.concurrent.Executor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MpvStreamInfoTest {

    @Before
    fun setUp() {
        AudioOutputPolicy.clearLatch()
    }

    @After
    fun tearDown() {
        AudioOutputPolicy.clearLatch()
    }

    private fun newInfo(
        core: MpvCore? = FakeMpvCore(),
        executor: Executor = Executor { it.run() },
        load: LoadState = LoadState(),
        item: ItemState = ItemState(),
        streamChips: MutableStateFlow<List<String>> = MutableStateFlow(emptyList()),
        videoRes: MutableStateFlow<String?> = MutableStateFlow(null),
        videoFps: MutableStateFlow<Float?> = MutableStateFlow(null),
        directRender: MutableStateFlow<Boolean> = MutableStateFlow(true),
        exoActive: () -> Boolean = { false },
        exoCurrentFps: () -> Float? = { null },
        exoCurrentBitrateMbps: () -> Double? = { null },
        exoStreamInfo: () -> List<StreamInfoRow> = { emptyList() },
        currentUrl: () -> String? = { null },
        isLiveContent: () -> Boolean = { false },
        prerollOverrideSecs: () -> Int? = { null },
        multichannelAllowed: () -> Boolean = { true },
    ): MpvStreamInfo = MpvStreamInfo(
        mpv = { core },
        mpvExecutor = executor,
        load = { load },
        item = { item },
        streamChips = streamChips,
        videoRes = videoRes,
        videoFps = videoFps,
        directRender = directRender,
        exoActive = exoActive,
        exoCurrentFps = exoCurrentFps,
        exoCurrentBitrateMbps = exoCurrentBitrateMbps,
        exoStreamInfo = exoStreamInfo,
        currentUrl = currentUrl,
        isLiveContent = isLiveContent,
        prerollOverrideSecs = prerollOverrideSecs,
        multichannelAllowed = multichannelAllowed,
    )

    @Test
    fun `updateStreamChips assembles direct mpv chips on mpvExecutor`() {
        val core = FakeMpvCore().apply {
            props["container-fps"] = "59.94"
            props["video-bitrate"] = "15400000"
            props["audio-params/channel-count"] = 6
        }
        val queued = ArrayList<Runnable>()
        val chips = MutableStateFlow<List<String>>(emptyList())
        val load = LoadState(currentWidthPx = 3840, currentHeightPx = 2160)
        val info = newInfo(
            core = core,
            executor = Executor { queued += it },
            load = load,
            streamChips = chips,
            videoRes = MutableStateFlow("4K"),
        )

        info.updateStreamChips()
        // Must not read mpv properties synchronously on the caller's thread.
        assertEquals(emptyList<String>(), chips.value)
        assertEquals(1, queued.size)

        queued.single().run()
        assertEquals(listOf("16:9", "4K", "60 FPS", "15.4 Mbps", "5.1"), chips.value)
    }

    @Test
    fun `updateStreamChips maps all known audio channel layouts and prefers videoFps over container-fps`() {
        val core = FakeMpvCore().apply {
            props["container-fps"] = "50.0"
        }
        val chips = MutableStateFlow<List<String>>(emptyList())
        val load = LoadState(currentWidthPx = 1920, currentHeightPx = 1080)
        val info = newInfo(
            core = core,
            load = load,
            streamChips = chips,
            videoRes = MutableStateFlow("1080p"),
            videoFps = MutableStateFlow(23.976f),
        )

        core.props["audio-params/channel-count"] = 1
        info.updateStreamChips()
        assertEquals(listOf("16:9", "1080p", "24 FPS", "MONO"), chips.value)

        core.props["audio-params/channel-count"] = 2
        info.updateStreamChips()
        assertEquals(listOf("16:9", "1080p", "24 FPS", "STEREO"), chips.value)

        core.props["audio-params/channel-count"] = 8
        info.updateStreamChips()
        assertEquals(listOf("16:9", "1080p", "24 FPS", "7.1"), chips.value)

        core.props["audio-params/channel-count"] = 4
        info.updateStreamChips()
        assertEquals(listOf("16:9", "1080p", "24 FPS"), chips.value)
    }

    @Test
    fun `updateStreamChips uses Exo metrics when exoActive even if mpv core is still alive`() {
        var executorRan = false
        val core = FakeMpvCore().apply {
            props["container-fps"] = "50.0"
            props["video-bitrate"] = "9000000"
            props["audio-params/channel-count"] = 6
        }
        val chips = MutableStateFlow<List<String>>(emptyList())
        val load = LoadState(currentWidthPx = 1920, currentHeightPx = 1080)
        val info = newInfo(
            core = core,
            executor = Executor { executorRan = true; it.run() },
            load = load,
            streamChips = chips,
            videoRes = MutableStateFlow("1080p"),
            exoActive = { true },
            exoCurrentFps = { 23.976f },
            exoCurrentBitrateMbps = { 8.25 },
        )

        info.updateStreamChips()
        assertEquals(false, executorRan)
        assertEquals(listOf("16:9", "1080p", "24 FPS", "8.3 Mbps"), chips.value)
    }

    @Test
    fun `updateStreamChips prefers display aspect over stored pixel aspect and clears on zero dimensions`() {
        val chips = MutableStateFlow<List<String>>(emptyList())
        // Anamorphic PAL 720x576 displayed at 1024x576 (16:9), whereas pixel aspect 720/576 = 1.25:1.
        val load = LoadState(
            currentWidthPx = 720,
            currentHeightPx = 576,
            displayWidthPx = 1024,
            displayHeightPx = 576,
        )
        val info = newInfo(
            core = null,
            load = load,
            streamChips = chips,
            videoRes = MutableStateFlow("576p"),
        )

        info.updateStreamChips()
        assertEquals(listOf("16:9", "576p"), chips.value)

        // Without display dimensions, falls back to pixel aspect.
        load.displayWidthPx = 0
        load.displayHeightPx = 0
        info.updateStreamChips()
        assertEquals(listOf("1.25:1", "576p"), chips.value)

        // Missing video size clears chips.
        load.currentWidthPx = 0
        info.updateStreamChips()
        assertEquals(emptyList<String>(), chips.value)
    }

    @Test
    fun `readOnMpv, readVfFps, and streamInfo fall back to unknown after MPV_READ_TIMEOUT_MS`() = runTest {
        val stalledExecutor = Executor { /* never completes */ }
        val info = newInfo(core = FakeMpvCore(), executor = stalledExecutor)

        assertNull(info.readOnMpv { it.getPropertyString("video-codec") })
        assertNull(info.readVfFps())
        assertEquals(emptyList<StreamInfoRow>(), info.streamInfo())
    }

    @Test
    fun `readVfFps returns measured rate only when playing, not seeking, and above 1 fps`() = runTest {
        val core = FakeMpvCore()
        val info = newInfo(core = core)

        core.props["pause"] = "no"
        core.props["seeking"] = "no"
        core.props["estimated-vf-fps"] = "50.0"
        assertEquals(50.0f, info.readVfFps()!!, 0.001f)

        core.props["pause"] = "yes"
        assertNull(info.readVfFps())

        core.props["pause"] = "no"
        core.props["seeking"] = "yes"
        assertNull(info.readVfFps())

        core.props["seeking"] = "no"
        core.props["estimated-vf-fps"] = "1.0"
        assertNull(info.readVfFps())
    }

    @Test
    fun `streamInfo builds complete mpv rows with format, HDR, interlacing, decoder, audio, buffer, and live buffer`() = runTest {
        val core = FakeMpvCore().apply {
            props["file-format"] = "mov,mp4,m4a,3gp,3g2,mj2"
            props["video-params/w"] = 3840
            props["video-params/h"] = 2160
            props["video-params/pixelformat"] = "yuv420p10le"
            props["container-fps"] = "50.0"
            props["video-params/gamma"] = "pq"
            props["video-frame-info/interlaced"] = "yes"
            props["video-bitrate"] = "18000000"
            props["hwdec-current"] = "mediacodec"
            props["audio-codec-name"] = "eac3"
            props["audio-params/channel-count"] = 6
            props["audio-params/samplerate"] = 48000
            props["audio-bitrate"] = "640000"
            props["demuxer-cache-duration"] = "3.5"
            props["frame-drop-count"] = "2"
            props["audio-out-params/channel-count"] = 6
            props["cache-pause-initial"] = "yes"
            props["cache-pause-wait"] = "4.0"
            props["demuxer-readahead-secs"] = "12.0"
        }
        val load = LoadState(currentVideoCodec = "hevc")
        val info = newInfo(
            core = core,
            load = load,
            directRender = MutableStateFlow(true),
            currentUrl = { "http://panel.test/live/alice/secret/42.ts" },
            isLiveContent = { true },
            prerollOverrideSecs = { 4 },
            multichannelAllowed = { true },
        )

        val rows = info.streamInfo().associate { it.label to it.value }
        assertEquals(StreamInfoValue.Engine(StreamEngine.MPV), rows[StreamInfoLabel.ENGINE])
        assertEquals(StreamInfoValue.Format(StreamFormatLabels.MP4), rows[StreamInfoLabel.FORMAT])
        assertEquals(
            StreamInfoValue.Video(codec = "hevc", width = 3840, height = 2160, fps = 50.0, bitDepth = 10),
            rows[StreamInfoLabel.VIDEO],
        )
        assertEquals(StreamInfoValue.Hdr(StreamHdrMode.HDR10_PQ), rows[StreamInfoLabel.HDR])
        assertEquals(
            StreamInfoValue.Interlacing(InterlaceState.DEINTERLACED_BY_DEVICE),
            rows[StreamInfoLabel.INTERLACING],
        )
        assertEquals(StreamInfoValue.Bitrate(18_000_000L), rows[StreamInfoLabel.BITRATE])
        assertEquals(
            StreamInfoValue.Decoder(DecoderKind.NAMED, name = "mediacodec", direct = true, hardware = true),
            rows[StreamInfoLabel.DECODER],
        )
        assertEquals(
            StreamInfoValue.Audio(codec = "EAC3", channelCount = 6, sampleRateHz = 48000, bitsPerSecond = 640_000L),
            rows[StreamInfoLabel.AUDIO],
        )
        assertEquals(StreamInfoValue.Buffer(bufferedMs = 3500L, droppedFrames = 2L), rows[StreamInfoLabel.BUFFER])
        assertEquals(
            StreamInfoValue.AudioOutput(kind = AudioOutputKind.PCM, channelCount = 6, multichannelAllowed = true, fallbackReason = null),
            rows[StreamInfoLabel.AUDIO_OUTPUT],
        )
        assertEquals(
            StreamInfoValue.LiveBuffer(
                prerollEnabled = true,
                prerollSeconds = 4.0,
                readaheadSeconds = 12.0,
                playlistOverride = true,
            ),
            rows[StreamInfoLabel.LIVE_BUFFER],
        )
        val source = rows[StreamInfoLabel.SOURCE] as StreamInfoValue.Source
        assertTrue(source.url, !source.url.contains("alice") && !source.url.contains("secret"))
    }

    @Test
    fun `streamInfo reports software GPU decoder and player deinterlacing when not on direct path`() = runTest {
        val core = FakeMpvCore().apply {
            props["demuxer"] = "customfmt"
            props["width"] = 1920
            props["height"] = 1080
            props["video-params/pixelformat"] = "yuv420p"
            props["video-params/gamma"] = "hlg"
            props["video-frame-info/interlaced"] = "yes"
            props["deinterlace-active"] = "yes"
            props["hwdec-current"] = "no"
        }
        val info = newInfo(
            core = core,
            directRender = MutableStateFlow(false),
            isLiveContent = { false },
        )

        val rows = info.streamInfo().associate { it.label to it.value }
        assertEquals(StreamInfoValue.Format("CUSTOMFMT"), rows[StreamInfoLabel.FORMAT])
        assertEquals(StreamInfoValue.Video(width = 1920, height = 1080, bitDepth = 8), rows[StreamInfoLabel.VIDEO])
        assertEquals(StreamInfoValue.Hdr(StreamHdrMode.HLG), rows[StreamInfoLabel.HDR])
        assertEquals(
            StreamInfoValue.Interlacing(InterlaceState.DEINTERLACED_BY_PLAYER),
            rows[StreamInfoLabel.INTERLACING],
        )
        assertEquals(
            StreamInfoValue.Decoder(kind = DecoderKind.SOFTWARE, direct = false, gpu = true),
            rows[StreamInfoLabel.DECODER],
        )
        assertNull(rows[StreamInfoLabel.LIVE_BUFFER])
    }

    @Test
    fun `streamInfo reports Exo handoff engine mode, Exo rows, and redacted source`() = runTest {
        val exoRow = StreamInfoRow(StreamInfoLabel.FORMAT, StreamInfoValue.Format(StreamFormatLabels.MKV))
        val item = ItemState(exoPrimaryThisItem = true, exoVodFallback = true)
        val info = newInfo(
            core = null,
            item = item,
            exoActive = { true },
            exoStreamInfo = { listOf(exoRow) },
            currentUrl = { "http://panel.test/movie/alice/secret/99.mkv" },
        )

        val preferred = info.streamInfo()
        assertEquals(
            StreamInfoRow(StreamInfoLabel.ENGINE, StreamInfoValue.Engine(StreamEngine.EXOPLAYER, StreamEngineMode.PREFERRED)),
            preferred[0],
        )
        assertEquals(exoRow, preferred[1])
        val source = preferred[2].value as StreamInfoValue.Source
        assertTrue(source.url, !source.url.contains("alice") && !source.url.contains("secret"))

        item.exoPrimaryThisItem = false
        assertEquals(
            StreamInfoRow(StreamInfoLabel.ENGINE, StreamInfoValue.Engine(StreamEngine.EXOPLAYER, StreamEngineMode.FALLBACK)),
            info.streamInfo()[0],
        )

        item.exoVodFallback = false
        assertEquals(
            StreamInfoRow(
                StreamInfoLabel.ENGINE,
                StreamInfoValue.Engine(StreamEngine.EXOPLAYER, StreamEngineMode.IMAGE_SUBTITLE_HANDOFF),
            ),
            info.streamInfo()[0],
        )
    }

    @Test
    fun `videoDemuxFps reads selected video track demux-fps and ignores unselected or sub-1fps values`() {
        val core = FakeMpvCore().apply {
            props["track-list/count"] = 3
            props["track-list/0/type"] = "audio"
            props["track-list/0/selected"] = true
            props["track-list/0/demux-fps"] = "48.0"
            props["track-list/1/type"] = "video"
            props["track-list/1/selected"] = false
            props["track-list/1/demux-fps"] = "25.0"
            props["track-list/2/type"] = "video"
            props["track-list/2/selected"] = true
            props["track-list/2/demux-fps"] = "50.0"
        }

        assertEquals(50.0f, MpvStreamInfo.videoDemuxFps(core)!!, 0.001f)

        core.props["track-list/2/demux-fps"] = "0.5"
        assertNull(MpvStreamInfo.videoDemuxFps(core))
    }
}
