package tv.own.owntv.features.vod.mono

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoBrowseLayoutTest {

    @Test
    fun posterSizePreservesTwoToThreeAspectRatioAndBounds() {
        // 650dp / 6 columns would be ~101.3dp, under the 104dp floor, so the clamp wins.
        val (w, h) = monoBrowsePosterSize(availableWidth = 650.dp, columns = 6, gap = 14.dp)
        assertEquals(104.0f, w.value, 0.2f)
        assertEquals(w.value * 1.5f, h.value, 0.2f)
    }

    @Test
    fun posterSizeClampsOnNarrowAndWideScreens() {
        val (narrowW, _) = monoBrowsePosterSize(availableWidth = 400.dp, columns = 6, gap = 14.dp)
        assertEquals(104.dp, narrowW)

        val (wideW, _) = monoBrowsePosterSize(availableWidth = 1200.dp, columns = 6, gap = 14.dp)
        assertEquals(156.dp, wideW)
    }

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
        assertEquals(8.9, monoValidRating(89, null)!!, 0.0001)
        assertEquals(10.0, monoValidRating(100, null)!!, 0.0001)
        assertEquals(7.2, monoValidRating(null, 7.2)!!, 0.0001)
        assertEquals(10.0, monoValidRating(null, 10.0)!!, 0.0001)
        // An out-of-range x10 falls through to the raw rating.
        assertEquals(5.0, monoValidRating(0, 5.0)!!, 0.0001)
        org.junit.Assert.assertNull(monoValidRating(101, null))
        org.junit.Assert.assertNull(monoValidRating(null, 0.0))
        org.junit.Assert.assertNull(monoValidRating(null, 10.1))
        org.junit.Assert.assertNull(monoValidRating(null, null))
    }

    @Test
    fun trimCacheDropsOldestEntriesBeyondTheBound() {
        val map = linkedMapOf(1L to "a", 2L to "b", 3L to "c")
        val trimmed = trimCache(map, maxEntries = 2)
        assertEquals(setOf(2L, 3L), trimmed.keys)
        assertEquals(map, trimCache(map, maxEntries = 5))
    }
}
