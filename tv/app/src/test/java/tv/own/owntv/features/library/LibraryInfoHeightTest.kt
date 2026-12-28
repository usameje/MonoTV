package tv.own.owntv.features.library

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The words under Search's keyboard are as tall as [libraryInfoHeight] says, so the description is never cut at the screen's edge. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LibraryInfoHeightTest {
    @get:Rule val rule = createComposeRule()

    private val full = HeroContent(
        title = "The Old Quarter", backdrop = null, rating = 9.0, ratingSource = RatingSource.IMDB,
        details = listOf("2025", "موسمان", "جريمة، دراما"), genresIndex = 2, ageRating = "18",
        description = "حكاية حي قديم تتغير فيه الحياة في ليلة واحدة، ويظهر سر عائلة منسي منذ سنوات طويلة. ".repeat(6),
    )

    private fun check(content: HeroContent) {
        var planned = 0f
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MonoTheme(MonoFormFactor.TV) {
                    planned = libraryInfoHeight(rememberHeroLines(), LINES, genresApart = content.genres != null)
                    LibraryInfo(content, LINES, Modifier.width(300.dp).testTag("info"), genresApart = content.genres != null)
                }
            }
        }
        val drawn = rule.onNodeWithTag("info").fetchSemanticsNode().size.height / rule.density.density
        // Without any badge the line of facts is 4 lower than planned; never higher.
        assertEquals(planned - if (content.rating == null && content.ageRating == null) 4f else 0f, drawn, 1f)
    }

    @Test fun `with everything known`() = check(full)
    @Test fun `without a rating`() = check(full.copy(rating = null))
    @Test fun `without a badge`() = check(full.copy(rating = null, ageRating = null))
    @Test fun `without genres`() = check(full.copy(details = listOf("موسمان"), genresIndex = null))

    /** Rating, age, year, length from the start edge, and one dot: between the year and the length. */
    private fun badgesLead(direction: LayoutDirection) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MonoTheme(MonoFormFactor.TV) { LibraryInfo(full, 0, Modifier.width(400.dp), genresApart = true) }
            }
        }
        val items = listOf(hasTestTag("facts_rating"), hasTestTag("age_box"), hasTestTag("fact_0"), hasTestTag("fact_1"))
            .map { rule.onNode(it and hasAnyAncestor(hasTestTag("facts_line")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
        assertEquals("the age is as tall as the rating", items[0].height, items[1].height, 1f)
        val places = items.map { it.center.x }
        assertEquals(if (direction == LayoutDirection.Rtl) places.sortedDescending() else places.sorted(), places)
        rule.onAllNodes(hasText("·", substring = true), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun `the badges lead the facts together`() = badgesLead(LayoutDirection.Ltr)
    @Test fun `the badges lead the facts together in Arabic`() = badgesLead(LayoutDirection.Rtl)

    /** The year and the length stand whole in the narrowest place under the keyboard, beside the rating's longest name and the age. */
    private fun facts(year: String, length: String, genres: String) {
        val content = full.copy(rating = 10.0, ratingSource = RatingSource.PROVIDER, details = listOf(year, length, genres))
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                Column {
                    for (width in listOf(320.dp, 900.dp)) LibraryInfo(content, 0, Modifier.width(width).testTag("$width"), genresApart = true)
                }
            }
        }
        fun widths(place: String) = listOf("facts_rating", "fact_0", "fact_1").map { tag ->
            rule.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag(place)), useUnmergedTree = true).fetchSemanticsNode().size.width
        }
        assertEquals(widths("${900.dp}"), widths("${320.dp}"))
        rule.onAllNodes(hasTestTag("fact_2")).assertCountEquals(0)
    }

    @Test fun `a long line of facts in English`() = facts("2025", "12 seasons", "Animation")

    @Config(qualifiers = "ar-w960dp-h540dp-xhdpi")
    @Test fun `a long line of facts in Arabic`() = facts("2025", "12 موسمًا", "رسوم متحركة")

    @Test fun `hours and minutes in English`() = facts("2025", "10h 59m", "Animation")

    @Config(qualifiers = "ar-w960dp-h540dp-xhdpi")
    @Test fun `hours and minutes in Arabic`() = facts("2025", "10 س 59 د", "رسوم متحركة")

    private companion object {
        const val LINES = 4
    }
}
