package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The Details hero's facts line: `rating · genres · runtime · year`, genres the only item that shrinks. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class HeroFactsOrderTest {
    @get:Rule val rule = createComposeRule()

    private val facts = listOf("2025", "1h 52m", "Adventure, Action")

    @Test
    fun ratingFirst_leadsTheLine_genresShrink() {
        val line = heroFactsLine(true, facts, null, HeroRatingPlacement.FirstInFacts, shrinkIndex = 2)
        assertEquals(
            listOf(
                HeroFactsItem.Rating,
                HeroFactsItem.Fact("2025", 0, flexible = false),
                HeroFactsItem.Fact("1h 52m", 1, flexible = false),
                HeroFactsItem.Fact("Adventure, Action", 2, flexible = true),
            ),
            line,
        )
    }

    @Test
    fun ratingFirst_withoutGenres_nothingShrinks_andNoRatingMeansNoRatingItem() {
        val noGenres = heroFactsLine(true, listOf("2025", "1h 52m"), null, HeroRatingPlacement.FirstInFacts, shrinkIndex = null)
        assertEquals(HeroFactsItem.Rating, noGenres.first())
        assertTrue(noGenres.filterIsInstance<HeroFactsItem.Fact>().none { it.flexible })
        val noRating = heroFactsLine(false, facts, null, HeroRatingPlacement.FirstInFacts, shrinkIndex = 2)
        assertEquals(HeroFactsItem.Fact("2025", 0, flexible = false), noRating.first())
    }

    @Test
    fun ownLine_isTheHubsLayout_unchanged() {
        val line = heroFactsLine(true, facts, null, HeroRatingPlacement.OwnLine)
        assertTrue(HeroFactsItem.Rating !in line)
        assertEquals(listOf(false, false, true), line.filterIsInstance<HeroFactsItem.Fact>().map { it.flexible })
        val withAge = heroFactsLine(true, facts, "16", HeroRatingPlacement.OwnLine)
        assertEquals(HeroFactsItem.Age(16), withAge.last())
        assertTrue(withAge.filterIsInstance<HeroFactsItem.Fact>().none { it.flexible })
        // A code without an age leaves the line as if there were none.
        assertEquals(line, heroFactsLine(true, facts, "NR", HeroRatingPlacement.OwnLine))
    }

    /** The line as it reads: `|` is a dot, `_` the gap between two badges, a space a plain gap. */
    private fun besideAge(hasRating: Boolean, age: String?, facts: List<String> = listOf("2025", "1h 52m")): String {
        val placement = HeroRatingPlacement.BesideAge
        val line = heroFactsLine(hasRating, facts, age, placement, shrinkIndex = facts.lastIndex)
        return line.mapIndexed { i, item ->
            val joint = when (line.getOrNull(i - 1)?.let { factsJoint(it, item, placement) }) {
                null -> ""
                FactsJoint.Dot -> "|"
                FactsJoint.Gap -> " "
                FactsJoint.BadgeGap -> "_"
            }
            joint + when (item) {
                HeroFactsItem.Rating -> "rating"
                is HeroFactsItem.Fact -> item.text
                is HeroFactsItem.Age -> "age"
                is HeroFactsItem.Badge -> item.badge.text
            }
        }.joinToString("")
    }

    @Test
    fun besideAge_badgesLeadTogether_dotsOnlyBetweenFacts() {
        assertEquals("rating_age 2025|1h 52m", besideAge(true, "16"))
        assertEquals("rating 2025|1h 52m", besideAge(true, null))
        assertEquals("rating 2025|1h 52m", besideAge(true, "NR"))
        assertEquals("age 2025|1h 52m", besideAge(false, "16"))
        assertEquals("2025|1h 52m", besideAge(false, null))
        assertEquals("rating_age", besideAge(true, "16", emptyList()))
    }

    @Test
    fun detailsAndHubs_keepTheirDots() {
        val year = HeroFactsItem.Fact("2025", 0, flexible = false)
        assertEquals(FactsJoint.Dot, factsJoint(HeroFactsItem.Rating, year, HeroRatingPlacement.FirstInFacts))
        assertEquals(FactsJoint.Dot, factsJoint(year, HeroFactsItem.Age(16), HeroRatingPlacement.OwnLine))
    }

    @Test fun rendered_ltr_ratingBeforeYearBeforeGenres() = assertRatingLeads(LayoutDirection.Ltr)

    @Test fun rendered_rtl_ratingBeforeYearBeforeGenres() = assertRatingLeads(LayoutDirection.Rtl)

    @Test
    fun rendered_narrow_genresEllipsize_runtimeAndYearKeepTheirWidth() {
        val (wide, narrow) = render(LayoutDirection.Ltr, listOf(900.dp, 230.dp))
        assertTrue("genres shrink: wide=${wide.mapValues { it.value.w }} narrow=${narrow.mapValues { it.value.w }}", narrow.getValue("fact_2").w < wide.getValue("fact_2").w)
        assertEquals(wide.getValue("fact_1").w, narrow.getValue("fact_1").w, 0.5f)
        assertEquals(wide.getValue("fact_0").w, narrow.getValue("fact_0").w, 0.5f)
        assertEquals(wide.getValue("facts_rating").w, narrow.getValue("facts_rating").w, 0.5f)
    }

    private fun assertRatingLeads(direction: LayoutDirection) {
        val b = render(direction, listOf(900.dp)).single()
        val rating = b.getValue("facts_rating")
        val year = b.getValue("fact_0")
        val genres = b.getValue("fact_2")
        if (direction == LayoutDirection.Ltr) {
            assertTrue(rating.right <= year.left && year.right <= genres.left)
        } else {
            assertTrue(rating.left >= year.right && year.left >= genres.right)
        }
    }

    /** One facts line per width, stacked; each line's item bounds by tag. */
    private fun render(direction: LayoutDirection, widths: List<Dp>): List<Map<String, DpRect>> {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MonoTheme(MonoFormFactor.TV) {
                    Column {
                        widths.forEach { w ->
                            Box(Modifier.width(w)) {
                                HeroFacts(
                                    8.2, RatingSource.IMDB, facts,
                                    ratingPlacement = HeroRatingPlacement.FirstInFacts, shrinkIndex = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val tags = listOf("facts_rating", "fact_0", "fact_1", "fact_2")
        return widths.indices.map { i ->
            tags.associateWith { rule.onAllNodesWithTag(it, useUnmergedTree = true)[i].getBoundsInRoot() }
        }
    }

    private val DpRect.w: Float get() = (right - left).value
}
