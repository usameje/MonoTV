package tv.own.owntv.core.categorylock

import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.ItemCategory
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.DownloadDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.RecordingDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.model.MediaType

/** A download keeps its category wherever its file is kept. All names are invented. */
class FileCategoriesTest {

    /** Saved places are written "folder/name", listed ones "nas:folder/name". */
    private object Places : ServerPlaces {
        override fun savedPlace(stored: String) = stored.takeIf { it.startsWith("saved:") }?.removePrefix("saved:")?.split('/')
        override fun listedPlace(location: String) = location.takeIf { it.startsWith("nas:") }?.removePrefix("nas:")?.split('/')
    }

    private val downloads = mutableListOf<DownloadEntity>()

    private inline fun <reified T> dao(crossinline answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args -> answer(method.name, args ?: emptyArray()) } as T

    private val categories = FileCategories(
        downloadDao = dao<DownloadDao> { name, _ -> if (name == "withFile") downloads else null },
        recordingDao = dao<RecordingDao> { name, _ -> if (name == "withFile") emptyList<Any>() else null },
        movieDao = dao<MovieDao> { name, args ->
            if (name == "getById") MovieEntity(id = args[0] as Long, sourceId = 1, remoteId = "r", name = "Film", streamUrl = "", categoryId = args[0] as Long * 10) else null
        },
        seriesDao = dao<SeriesDao> { _, _ -> null },
        channelDao = dao<ChannelDao> { _, _ -> null },
        server = Places,
    )

    private fun saved(movie: Long, path: String) {
        downloads += DownloadEntity(profileId = 1, mediaType = MediaType.MOVIE, itemId = movie, title = "Film", streamUrl = "", filePath = path)
    }

    @Test
    fun aFileOnThisDeviceKeepsItsCategory() = runBlocking {
        saved(1, "/films/One.mp4")
        assertEquals(mapOf("/films/One.mp4" to ItemCategory.Found(10)), categories.ofPaths(listOf("/films/One.mp4", "/films/Other.mp4")))
    }

    @Test
    fun aFileOnAServerKeepsItsCategoryAndItsNeighboursHaveNone() = runBlocking {
        saved(1, "saved:Films/One.mp4")
        assertEquals(
            mapOf("nas:share/Films/One.mp4" to ItemCategory.Found(10)),
            categories.ofPaths(listOf("nas:share/Films/One.mp4", "nas:share/Films/Two.mp4", "nas:share/Home/One.mp4")),
        )
    }

    @Test
    fun aFileThatFitsTwoCategoriesIsNotGuessed() = runBlocking {
        saved(1, "saved:Films/One.mp4")
        saved(2, "saved:Films/One.mp4")
        assertEquals(ItemCategory.Unresolved, categories.ofPaths(listOf("nas:Films/One.mp4"))["nas:Films/One.mp4"])
    }

    @Test
    fun theSameFileIsKnownThroughAnotherRootAndAnotherCase() {
        assertTrue(isSavedFile(listOf("Library", "Films", "One.mp4"), listOf("Films", "One.mp4")))
        assertTrue(isSavedFile(listOf("Films", "One.mp4"), listOf("share", "library", "films", "one.MP4")))
        assertFalse(isSavedFile(listOf("Show A", "Season 1", "E01.mp4"), listOf("Show B", "Season 1", "E01.mp4")))
    }

    @Test
    fun aNumberAddedBecauseTheNameWasTakenDoesNotHideTheFile() {
        assertTrue(isSavedFile(listOf("Films", "One.mp4"), listOf("Films", "One (2).mp4")))
        assertTrue(isSavedFile(listOf("Films", "One (2).mp4"), listOf("Films", "One (2).mp4")))
        assertFalse(isSavedFile(listOf("Films", "One.mp4"), listOf("Films", "One (1999).mp4")))
    }
}
