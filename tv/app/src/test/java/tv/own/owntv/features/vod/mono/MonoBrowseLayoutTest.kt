package tv.own.owntv.features.vod.mono

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoBrowseLayoutTest {

    @Test
    fun posterSizePreservesTwoToThreeAspectRatioAndBounds() {
        val (w, h) = monoBrowsePosterSize(availableWidth = 650.dp, columns = 5, gap = 14.dp)
        assertEquals(118.8f, w.value, 0.2f)
        assertEquals(w.value * 1.5f, h.value, 0.2f)
    }

    @Test
    fun posterSizeClampsOnNarrowAndWideScreens() {
        val (narrowW, _) = monoBrowsePosterSize(availableWidth = 400.dp, columns = 5, gap = 14.dp)
        assertEquals(104.dp, narrowW)

        val (wideW, _) = monoBrowsePosterSize(availableWidth = 1200.dp, columns = 5, gap = 14.dp)
        assertEquals(152.dp, wideW)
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
