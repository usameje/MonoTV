package tv.own.owntv.mobile.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.stalker.ReconnectUrlProvider

class CastTakeoverTest {
    private val request = CastRequest("spent", "Film", isLive = false)

    @Test
    fun releasePrecedesMintAndLiveStartsAtEdge() = runBlocking {
        var released = false
        val live = request.copy(isLive = true, freshLink = ReconnectUrlProvider {
            check(released)
            "fresh"
        })
        val result = live.forTakeover(4000) { released = true }
        assertEquals("fresh", result?.url)
        assertEquals(0L, result?.startPositionMs)
    }

    @Test
    fun aFilmKeepsItsPositionAndANormalUrl() = runBlocking {
        assertEquals(request.copy(startPositionMs = 4000), request.forTakeover(4000) {})
    }

    @Test
    fun failedMintNeverReplaysTheOldLink() = runBlocking {
        assertNull(request.copy(freshLink = ReconnectUrlProvider { null }).forTakeover(0) {})
        assertNull(request.copy(freshLink = ReconnectUrlProvider { error("offline") }).forTakeover(0) {})
    }

    @Test(expected = CancellationException::class)
    fun aNewTuneCancelsTheHandoff() {
        runBlocking { request.forTakeover(0) { throw CancellationException() } }
    }
}
