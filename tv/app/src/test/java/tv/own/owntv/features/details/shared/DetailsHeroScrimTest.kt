package tv.own.owntv.features.details.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

/**
 * The Details hero's text (cast line, badges, overview, buttons' labels, the logo's text title) sits on
 * the scrim band or the title fade. Over the worst picture (white in dark themes, black in light ones) both
 * must keep 4.5:1 for the primary and the muted text, in all 12 palettes. The dark themes draw the darker
 * cinematic edge colour there, so the page colour used here is the harder case.
 */
class DetailsHeroScrimTest {
    @Test
    fun textOnTheHeroScrimStaysReadable() {
        for (theme in MonoThemeId.entries) {
            for (dark in listOf(true, false)) {
                val colors = MonoPalettes.of(theme, dark)
                val worst = if (dark) Color.White else Color.Black
                val places = listOf("band" to DetailsHeroScrim.BAND, "title" to DetailsHeroScrim.TITLE_SIDE)
                for ((place, scrim) in places) {
                    val under = colors.background.copy(alpha = scrim).compositeOver(worst)
                    for ((name, text) in listOf("onBackground" to colors.onBackground, "muted" to colors.onSurfaceMuted)) {
                        val ratio = contrast(text, under)
                        assertTrue("$theme dark=$dark $name, $place: $ratio", ratio >= 4.5f)
                    }
                }
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return if (x > y) x / y else y / x
    }
}
