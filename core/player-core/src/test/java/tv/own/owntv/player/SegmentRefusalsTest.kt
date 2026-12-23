package tv.own.owntv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentRefusalsTest {
    @Test
    fun `two different forbidden segments with none delivered are the proof`() {
        val load = SegmentRefusals()
        assertTrue(load.onRefused("a", 403))
        assertFalse("the same segment retried", load.onRefused("a", 403))
        assertFalse(load.proved)
        assertTrue(load.onRefused("b", 403))
        assertTrue(load.proved)
    }

    @Test
    fun `a missing segment is no proof`() {
        val load = SegmentRefusals()
        listOf("a", "b", "c").forEach { load.onRefused(it, 404); load.onRefused("$it-gone", 410) }
        assertFalse(load.proved)
    }

    @Test
    fun `nothing counts once a segment has arrived`() {
        val load = SegmentRefusals()
        load.onRefused("a", 403)
        load.onDelivered()
        assertFalse(load.onRefused("b", 403))
        assertFalse(load.proved)
    }
}
