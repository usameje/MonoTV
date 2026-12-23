package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class TrendingSlidesTest {
    @Test fun `trending titles stand alone, in their order`() = runBlocking {
        assertEquals(listOf(3, 1), trendingSlides(listOf(3, 1), 7) { error("not read") })
        assertEquals((1..7).toList(), trendingSlides((1..10).toList(), 7) { error("not read") })
    }

    @Test fun `rated titles show only without a trending one`() = runBlocking {
        assertEquals((1..7).toList(), trendingSlides(emptyList(), 7) { (1..9).toList() })
    }
}
