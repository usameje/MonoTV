package tv.own.owntv.mobile.ui.player

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.SubtitleOutput
import tv.own.owntv.player.TrackOption
import tv.own.owntv.player.ZoomMode

class VideoStagePolicyTest {

    @Test
    fun resolveMobileSubtitleOverlayKind_returnsNoneForNone_andMatchesTextAndCues() {
        assertEquals(MobileSubtitleOverlayKind.NONE, resolveMobileSubtitleOverlayKind(SubtitleOutput.None))
        assertEquals(
            MobileSubtitleOverlayKind.TEXT,
            resolveMobileSubtitleOverlayKind(SubtitleOutput.Text("Caption line")),
        )
        assertEquals(
            MobileSubtitleOverlayKind.CUES,
            resolveMobileSubtitleOverlayKind(SubtitleOutput.Cues(emptyList())),
        )
    }

    @Test
    fun resolveVideoStageEngine_selectsExoWhenLiveOnExoOrPreviewing_elsePrimary() {
        val exo = StubEngine("EXO")
        val primary = StubEngine("MPV")

        assertSame(primary, resolveVideoStageEngine(liveOnExo = false, previewing = false, exo, primary))
        assertSame(exo, resolveVideoStageEngine(liveOnExo = true, previewing = false, exo, primary))
        assertSame(exo, resolveVideoStageEngine(liveOnExo = false, previewing = true, exo, primary))
        assertSame(exo, resolveVideoStageEngine(liveOnExo = true, previewing = true, exo, primary))
    }

    private class StubEngine(label: String) : PlaybackEngine {
        override val backendLabel = MutableStateFlow<String?>(label)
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
