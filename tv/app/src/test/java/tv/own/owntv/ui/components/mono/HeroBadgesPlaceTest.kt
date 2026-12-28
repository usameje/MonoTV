package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** A hero's quality badge stands beside its rating: the text is as tall as [heroLayout] plans, so the title keeps its gap to the bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class HeroBadgesPlaceTest {
    @get:Rule val rule = createComposeRule()

    private fun check(direction: LayoutDirection, cardFocus: Boolean, facts: List<String>) {
        var planned = 0f
        val content = HeroContent(
            title = "Harbour Lights", backdrop = null, rating = 8.0, ratingSource = RatingSource.PROVIDER,
            details = facts, genresIndex = 2, ageRating = "16",
            badges = listOf("4K", "Dolby Vision", "5.1", "CC").map { TechBadge(it) },
        )
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MonoTheme(MonoFormFactor.TV) {
                    planned = heroTextHeight(rememberHeroLines(), HERO_TITLE_SLOT.value, 0)
                    Column(Modifier.width(WIDTH.dp).testTag("text")) { HeroTitleAndFacts(content, HERO_TITLE_SLOT, 300.dp, cardFocus) }
                }
            }
        }
        fun place(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let {
            it.size.toSize().toRect().translate(it.positionInRoot)
        }
        assertEquals("as tall as planned", planned, place("text").height / 2, 2f)
        val line = place("badges_line")
        val rating = place("facts_rating")
        val quality = place("facts_badge_4K")
        assertTrue("on the rating's line", quality.center.y in line.top..line.bottom)
        assertTrue("whole", quality.width > 0 && quality.left >= place("text").left && quality.right <= place("text").right)
        val gap = if (direction == LayoutDirection.Ltr) quality.left - rating.right else rating.left - quality.right
        assertTrue("right after the rating", gap in 0f..16f)
        assertTrue("above the text", place("fact_0").top >= line.bottom)
    }

    @Test fun `with buttons in English`() = check(LayoutDirection.Ltr, cardFocus = false, ENGLISH)
    @Test fun `with buttons in Arabic`() = check(LayoutDirection.Rtl, cardFocus = false, ARABIC)
    @Test fun `over a card in English`() = check(LayoutDirection.Ltr, cardFocus = true, ENGLISH)
    @Test fun `over a card in Arabic`() = check(LayoutDirection.Rtl, cardFocus = true, ARABIC)

    private companion object {
        /** The text column at the usual zoom. */
        const val WIDTH = 440
        val ENGLISH = listOf("2024", "12 seasons", "Science Fiction & Fantasy, Action & Adventure")
        val ARABIC = listOf("2024", "12 موسمًا", "خيال علمي وفانتازيا، حركة ومغامرة")
    }
}
