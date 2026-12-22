package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodeCardRulesTest {
    private val duration = 2_700_000L
    private val upNext = UpNext(cardAtMs = 2_662_000L, advanceAtMs = 2_692_000L, notice = false, coreAdvances = false)

    private fun due(position: Long, autoPlay: Boolean) = nextCardDue(position, duration, upNext, autoPlay)

    @Test fun itAppearsAtTheSameTime_withAutoPlayOnOrOff() {
        for (autoPlay in listOf(true, false)) {
            assertFalse(due(2_661_999L, autoPlay))
            assertTrue(due(2_662_000L, autoPlay))
            assertTrue(due(2_692_000L, autoPlay))
        }
    }

    @Test fun withAutoPlay_itGoesWhenTheEpisodeMovesOn() = assertFalse(due(2_692_001L, autoPlay = true))

    @Test fun withoutAutoPlay_itWaitsAtTheVeryEnd() = assertTrue(due(duration, autoPlay = false))

    @Test fun anUnknownLength_hasNoCard() {
        for (autoPlay in listOf(true, false)) assertFalse(nextCardDue(0L, 0L, UpNext(-38_000L, -8_000L, false, false), autoPlay))
    }
}
