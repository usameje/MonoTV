package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The episode line reads code, dot, title from the start edge: `عقدة البطل · S1 E1` seen from the right. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class EpisodeTitleLineTest {
    @get:Rule val rule = createComposeRule()

    @Test fun arabicTitle_inArabic() = assertOrder("عقدة البطل", LayoutDirection.Rtl)

    @Test fun englishTitle_inArabic() = assertOrder("Pilot", LayoutDirection.Rtl)

    @Test fun englishTitle_inEnglish() = assertOrder("Pilot", LayoutDirection.Ltr)

    @Test fun aLongTitleIsCut_notTheCode() = assertOrder("عنوان طويل جدا ".repeat(30), LayoutDirection.Rtl)

    private fun assertOrder(title: String, direction: LayoutDirection) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MonoTheme(MonoFormFactor.TV, darkTheme = true) {
                    Box(Modifier.width(WIDTH)) {
                        EpisodeTitleLine(
                            formatSeasonEpisodeBadge(1, 1), title,
                            MonoThemeTokens.typography.heading, MonoThemeTokens.colors.onBackground,
                        )
                    }
                }
            }
        }
        val (code, dot, name) = listOf("episode_code", "episode_dot", "episode_title")
            .map { rule.onNodeWithTag(it, useUnmergedTree = true).getBoundsInRoot() }
        assertTrue(code.right > code.left && name.right > name.left)
        if (direction == LayoutDirection.Rtl) {
            assertTrue("$code $dot $name", code.left >= dot.right && dot.left >= name.right)
            assertTrue(name.left >= 0.dp)
        } else {
            assertTrue("$code $dot $name", code.right <= dot.left && dot.right <= name.left)
            assertTrue(name.right <= WIDTH)
        }
    }

    private companion object {
        val WIDTH = 440.dp
    }
}
