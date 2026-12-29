package tv.own.owntv.features.library

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.download.DownloadServerProfile
import tv.own.owntv.core.files.FilePlace
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.files.FilePlaces
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.model.MediaType

/** What stands where in the Library's lists, and which item takes the focus of one that is gone. */
class LibraryRulesTest {

    private fun download(id: Long, status: DownloadStatus) = DownloadEntity(
        id = id, profileId = 1, mediaType = MediaType.MOVIE, itemId = id, title = "Film $id", streamUrl = "", status = status, createdAt = id,
    )

    @Test
    fun `what loads now comes first, then the queue, and finished ones apart`() {
        val (waiting, ready) = downloadRows(
            listOf(
                download(4, DownloadStatus.COMPLETED), download(3, DownloadStatus.RUNNING),
                download(2, DownloadStatus.QUEUED), download(1, DownloadStatus.PAUSED),
            ),
        )
        assertEquals(listOf(3L, 1L, 2L), waiting.map { it.id })
        assertEquals(listOf(4L), ready.map { it.id })
    }

    @Test
    fun `the item that moved up takes the focus of the one that left`() {
        assertEquals("b", successorOf("b", listOf("a", "b", "c"), listOf("b", "a")))
        assertEquals("c", successorOf("b", listOf("a", "b", "c"), listOf("a", "c")))
        assertEquals("b", successorOf("c", listOf("a", "b", "c"), listOf("a", "b")))
        assertEquals(null, successorOf("a", listOf("a"), emptyList()))
    }

    @Test
    fun `a line counts the titles above it`() {
        val groups = listOf(LibraryRow("1", "First", listOf("a", "b")), LibraryRow("2", "", listOf("c")), LibraryRow("3", "Third", listOf("d")))
        assertEquals(listOf(1, 2, 3, 5), listOf("a", "b", "c", "d").map { lineOf(it, groups) { key -> key } })
        assertEquals(1, groups.rowOf("c") { it })
        assertEquals(null, groups.rowOf("x") { it })
    }

    @Test
    fun `minutes left and the part played`() {
        assertEquals(null, minutesLeft(0, 60_000))
        assertEquals(null, minutesLeft(60_000, 60_000))
        assertEquals(1L, minutesLeft(59_000, 60_000))
        assertEquals(10L, minutesLeft(60_000, 660_000))
        assertEquals(0.5f, playedPart(30, 60), 0f)
        assertEquals(0f, playedPart(30, 0), 0f)
    }

    @Test
    fun `a recording's bar stays inside its window`() {
        val r = RecordingEntity(
            profileId = 1, sourceId = 1, channelId = 1, channelName = "Channel", streamUrl = "", title = "News",
            programmeStartMs = 100, programmeStopMs = 200, startMs = 100, stopMs = 200,
        )
        assertEquals(listOf(0f, 0.5f, 1f), listOf(50L, 150L, 900L).map { recordedPart(r, it) })
    }

    @Test
    fun `a saved folder opens in the closest place above it`() {
        val drive = DevicePlace(File("/storage/main"), "This device", DevicePlaceKind.DRIVE)
        val added = DevicePlace(File("/storage/main/Videos"), "Videos")
        val places = listOf(drive, added)
        assertEquals(OpenFolder(added.key, listOf("Trips", "2026")), folderAt("/storage/main/Videos/Trips/2026", places))
        assertEquals(OpenFolder(added.key), folderAt("/storage/main/Videos", places))
        assertEquals(OpenFolder(drive.key, listOf("Videos2")), folderAt("/storage/main/Videos2", places))
        assertEquals(null, folderAt("/storage/stick", places))
        assertEquals(null, folderAt(null, places))
        assertEquals(File("/storage/main/Videos/Trips"), added.at(listOf("Trips")))
    }

    @Test
    fun `a server without an added folder is there whole, and a folder without its server is not`() {
        val server = DownloadServerProfile("one", "Home", "https://example.com/dav", "")
        val folder = FilePlace(FilePlaceKind.WEBDAV, "Media/Films", "Films", "one")
        val gone = FilePlace(FilePlaceKind.WEBDAV, "Old", "Old", "two")
        assertEquals(listOf(emptyList<String>()), serverPlaces(FilePlaces(listOf(gone)), listOf(server)).map { it.path })
        assertEquals(listOf(listOf("Media", "Films")), serverPlaces(FilePlaces(listOf(folder, gone)), listOf(server)).map { it.path })
        assertEquals(emptyList<ServerPlace>(), serverPlaces(FilePlaces(listOf(folder)), emptyList()))
    }
}
