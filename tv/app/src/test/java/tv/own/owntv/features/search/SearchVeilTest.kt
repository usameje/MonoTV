package tv.own.owntv.features.search

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

/** Text over Search's picture, in every palette, against the picture that reads worst: white. */
class SearchVeilTest {
    @Test
    fun `text over the picture stays readable`() {
        for (theme in MonoThemeId.entries) {
            val colors = MonoPalettes.of(theme)
            fun Color.under(veil: Float) = colors.background.copy(alpha = veil).compositeOver(this)
            val keyboard = Color.White.under(SearchVeil.KEYBOARD)
            val results = Color.White.under(SearchVeil.RESULTS)
            val tabs = results.under(SearchVeil.TABS)
            for ((place, text, under) in listOf(
                Triple("facts under the keyboard", colors.onSurfaceMuted, keyboard),
                Triple("a row's title", colors.onBackground, results),
                Triple("tabs", colors.onSurfaceMuted, tabs),
            )) {
                val ratio = (text.luminance() + 0.05f) / (under.luminance() + 0.05f)
                assertTrue("$theme, $place: $ratio", ratio >= 4.5f)
            }
        }
    }
}
