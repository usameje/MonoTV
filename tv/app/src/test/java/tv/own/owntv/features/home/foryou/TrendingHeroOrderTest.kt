package tv.own.owntv.features.home.foryou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendingHeroOrderTest {

    @Test
    fun `overview order is panel then extras then snapshot then provider`() {
        assertEquals(
            listOf("panel", "extras", "snapshot", "provider"),
            trendingOverviewCandidates("panel", "extras", "snapshot", "provider", tmdbWins = true),
        )
    }

    @Test
    fun `overview puts provider first when tmdb loses`() {
        assertEquals(
            listOf("provider", "panel", "extras", "snapshot"),
            trendingOverviewCandidates("panel", "extras", "snapshot", "provider", tmdbWins = false),
        )
    }

    @Test
    fun `title and backdrop fall through panel extras snapshot and blanks`() {
        assertEquals("panel", firstNonBlankText("panel", "extras", "snapshot"))
        assertEquals("extras", firstNonBlankText("", "extras", "snapshot"))
        assertEquals("snapshot", firstNonBlankText(null, "  ", "snapshot"))
        assertNull(firstNonBlankText(null, "", " "))
    }
}
