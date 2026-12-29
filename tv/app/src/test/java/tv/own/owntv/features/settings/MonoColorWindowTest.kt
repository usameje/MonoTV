package tv.own.owntv.features.settings

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class MonoColorWindowTest {

    private val white = Color(0xFFFFFFFF)
    private val yellow = Color(0xFFFFEB3B)
    private val cyan = Color(0xFF4FC3F7)
    private val presets = listOf(white, white, yellow, cyan)

    @Test
    fun equalColourPicksMatchingPreset() {
        assertEquals(2, startingPresetIndex(presets, yellow))
    }

    @Test
    fun noneEqualFallsBackToFirstPreset() {
        assertEquals(0, startingPresetIndex(presets, Color(0xFFFF00FF)))
    }

    @Test
    fun defaultColourPicksDefaultPreset() {
        assertEquals(0, startingPresetIndex(presets, white))
    }
}
