package tv.own.owntv.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFiles
import tv.own.owntv.core.player.EnginePreference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalFilePlaybackTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a video file follows the engine choice of films`() {
        val engine = play(LocalFileKind.VIDEO)
        assertEquals("film", engine.started)
        assertNull(engine.override)
    }

    @Test
    fun `music keeps its own engine`() {
        val engine = play(LocalFileKind.AUDIO)
        assertEquals("song", engine.started)
        assertEquals(EnginePreference.MPV_FIRST, engine.override)
    }

    private fun play(kind: LocalFileKind): QueueEngine = runBlocking {
        folder.newFile("film.mkv")
        folder.newFile("song.mp3")
        val listing = LocalFiles.list(folder.root)
        val visible = listing.visible(tv.own.owntv.core.files.FileSort.NAME, descending = false)
        QueueEngine().also {
            it.playLocalFiles(RuntimeEnvironment.getApplication(), listing, visible, visible.first { file -> file.kind == kind })
        }
    }

    private class QueueEngine : PlaybackEngine {
        var started: String? = null
        var override: EnginePreference? = null

        override fun playQueue(
            items: List<PlaylistItem>,
            startIndex: Int,
            startPositionMs: Long,
            userAgent: String?,
            backendOverride: EnginePreference?,
            startPaused: Boolean,
        ) {
            started = items[startIndex].meta.title
            override = backendOverride
        }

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
