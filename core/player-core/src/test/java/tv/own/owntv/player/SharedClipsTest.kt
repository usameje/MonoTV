package tv.own.owntv.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import tv.own.owntv.player.SharedClips.Verdict

/** One file for several channels is the provider's filler; a file of one channel's own is that channel. */
class SharedClipsTest {
    private val clip = ByteArray(564) { 7 }
    private val loop = ByteArray(564) { 9 }

    @Before @After fun fresh() = SharedClips.forgetAll()

    private fun judge(channel: String?, head: ByteArray = clip, length: Long = 1_000, address: String = "http://north.invalid/$channel") =
        SharedClips.judge(channel, address, length, head)

    @Test
    fun `the second channel proves it, and then the first is known too`() {
        assertEquals("one file alone is no proof", Verdict.FIRST_SEEN, judge("north"))
        assertEquals(Verdict.SHARED, judge("south"))
        assertEquals(Verdict.SHARED, judge("north"))
    }

    @Test
    fun `a file of one channel is never held against it`() {
        repeat(5) { assertEquals(Verdict.FIRST_SEEN, judge("north", loop, address = "http://north.invalid/token$it")) }
        judge("north"); judge("south")
        assertEquals("others' filler says nothing about it", Verdict.FIRST_SEEN, judge("north", loop))
        assertEquals("the same start, another length", Verdict.FIRST_SEEN, judge("east", clip, length = 1_001))
    }

    @Test
    fun `one channel under two ids is one channel`() {
        judge("north", loop, address = "http://north.invalid/1")
        assertEquals(Verdict.FIRST_SEEN, judge("north copy", loop, address = "http://north.invalid/1"))
    }

    @Test
    fun `no stable key, no length or a film-sized file count for nothing`() {
        judge("north"); judge("south")
        assertEquals(Verdict.NOT_A_FILE, judge(null))
        assertEquals(Verdict.NOT_A_FILE, judge("north", length = -1))
        assertEquals(Verdict.NOT_A_FILE, judge("north", length = 2_000_000_000))
    }

    @Test
    fun `what is kept holds no address and no name, comes back, and expires`() {
        var now = 1_000_000L
        SharedClips.clock = { now }
        judge("north"); judge("south")
        val text = SharedClips.encode()
        assertFalse(text, "north" in text || "http" in text || "invalid" in text)
        assertEquals(2, SharedClips.decode(text, now).values.single().receivers.size)
        assertEquals(emptyMap<String, Any>(), SharedClips.decode(text, now + SharedClips.EXPIRY_MS))
        assertEquals("a damaged line is skipped", 1, SharedClips.decode("x\n$text\na\tb\tc", now).size)
        now += SharedClips.EXPIRY_MS
        assertEquals("a week later it must be proved again", Verdict.FIRST_SEEN, judge("north"))
    }
}
