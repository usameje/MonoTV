package tv.own.owntv.player

import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.player.ItemPrefs

@UnstableApi
class MpvTrackManagerTest {

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    private class Harness(
        var isLive: Boolean = false,
        var url: String? = "https://example.com/movie.mkv",
        var exoActive: Boolean = false,
        var glUnsupported: Boolean = false,
        var preferSdr: Boolean = false,
        var qualityCap: Int? = null,
        var softwareAbove1080p: Boolean = false,
        var audioOnly: Boolean = false,
        var initialized: Boolean = true,
    ) {
        val core = FakeMpvCore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val load = LoadState()
        val item = ItemState()
        val audioCount = MutableStateFlow(0)
        val subCount = MutableStateFlow(0)
        val audioDelayRemembered = MutableStateFlow(false)
        val ccOverrides = mutableListOf<Boolean>()
        val handoffs = mutableListOf<TrackOption>()
        val reverts = mutableListOf<Int?>()
        val toasts = mutableListOf<PlaybackFailure>()
        val rememberedAudio = mutableListOf<Pair<String, String>>()
        val rememberedSubs = mutableListOf<Pair<String, String>>()
        val activeSubIdentities = mutableListOf<String?>()
        val userDelayChanges = mutableListOf<Int>()
        var prefsResult: ItemPrefs? = null
        var tracksResult: Pair<String?, String?>? = null

        val manager = MpvTrackManager(
            scope = scope,
            prefsFor = { prefsResult },
            tracksFor = { tracksResult },
            rememberAudioLangStore = { k, l -> rememberedAudio += k to l },
            rememberSubtitleLangStore = { k, l -> rememberedSubs += k to l },
            originalLanguageOf = { null },
            audioCount = audioCount,
            subCount = subCount,
            audioDelayRemembered = audioDelayRemembered,
            audioOnly = { audioOnly },
            isInitialized = { initialized },
            mpv = { core },
            isLiveContent = { isLive },
            currentUrl = { url },
            loadGeneration = { 1 },
            load = { load },
            item = { item },
            exoActive = { exoActive },
            exoEngine = { null },
            glUnsupported = { glUnsupported },
            preferSdr = { preferSdr },
            qualityCap = { qualityCap },
            softwareAbove1080p = { softwareAbove1080p },
            prefAudioLang = { "" },
            applyAudioDelay = {},
            setZoomMode = {},
            setVolume = {},
            setCcSoftwareOverride = { ccOverrides += it },
            handoffToExo = { handoffs += it },
            revertToMpv = { reverts += it },
            toastFailure = { toasts += it },
            mpvAsync = { block -> core.block() },
        ).also {
            it.onActiveSubtitleChanged = { id -> activeSubIdentities += id }
            it.onSubtitleDelayUserChange = { ms -> userDelayChanges += ms }
        }
    }

    private fun harness(block: Harness.() -> Unit = {}): Harness =
        Harness().apply {
            scopes += scope
            block()
        }

    @Test
    fun `notifyActiveSubtitle formats external path, embedded ordinal+lang, and null`() {
        val h = harness()
        h.manager.sessionExternalSubs.add(
            OwnTVPlayer.ExternalSub(path = "/subs/movie.en.srt", title = "English — OpenSubtitles", lang = "en"),
        )

        val externalTrack = TrackOption(
            label = "English — OpenSubtitles",
            mpvId = 10,
            selected = true,
            lang = "en",
            typeIndex = 2,
            labelKind = TrackLabelKind.SUBTITLE,
        )
        val embeddedTrack = TrackOption(
            label = "French",
            mpvId = 2,
            selected = true,
            lang = "fr",
            typeIndex = 1,
            labelKind = TrackLabelKind.SUBTITLE,
        )
        val embeddedNoLang = TrackOption(
            label = "Track 3",
            mpvId = 3,
            selected = true,
            lang = null,
            typeIndex = 3,
            labelKind = TrackLabelKind.SUBTITLE,
        )

        h.manager.notifyActiveSubtitle(externalTrack)
        h.manager.notifyActiveSubtitle(embeddedTrack)
        h.manager.notifyActiveSubtitle(embeddedNoLang)
        h.manager.notifyActiveSubtitle(null)

        assertEquals(
            listOf("path:/subs/movie.en.srt", "emb:1:fr", "emb:3:", null),
            h.activeSubIdentities,
        )
    }

    @Test
    fun `selecting CC track triggers ccSoftwareOverride when viable and clears on disable`() {
        val h = harness()
        h.load.currentHeightPx = 1080
        val ccTrack = TrackOption(
            label = "CC 1",
            mpvId = 4,
            selected = false,
            codec = "eia_608",
            lang = "en",
            typeIndex = 0,
            labelKind = TrackLabelKind.SUBTITLE,
        )
        val srtTrack = TrackOption(
            label = "English",
            mpvId = 5,
            selected = false,
            codec = "subrip",
            lang = "en",
            typeIndex = 1,
            labelKind = TrackLabelKind.SUBTITLE,
        )
        h.manager.subTrackList.value = listOf(ccTrack, srtTrack)

        h.manager.selectSubtitle(4)
        assertEquals(listOf(true), h.ccOverrides)
        assertEquals(4, h.core.props["sid"])
        assertEquals("yes", h.core.props["sub-visibility"])
        assertTrue(h.manager.textTracks().first { it.mpvId == 4 }.selected)

        h.manager.selectSubtitle(5)
        assertEquals(listOf(true, false), h.ccOverrides)

        h.manager.disableSubtitles()
        assertEquals(listOf(true, false, false), h.ccOverrides)
        assertEquals("no", h.core.props["sid"])
        assertTrue(h.manager.textTracks().none { it.selected })
    }

    @Test
    fun `CC track does not enable software override above 1080p unless setting allows it`() {
        val h = harness { softwareAbove1080p = false }
        h.load.currentHeightPx = 2160
        h.manager.subTrackList.value = listOf(
            TrackOption(
                label = "CC 1",
                mpvId = 4,
                selected = false,
                codec = "eia_708",
                lang = "en",
                typeIndex = 0,
                labelKind = TrackLabelKind.SUBTITLE,
            ),
        )

        h.manager.selectSubtitle(4)
        assertEquals(listOf(false), h.ccOverrides)

        h.softwareAbove1080p = true
        h.manager.selectSubtitle(4)
        assertEquals(listOf(false, true), h.ccOverrides)
    }

    @Test
    fun `bitmap subtitle on VOD triggers Exo handoff and never on live`() {
        val pgsTrack = TrackOption(
            label = "English PGS",
            mpvId = 7,
            selected = false,
            image = true,
            codec = "hdmv_pgs_subtitle",
            lang = "en",
            typeIndex = 0,
            labelKind = TrackLabelKind.SUBTITLE,
        )

        val vod = harness { isLive = false }
        vod.manager.subTrackList.value = listOf(pgsTrack)
        vod.manager.selectSubtitle(7)
        assertEquals(listOf(pgsTrack), vod.handoffs)
        assertTrue(vod.toasts.isEmpty())

        val live = harness { isLive = true }
        live.manager.subTrackList.value = listOf(pgsTrack)
        live.manager.trackRecall = TrackRecall("live:1")
        live.manager.selectSubtitle(7)
        assertTrue(live.handoffs.isEmpty())
        assertEquals(listOf(PlaybackFailure.ImageFormat), live.toasts)
        assertTrue(live.rememberedSubs.isEmpty())
        assertFalse(live.manager.textTracks().single().selected)
    }

    @Test
    fun `video quality heights are published and pick resets when URL changes`() {
        val h = harness { url = "https://example.com/stream-a.m3u8" }
        val tracks = listOf(1 to 1080, 2 to 720, 3 to 480)

        h.manager.onMpvVideoTracksLoaded(tracks)
        assertEquals(listOf(1080, 720, 480), h.manager.videoQualities.value)
        assertNull(h.manager.videoQualityPick.value)

        h.manager.selectVideoQuality(720)
        assertEquals(720, h.manager.videoQualityPick.value)
        assertEquals(2, h.core.props["vid"])

        // Same URL reload preserves the user's pick.
        h.manager.onMpvVideoTracksLoaded(tracks)
        assertEquals(720, h.manager.videoQualityPick.value)
        assertEquals(2, h.core.props["vid"])

        // Switching to a different URL resets pick back to Auto (null).
        h.url = "https://example.com/stream-b.m3u8"
        h.manager.onMpvVideoTracksLoaded(tracks)
        assertNull(h.manager.videoQualityPick.value)
        assertEquals(listOf(1080, 720, 480), h.manager.videoQualities.value)
    }

    @Test
    fun `applyMpvVideoQuality is a no-op in audioOnly mode`() {
        val h = harness { audioOnly = true }
        h.manager.onMpvVideoTracksLoaded(listOf(1 to 1080, 2 to 720))
        h.manager.selectVideoQuality(720)
        assertNull(h.core.props["vid"])
    }

    @Test
    fun `queryTracks flags bitmap subtitle codecs and computes typeIndex`() {
        val h = harness()
        h.core.props["track-list/count"] = 3
        h.core.props["track-list/0/type"] = "audio"
        h.core.props["track-list/0/id"] = 1
        h.core.props["track-list/0/title"] = "Stereo"
        h.core.props["track-list/0/lang"] = "en"
        h.core.props["track-list/0/codec"] = "aac"
        h.core.props["track-list/0/selected"] = true

        h.core.props["track-list/1/type"] = "sub"
        h.core.props["track-list/1/id"] = 1
        h.core.props["track-list/1/title"] = "English"
        h.core.props["track-list/1/lang"] = "en"
        h.core.props["track-list/1/codec"] = "subrip"
        h.core.props["track-list/1/selected"] = false

        h.core.props["track-list/2/type"] = "sub"
        h.core.props["track-list/2/id"] = 2
        h.core.props["track-list/2/title"] = "PGS"
        h.core.props["track-list/2/lang"] = "ar"
        h.core.props["track-list/2/codec"] = "hdmv_pgs_subtitle"
        h.core.props["track-list/2/selected"] = true

        val subs = h.manager.queryTracks("sub")
        assertEquals(2, subs.size)
        assertFalse(subs[0].image)
        assertEquals(0, subs[0].typeIndex)
        assertEquals(TrackLabelKind.SUBTITLE, subs[0].labelKind)
        assertTrue(subs[1].image)
        assertEquals(1, subs[1].typeIndex)
        assertTrue(subs[1].selected)
    }

    @Test
    fun `subtitleTimingAvailable and delay adjustment clamp and notify only on user change`() {
        val h = harness()
        val textSub = TrackOption(
            label = "English",
            mpvId = 1,
            selected = true,
            image = false,
            lang = "en",
            typeIndex = 0,
            labelKind = TrackLabelKind.SUBTITLE,
        )
        h.manager.subTrackList.value = listOf(textSub)
        assertTrue(h.manager.subtitleTimingAvailable())

        h.manager.applySubtitleDelay(500)
        assertEquals(500, h.manager.subDelayMs.value)
        assertEquals(0.5, h.core.props["sub-delay"])
        assertTrue(h.userDelayChanges.isEmpty())

        h.manager.adjustSubtitleDelay(40_000)
        assertEquals(30_000, h.manager.subDelayMs.value)
        assertEquals(listOf(30_000), h.userDelayChanges)

        h.manager.resetSubtitleDelay()
        assertEquals(0, h.manager.subDelayMs.value)
        assertEquals(listOf(30_000, 0), h.userDelayChanges)

        h.isLive = true
        assertFalse(h.manager.subtitleTimingAvailable())
    }
}
