package tv.own.owntv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileProgress
import tv.own.owntv.core.files.LocalFileKind

@OptIn(ExperimentalCoroutinesApi::class)
class LocalFileSessionTest {

    private class FakeRelay(override val url: String) : LocalFileSession.RelayHandle {
        var closed = false
        override fun close() {
            closed = true
        }
    }

    private fun localMeta(path: String, sizeBytes: Long? = 4096L, profileId: Long? = 1L): MediaMeta =
        MediaMeta(
            title = "Movie",
            localFile = LocalFile(
                location = path,
                name = "movie.mkv",
                kind = LocalFileKind.VIDEO,
                sizeBytes = sizeBytes,
                modifiedAt = 0L,
            ),
            localProfileId = profileId,
        )

    @Test
    fun `saveLocalPosition skips before playback started or with unknown duration and deduplicates unchanged positions`() {
        val scope = TestScope(StandardTestDispatcher())
        var meta = localMeta("/movies/a.mkv")
        var duration = 0L
        var position = 12_000L
        var started = false
        val saved = mutableListOf<LocalFileProgress>()

        val session = LocalFileSession(
            scope = scope,
            localProgress = null,
            contentFds = null,
            currentMeta = { meta },
            durationMs = { duration },
            positionMs = { position },
            playbackStarted = { started },
            onMain = { it() },
            saveProgress = { saved += it },
            nowMs = { 999L },
        )

        session.trackLocalFile(meta)
        assertEquals("/movies/a.mkv", session.activeLocalFile.value)

        // Unknown duration -> skipped
        session.saveLocalPosition()
        assertTrue(saved.isEmpty())

        // Known duration, but neither mpv nor Exo started -> skipped
        duration = 60_000L
        session.saveLocalPosition()
        assertTrue(saved.isEmpty())

        // Playback started -> saved once
        started = true
        session.saveLocalPosition()
        assertEquals(1, saved.size)
        assertEquals(LocalFileProgress(1L, "/movies/a.mkv", 4096L, 12_000L, 60_000L, 999L), saved.single())

        // Unchanged position -> deduplicated
        session.saveLocalPosition()
        assertEquals(1, saved.size)

        // New position -> saved again (clamped to duration)
        position = 75_000L
        session.saveLocalPosition()
        assertEquals(2, saved.size)
        assertEquals(60_000L, saved.last().positionMs)

        // Periodic 10s save loop also runs while tracked and stops after stop()
        position = 30_000L
        scope.advanceTimeBy(10_000)
        scope.runCurrent()
        assertEquals(3, saved.size)
        assertEquals(30_000L, saved.last().positionMs)

        session.stop()
        assertNull(session.activeLocalFile.value)
        position = 45_000L
        scope.advanceTimeBy(20_000)
        scope.runCurrent()
        assertEquals(3, saved.size)
    }

    @Test
    fun `saveLocalPosition accepts localExoStarted even when mpv playbackStarted is false`() {
        val scope = TestScope(StandardTestDispatcher())
        val meta = localMeta("/movies/exo.mkv")
        val saved = mutableListOf<LocalFileProgress>()

        val session = LocalFileSession(
            scope = scope,
            localProgress = null,
            contentFds = null,
            currentMeta = { meta },
            durationMs = { 100_000L },
            positionMs = { 5_000L },
            playbackStarted = { false },
            onMain = { it() },
            saveProgress = { saved += it },
            nowMs = { 123L },
        )

        session.trackLocalFile(meta)
        session.localExoStarted = true
        session.saveLocalPosition()

        assertEquals(1, saved.size)
        assertEquals(5_000L, saved.single().positionMs)
        session.stop()
    }

    @Test
    fun `openRelayFor closes previous relay on item switch, stop, and release`() {
        val scope = TestScope(StandardTestDispatcher())
        val created = mutableListOf<FakeRelay>()
        val callbacks = mutableListOf<(LocalFileSession.RelayHandle) -> Unit>()

        val session = LocalFileSession(
            scope = scope,
            localProgress = null,
            contentFds = null,
            currentMeta = { MediaMeta() },
            durationMs = { 0L },
            positionMs = { 0L },
            playbackStarted = { false },
            onMain = { it() },
            saveProgress = null,
            openRelay = { url, onUnavailable ->
                if (url.endsWith("fail")) null else FakeRelay("http://127.0.0.1:9999/${created.size}").also {
                    created += it
                    callbacks += onUnavailable
                }
            },
        )

        var unreachableCount = 0
        val remoteA = "remote-file://server1/a.mkv"
        val remoteB = "remote-file://server1/b.mkv"

        // Plain URL leaves relay null and returns url unchanged
        assertTrue(session.openRelayFor("http://example.invalid/stream.ts") { unreachableCount++ })
        assertEquals("http://example.invalid/stream.ts", session.sourceUrl("http://example.invalid/stream.ts"))

        // Opening remote A creates relay 0
        assertTrue(session.openRelayFor(remoteA) { unreachableCount++ })
        assertEquals(1, created.size)
        assertFalse(created[0].closed)
        assertEquals("http://127.0.0.1:9999/0", session.sourceUrl(remoteA))

        // Switching to remote B closes relay 0 and opens relay 1
        assertTrue(session.openRelayFor(remoteB) { unreachableCount++ })
        assertTrue(created[0].closed)
        assertFalse(created[1].closed)
        assertEquals("http://127.0.0.1:9999/1", session.sourceUrl(remoteB))

        // Stale unreachable callback from relay 0 is ignored; active relay 1 triggers callback
        callbacks[0](created[0])
        assertEquals(0, unreachableCount)
        callbacks[1](created[1])
        assertEquals(1, unreachableCount)

        // stop() closes active relay
        session.stop()
        assertTrue(created[1].closed)

        // Opening remote that fails returns false
        assertFalse(session.openRelayFor("remote-file://server1/fail") { unreachableCount++ })

        // release() closes active relay
        assertTrue(session.openRelayFor(remoteA) { unreachableCount++ })
        assertFalse(created[2].closed)
        session.release()
        assertTrue(created[2].closed)
    }
}
