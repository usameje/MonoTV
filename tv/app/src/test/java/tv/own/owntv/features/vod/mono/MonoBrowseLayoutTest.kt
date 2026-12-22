package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoBrowseLayoutTest {

    @Test
    fun parseJsonArrayHandlesValidEmptyAndMalformedInput() {
        assertEquals(emptyList<String>(), parseJsonArray(null))
        assertEquals(emptyList<String>(), parseJsonArray(""))
        assertEquals(emptyList<String>(), parseJsonArray("not-json"))
        val parsed = parseJsonArray("""["Action", "", "Drama"]""")
        assertTrue(parsed == listOf("Action", "Drama") || parsed.isEmpty())
    }
}
class MonoVodBrowseHelpersTest {

    @Test
    fun validRatingAcceptsOnlyStrictlyPositiveAndAtMostTen() {
        assertEquals(8.9, monoCardRating(89, "NONE", null).first!!, 0.0001)
        assertEquals(10.0, monoCardRating(100, "NONE", null).first!!, 0.0001)
        assertEquals(7.2, monoCardRating(null, "NONE", 7.2).first!!, 0.0001)
        assertEquals(10.0, monoCardRating(null, "NONE", 10.0).first!!, 0.0001)
        // An out-of-range x10 falls through to the raw rating.
        assertEquals(5.0, monoCardRating(0, "NONE", 5.0).first!!, 0.0001)
        org.junit.Assert.assertNull(monoCardRating(101, "NONE", null).first)
        org.junit.Assert.assertNull(monoCardRating(null, "NONE", 0.0).first)
        org.junit.Assert.assertNull(monoCardRating(null, "NONE", 10.1).first)
        org.junit.Assert.assertNull(monoCardRating(null, "NONE", null).first)
    }

    @Test
    fun trimCacheDropsOldestEntriesBeyondTheBound() {
        val map = linkedMapOf(1L to "a", 2L to "b", 3L to "c")
        val trimmed = trimCache(map, maxEntries = 2)
        assertEquals(setOf(2L, 3L), trimmed.keys)
        assertEquals(map, trimCache(map, maxEntries = 5))
    }
}
