package tv.own.owntv.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind

class PlaybackQueueTest {

    private fun audioItem(name: String, path: String = "/music/$name.mp3"): PlaylistItem {
        val file = LocalFile(
            location = path,
            name = "$name.mp3",
            kind = LocalFileKind.AUDIO,
            sizeBytes = 1024L,
            modifiedAt = 0L,
        )
        return PlaylistItem(
            url = path,
            meta = MediaMeta(title = name, kind = MediaKind.AUDIO, localFile = file),
        )
    }

    private fun episodeItem(name: String): PlaylistItem =
        PlaylistItem(
            url = "http://example.invalid/$name.mkv",
            meta = MediaMeta(title = name, kind = MediaKind.VIDEO),
        )

    @Test
    fun `shuffle keeps current index first and publishes shuffled queue order`() {
        val items = listOf(audioItem("A"), audioItem("B"), audioItem("C"), audioItem("D"))
        val loaded = mutableListOf<PlaylistItem>()
        val changed = mutableListOf<Int>()
        val queue = PlaybackQueue(
            activeLocalFile = { null },
            currentUrl = { null },
            onLoadItem = { loaded += it },
            onQueueItemChanged = { changed += it },
            shuffler = { it.reversed() },
        )

        queue.prepareQueue(items, startIndex = 1, userAgent = null, preserveAudioOrder = false)
        queue.updateNav()
        queue.toggleAudioShuffle()

        assertTrue(queue.audioShuffle.value)
        // Current track (index 1 = "B") is first, remaining [0, 2, 3] reversed -> [3, 2, 0] ("D", "C", "A")
        assertEquals(listOf("B", "D", "C", "A"), queue.audioQueue.value.items.map { it.title })
        assertEquals(0, queue.audioQueue.value.index)
        assertEquals("D", queue.nextUpTitle.value)
        assertEquals(NavState(hasPrev = false, hasNext = true), queue.nav.value)

        queue.next()
        assertEquals(3, queue.playlistIndex)
        assertEquals("D", loaded.single().meta.title)
        assertEquals(listOf(3), changed)
    }

    @Test
    fun `repeat modes OFF ONE ALL control nav wrapping and end-of-track advance`() {
        val items = listOf(audioItem("A"), audioItem("B"))
        val loaded = mutableListOf<String?>()
        val queue = PlaybackQueue(
            activeLocalFile = { null },
            currentUrl = { null },
            onLoadItem = { loaded += it.meta.title },
            onQueueItemChanged = {},
        )

        queue.prepareQueue(items, startIndex = 1, userAgent = null, preserveAudioOrder = false)
        queue.updateNav()

        // Default OFF at last item: no wrap, end of track stops
        assertEquals(AudioRepeat.OFF, queue.audioRepeat.value)
        assertEquals(NavState(hasPrev = true, hasNext = false), queue.nav.value)
        queue.advanceAudioOnEnd()
        assertTrue(loaded.isEmpty())

        // Cycle to ALL: wraps around on next/previous and end-of-track
        queue.cycleAudioRepeat()
        assertEquals(AudioRepeat.ALL, queue.audioRepeat.value)
        assertEquals(NavState(hasPrev = true, hasNext = true), queue.nav.value)
        queue.advanceAudioOnEnd()
        assertEquals(0, queue.playlistIndex)
        assertEquals(listOf("A"), loaded)

        // Cycle to ONE: repeats current track at end-of-track, no nav wrap
        queue.cycleAudioRepeat()
        assertEquals(AudioRepeat.ONE, queue.audioRepeat.value)
        assertEquals(NavState(hasPrev = false, hasNext = true), queue.nav.value)
        queue.advanceAudioOnEnd()
        assertEquals(0, queue.playlistIndex)
        assertEquals(listOf("A", "A"), loaded)
    }

    @Test
    fun `deleteLocalFile rejects active or opened file without calling action`() = runBlocking {
        val items = listOf(audioItem("A", "/music/a.mp3"), audioItem("B", "/music/b.mp3"))
        var active: String? = "/music/a.mp3"
        var opened: String? = null
        val queue = PlaybackQueue(
            activeLocalFile = { active },
            currentUrl = { opened },
            onLoadItem = {},
            onQueueItemChanged = {},
        )
        queue.prepareQueue(items, startIndex = 0, userAgent = null, preserveAudioOrder = false)
        queue.updateNav()

        var called = false
        assertFalse(queue.deleteLocalFile(items[0].meta.localFile!!) { called = true; true })
        assertFalse(called)

        active = null
        opened = "/music/b.mp3"
        assertFalse(queue.deleteLocalFile(items[1].meta.localFile!!) { called = true; true })
        assertFalse(called)
    }

    @Test
    fun `deleteLocalFile shifts playlistIndex and shuffledAudioOrder when removing earlier item`() = runBlocking {
        val items = listOf(
            audioItem("A", "/music/a.mp3"),
            audioItem("B", "/music/b.mp3"),
            audioItem("C", "/music/c.mp3"),
        )
        val queue = PlaybackQueue(
            activeLocalFile = { "/music/c.mp3" },
            currentUrl = { "/music/c.mp3" },
            onLoadItem = {},
            onQueueItemChanged = {},
            shuffler = { it },
        )
        queue.prepareQueue(items, startIndex = 2, userAgent = null, preserveAudioOrder = false)
        queue.toggleAudioShuffle()
        // Order before delete: [2 ("C"), 0 ("A"), 1 ("B")]
        assertEquals(listOf("C", "A", "B"), queue.audioQueue.value.items.map { it.title })

        val deleted = queue.deleteLocalFile(items[0].meta.localFile!!) { true }
        assertTrue(deleted)
        assertEquals(1, queue.playlistIndex)
        assertEquals("C", queue.currentItem?.meta?.title)
        assertEquals(listOf("C", "B"), queue.audioQueue.value.items.map { it.title })
        assertEquals(0, queue.audioQueue.value.index)
        assertEquals("B", queue.nextUpTitle.value)
    }

    @Test
    fun `deleteLocalFile clears deletingFiles on failure and allows retry`() = runBlocking {
        val items = listOf(audioItem("A", "/music/a.mp3"), audioItem("B", "/music/b.mp3"))
        val queue = PlaybackQueue(
            activeLocalFile = { "/music/a.mp3" },
            currentUrl = { "/music/a.mp3" },
            onLoadItem = {},
            onQueueItemChanged = {},
        )
        queue.prepareQueue(items, startIndex = 0, userAgent = null, preserveAudioOrder = false)
        queue.updateNav()

        // First attempt returns false (failure) — item stays in queue and deletingFiles is cleared
        assertFalse(queue.deleteLocalFile(items[1].meta.localFile!!) { false })
        assertEquals(2, queue.playlist.size)

        // Second attempt throws — deletingFiles is still cleared in finally
        val threw = runCatching {
            queue.deleteLocalFile(items[1].meta.localFile!!) { error("disk full") }
        }.isFailure
        assertTrue(threw)
        assertEquals(2, queue.playlist.size)

        // Third attempt succeeds because deletingFiles was cleaned up
        assertTrue(queue.deleteLocalFile(items[1].meta.localFile!!) { true })
        assertEquals(1, queue.playlist.size)
        assertNull(queue.nextUpTitle.value)
    }

    @Test
    fun `deleteLocalFile blocks concurrent delete of same file while in flight`() = runBlocking {
        val items = listOf(audioItem("A", "/music/a.mp3"), audioItem("B", "/music/b.mp3"))
        val queue = PlaybackQueue(
            activeLocalFile = { "/music/a.mp3" },
            currentUrl = { "/music/a.mp3" },
            onLoadItem = {},
            onQueueItemChanged = {},
        )
        queue.prepareQueue(items, startIndex = 0, userAgent = null, preserveAudioOrder = false)
        queue.updateNav()

        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Boolean>()
        val first = async {
            queue.deleteLocalFile(items[1].meta.localFile!!) {
                started.complete(Unit)
                gate.await()
            }
        }
        started.await()
        assertFalse(queue.deleteLocalFile(items[1].meta.localFile!!) { true })
        gate.complete(true)
        assertTrue(first.await())
    }

    @Test
    fun `episode queue exposes linear nav and nextUp without wrapping`() {
        val items = listOf(episodeItem("E1"), episodeItem("E2"))
        val queue = PlaybackQueue(
            activeLocalFile = { null },
            currentUrl = { null },
            onLoadItem = {},
            onQueueItemChanged = {},
        )
        queue.prepareQueue(items, startIndex = 0, userAgent = "CustomUA", preserveAudioOrder = false)
        queue.updateNav()

        assertEquals("CustomUA", queue.queueUserAgent)
        assertFalse(queue.isAudioQueue())
        assertEquals(NavState(hasPrev = false, hasNext = true), queue.nav.value)
        assertEquals("E2", queue.nextUpTitle.value)
        assertTrue(queue.hasNextInPlaylist)

        queue.clear()
        assertTrue(queue.isEmpty)
        assertEquals(NavState(hasPrev = false, hasNext = false), queue.nav.value)
        assertNull(queue.nextUpTitle.value)
    }
}
