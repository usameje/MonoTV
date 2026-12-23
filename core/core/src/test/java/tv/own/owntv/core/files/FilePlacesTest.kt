package tv.own.owntv.core.files

import org.junit.Assert.assertEquals
import org.junit.Test

class FilePlacesTest {
    private val device = FilePlace(FilePlaceKind.DEVICE, "/storage/emulated/0/Movies", "Movies")
    private val webdav = FilePlace(FilePlaceKind.WEBDAV, "Media/Films", "Films", "server-1")

    @Test
    fun `places survive a round trip in order`() {
        val places = FilePlaces().plus(device).plus(webdav)
        assertEquals(places, FilePlaces.fromJson(places.toJson().toString()))
        assertEquals(listOf(webdav), places.of(FilePlaceKind.WEBDAV))
    }

    @Test
    fun `the same folder is added once, whatever it is called`() {
        val places = FilePlaces().plus(webdav).plus(webdav.copy(name = "Renamed"))
        assertEquals(listOf(webdav), places.places)
        assertEquals(emptyList<FilePlace>(), places.minus(webdav.copy(name = "Other")).places)
    }

    @Test
    fun `an entry this build cannot use is left out on import`() {
        val raw = """{"places":[
            {"k":"cloud","l":"x","n":"Unknown kind"},
            {"k":"device","l":"","n":"No folder"},
            {"k":"webdav","l":"Media/../etc","n":"Escapes","s":"server-1"},
            {"k":"webdav","l":"","n":"","s":"server-1"}
        ]}"""
        val places = FilePlaces.fromJson(raw).places
        assertEquals(listOf(FilePlace(FilePlaceKind.WEBDAV, "", "", "server-1")), places)
        assertEquals(emptyList<String>(), places.single().segments)
        assertEquals(FilePlaces(), FilePlaces.fromJson("not json"))
        assertEquals(FilePlaces(), FilePlaces.fromJson(null))
    }

    @Test
    fun `a Jellyfin place from an older version or backup is skipped, the others stay`() {
        val raw = """{"places":[
            {"k":"device","l":"/storage/emulated/0/Movies","n":"Movies"},
            {"k":"jellyfin","l":"abc123","n":"Films","s":"http://192.168.1.2:8096","u":"user-1"},
            {"k":"webdav","l":"Media/Films","n":"Films","s":"server-1"}
        ]}"""
        assertEquals(listOf(device, webdav), FilePlaces.fromJson(raw).places)
    }

    @Test
    fun `a copied file is named after the server's file, else given a likely extension`() {
        assertEquals("Holiday 2024.mkv", FilesDownload.fileNameOf("attachment; filename=\"Holiday 2024.mkv\"", "Holiday", audio = false))
        assertEquals("Lied é.flac", FilesDownload.fileNameOf("attachment; filename*=UTF-8''Lied%20%C3%A9.flac", "Lied", audio = true))
        assertEquals("Holiday.mp4", FilesDownload.fileNameOf(null, "Holiday", audio = false))
        assertEquals("Song.mp3", FilesDownload.fileNameOf(null, "Song", audio = true))
        assertEquals("Clip.webm", FilesDownload.fileNameOf("inline", "Clip.webm", audio = false))
    }

    @Test
    fun `webdav segments skip empty parts`() {
        assertEquals(listOf("Media", "Films"), webdav.segments)
    }
}
