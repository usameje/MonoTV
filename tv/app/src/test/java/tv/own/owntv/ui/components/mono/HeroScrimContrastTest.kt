package tv.own.owntv.ui.components.mono

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

/** Text over a backdrop, in all 6 palettes, against the picture that reads worst: white. */
class HeroScrimContrastTest {
    @Test
    fun textOverTheBackdropStaysReadable() {
        for (theme in MonoThemeId.entries) {
            val colors = MonoPalettes.of(theme)
            for ((place, scrim) in listOf("top bar" to HeroScrim.TOP, "text" to HeroScrim.SIDE, "row" to HeroScrim.BOTTOM)) {
                val under = colors.background.copy(alpha = scrim).compositeOver(Color.White)
                for ((name, text) in listOf("onBackground" to colors.onBackground, "muted" to colors.onSurfaceMuted)) {
                    val ratio = contrast(text, under)
                    assertTrue("$theme $name, $place: $ratio", ratio >= 4.5f)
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
