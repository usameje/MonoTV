package tv.own.owntv.ui.shared.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes

class TechBadgeColorsTest {

    @Test
    fun onAFocusedRowTheBoxTakesAnOnFocusTintAndInk() {
        val colors = MonoPalettes.MidnightDark
        val (fill, ink) = techBadgeColors(colors, TechBadgeTone.Normal, onFocusFill = true, ink = Color.Unspecified)
        assertEquals(colors.onFocus.copy(alpha = 0.14f), fill)
        assertEquals(colors.onFocus, ink)
        // The plain fill is the focus fill's own colour, so it would vanish on the focused row.
        assertNotEquals(colors.focusFill.copy(alpha = 0.16f), fill)
    }

    @Test
    fun unfocusedKeepsTheSoftTintAndMutedInk() {
        val colors = MonoPalettes.MidnightDark
        val (fill, ink) = techBadgeColors(colors, TechBadgeTone.Normal, onFocusFill = false, ink = Color.Unspecified)
        assertEquals(colors.onBackground.copy(alpha = 0.16f), fill)
        assertEquals(colors.onSurfaceMuted, ink)
    }

    @Test
    fun anExplicitInkWinsAndAWarningStaysRed() {
        val colors = MonoPalettes.MidnightDark
        assertEquals(colors.onFocusMuted, techBadgeColors(colors, TechBadgeTone.Normal, true, colors.onFocusMuted).second)
        assertEquals(colors.error, techBadgeColors(colors, TechBadgeTone.Warning, true, Color.Unspecified).second)
        assertEquals(colors.error, techBadgeColors(colors, TechBadgeTone.Warning, false, Color.Unspecified, light = true).second)
    }
}
