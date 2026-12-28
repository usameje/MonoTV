package tv.own.owntv.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.dao.FINISHED_SERIES_SQL

class WatchedRuleTest {
    @Test
    fun `just under 90 percent is not watched`() {
        assertFalse(WatchedRule.isWatched(positionMs = 899, durationMs = 1_000))
    }

    @Test
    fun `exactly 90 percent is watched`() {
        assertTrue(WatchedRule.isWatched(positionMs = 900, durationMs = 1_000))
    }

    @Test
    fun `zero duration is not watched`() {
        assertFalse(WatchedRule.isWatched(positionMs = 0, durationMs = 0))
    }

    @Test
    fun `finished series query uses the same 90 percent`() {
        assertTrue(FINISHED_SERIES_SQL.contains("* 90 / 100"))
    }
}
