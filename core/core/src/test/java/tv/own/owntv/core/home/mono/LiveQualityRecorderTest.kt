package tv.own.owntv.core.home.mono

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.ChannelQuality

/** When a live channel's real size is written, and when not. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveQualityRecorderTest {
    private class FakeDao : VideoResolutionDao {
        val rows = MutableStateFlow<Map<String, VideoResolutionEntity>>(emptyMap())
        var writes = 0
        override suspend fun get(sourceId: Long, contentType: String, streamId: String) = rows.value["$sourceId:$contentType:$streamId"]
        override fun observeAll(): Flow<List<VideoResolutionEntity>> = rows.map { it.values.toList() }
        override suspend fun upsert(row: VideoResolutionEntity) {
            writes++
            rows.value += "${row.sourceId}:${row.contentType}:${row.streamId}" to row
        }
        override suspend fun deleteBySource(sourceId: Long) { rows.value = rows.value.filterValues { it.sourceId != sourceId } }
    }

    private val dao = FakeDao()
    private val picture = MutableStateFlow<LivePicture?>(null)
    private val playing = MutableStateFlow(true)
    private lateinit var store: VideoResolutionStore

    private fun TestScope.start() {
        store = VideoResolutionStore(dao, backgroundScope)
        backgroundScope.launch { LiveQualityRecorder(store) { currentTime }.watch(picture, playing) }
        runCurrent()
    }

    private fun TestScope.play(size: Pair<Int, Int>?, seconds: Int, key: String = NORTH) {
        picture.value = LivePicture(key, size)
        pass(seconds)
    }

    private fun TestScope.leave() {
        picture.value = null
        runCurrent()
    }

    private fun TestScope.pass(seconds: Int) {
        runCurrent()
        advanceTimeBy(seconds * 1000L)
        runCurrent()
    }

    private fun stored(key: String = NORTH) = dao.rows.value[key]?.let { it.width to it.height }

    @Test
    fun `written after 2 seconds, not after 1`() = runTest {
        start()
        play(FHD, 1)
        assertNull(stored())
        pass(1)
        assertEquals(FHD, stored())
        assertEquals("the badge at once", "FHD", ChannelQuality.badge(store.all.value[NORTH]))
    }

    @Test
    fun `zapping past writes nothing`() = runTest {
        start()
        repeat(5) { play(FHD, 1, "1:LIVE:$it") }
        assertEquals(0, dao.writes)
    }

    @Test
    fun `a change of size starts the 2 seconds again`() = runTest {
        start()
        play(HD, 1)
        play(FHD, 1)
        assertNull(stored())
        pass(1)
        assertEquals(FHD, stored())
    }

    @Test
    fun `only the time it plays counts, also over a reconnect`() = runTest {
        start()
        play(FHD, 1)
        playing.value = false
        play(null, 60)
        assertNull(stored())
        picture.value = LivePicture(NORTH, FHD)
        playing.value = true
        runCurrent()
        assertNull(stored())
        pass(1)
        assertEquals(FHD, stored())
    }

    @Test
    fun `the same size again writes nothing`() = runTest {
        start()
        play(FHD, 60)
        leave()
        play(FHD, 60)
        assertEquals(1, dao.writes)
    }

    @Test
    fun `a smaller size needs 30 seconds, not 29`() = runTest {
        start()
        play(FHD, 2)
        leave()
        play(SD, 29)
        assertEquals(FHD, stored())
        pass(1)
        assertEquals(SD, stored())
        assertNull("really SD: no badge, whatever the name says", ChannelQuality.badge(store.all.value[NORTH]))
    }

    @Test
    fun `a larger size than stored needs 2 seconds`() = runTest {
        start()
        play(SD, 2)
        leave()
        play(FHD, 2)
        assertEquals(FHD, stored())
    }

    @Test
    fun `a larger size later in the same visit corrects the stored one`() = runTest {
        start()
        play(HD, 2)
        assertEquals(HD, stored())
        play(FHD, 2)
        assertEquals(FHD, stored())
        assertEquals(2, dao.writes)
    }

    @Test
    fun `a drop to a smaller size after a larger one in the same visit writes nothing`() = runTest {
        start()
        play(FHD, 2)
        play(SD, 60)
        assertEquals(FHD, stored())
        assertEquals(1, dao.writes)
    }

    @Test
    fun `a clip has no size, and a stored one survives it`() = runTest {
        start()
        play(FHD, 10)
        leave()
        play(null, 60)
        assertEquals(FHD, stored())
        assertEquals(1, dao.writes)
    }

    @Test
    fun `catch-up and a channel without the provider's id are not stored`() = runTest {
        start()
        play(FHD, 60, "1:CATCHUP:a")
        play(FHD, 60, "http://localhost/live/a.ts")
        play(FHD, 60, "1:MOVIE:a")
        assertEquals(0, dao.writes)
    }

    @Test
    fun `it is found again under new database ids, but not for a renamed M3U channel`() = runTest {
        start()
        play(FHD, 10)
        fun badge(id: Long, remoteId: String) = ChannelQuality.keyOf(ChannelEntity(id = id, sourceId = 1, name = "North", streamUrl = "x", remoteId = remoteId))
            ?.let { ChannelQuality.badge(store.all.value[it]) }
        assertEquals("FHD", badge(7, "a"))
        assertEquals("FHD", badge(9_007, "a"))
        // A playlist file's channel is its name and group: another name is another channel.
        assertNull(badge(7, "a renamed"))
    }

    @Test
    fun `a deleted playlist takes its sizes with it`() = runTest {
        start()
        play(FHD, 10)
        play(FHD, 10, "2:LIVE:a")
        dao.deleteBySource(1)
        runCurrent()
        assertEquals(setOf("2:LIVE:a"), store.all.value.keys)
    }

    private companion object {
        const val NORTH = "1:LIVE:a"
        val SD = 720 to 576
        val HD = 1280 to 720
        val FHD = 1920 to 1080
    }
}
