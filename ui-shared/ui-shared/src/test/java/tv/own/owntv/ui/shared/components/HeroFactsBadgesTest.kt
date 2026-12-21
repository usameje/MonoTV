package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The card-focus header's facts line: badges at its end, genres shortened first, then CC, audio and HDR dropped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class HeroFactsBadgesTest {
    @get:Rule val rule = createComposeRule()

    private val all = listOf("4K", "Dolby Vision", "5.1", "CC").map { TechBadge(it) }
    private val english = listOf("Science Fiction & Fantasy, Action & Adventure", "2 h 05 min", "2025")
    private val arabic = listOf("خيال علمي وفانتازيا، حركة ومغامرة", "2 س 05 د", "2025")

    private var facts by mutableStateOf(english)
    private var badges by mutableStateOf(emptyList<TechBadge>())
    private var width by mutableStateOf(TEXT_WIDTH)
    private var rtl by mutableStateOf(false)
    private var font by mutableStateOf(1f)

    @Test
    fun genresGiveWayFirst_thenBadgesLeaveFromTheEnd() {
        val items = listOf(FactsWidth(0), FactsWidth(50), FactsWidth(40)) + List(3) { FactsWidth(30, droppable = true) }
        fun fit(available: Int) = fitFacts(items, flexibleNatural = 200, available = available, flexibleMin = 60)
        assertEquals(FactsFit(200, List(6) { true }), fit(400))
        assertEquals(FactsFit(61, List(6) { true }), fit(241))
        // One pixel too few: the last badge goes and the genres take its room.
        assertEquals(FactsFit(89, listOf(true, true, true, true, true, false)), fit(239))
        assertEquals(FactsFit(70, listOf(true, true, true, false, false, false)), fit(160))
        // Nothing left to drop: only now do the genres go under their least width.
        assertEquals(FactsFit(10, listOf(true, true, true, false, false, false)), fit(100))
    }

    @Test
    fun badgesComeAfterTheAge_andOnlyHdrAudioAndCcMayGo() {
        val line = heroFactsLine(true, english, "16", HeroRatingPlacement.OwnLine, 0, listOf(TechBadge("CAM", TechBadgeTone.Warning)) + all)
        assertEquals(HeroFactsItem.Age(16), line[3])
        assertEquals(
            listOf("CAM" to false, "4K" to false, "Dolby Vision" to true, "5.1" to true, "CC" to true),
            line.filterIsInstance<HeroFactsItem.Badge>().map { it.badge.text to it.droppable },
        )
        assertEquals(listOf(true, false, false), line.filterIsInstance<HeroFactsItem.Fact>().map { it.flexible })
    }

    @Test
    fun everyLineFits_andKeepsWhatMustStay() {
        setUp()
        for (language in listOf(english, arabic)) for (scale in FONTS) for (w in listOf(TEXT_WIDTH, 900.dp)) {
            show(language, all, w, scale)
            val case = "rtl=$rtl font=$scale width=$w"
            val line = bounds("facts_line")!!
            assertTrue("$case fits", line.w <= w.value + 0.5f)
            val kept = listOf("fact_1", "fact_2", "age_box", "facts_badge_4K").map { it to bounds(it) }
            kept.forEach { (tag, b) -> assertTrue("$case shows $tag", b != null && b.inside(line)) }
            // In reading order: from the left in English, from the right in Arabic.
            val order = kept.map { it.second!! }.let { if (rtl) it.reversed() else it }
            order.zipWithNext { a, b -> assertTrue("$case order", a.right <= b.left) }
            val dropped = all.map { bounds("facts_badge_${it.text}") == null }
            assertEquals("$case dropped from the end", dropped.sorted(), dropped)
            if (w == 900.dp && scale == 1f) assertFalse("$case nothing dropped", dropped.any { it })
        }
    }

    @Test
    fun runtimeAndYearKeepTheirFullWidth_whenTheLineIsLong() {
        setUp()
        for (language in listOf(english, arabic)) for (scale in FONTS) {
            show(language, all, 900.dp, scale)
            val wide = listOf("fact_1", "fact_2").map { bounds(it)!!.w }
            show(language, all, TEXT_WIDTH, scale)
            assertEquals(wide, listOf("fact_1", "fact_2").map { bounds(it)!!.w })
        }
    }

    @Test
    fun badgesNeverChangeTheHeight() {
        setUp()
        for (language in listOf(english, arabic)) for (scale in FONTS) {
            show(language, emptyList(), TEXT_WIDTH, scale)
            val none = bounds("header")!!
            show(language, all, TEXT_WIDTH, scale)
            assertEquals("rtl=$rtl font=$scale", none.h, bounds("header")!!.h, 0.01f)
        }
    }

    private fun setUp() = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalDensity provides Density(density.density, font),
        ) {
            MonoTheme(MonoFormFactor.TV, darkTheme = true) {
                Box(Modifier.width(width)) {
                    HeroFacts(8.2, RatingSource.IMDB, facts, Modifier.testTag("header"), "16", shrinkIndex = 0, badges = badges)
                }
            }
        }
    }

    private fun show(language: List<String>, shown: List<TechBadge>, w: Dp, scale: Float) {
        facts = language
        rtl = language === arabic
        badges = shown
        width = w
        font = scale
        rule.waitForIdle()
    }

    /** The node's bounds, or null when it is not on the line. */
    private fun bounds(tag: String): DpRect? =
        if (rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) null
        else rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()

    private fun DpRect.inside(line: DpRect) = left >= line.left - 0.5.dp && right <= line.right + 0.5.dp && w > 0f
    private val DpRect.w: Float get() = (right - left).value
    private val DpRect.h: Float get() = (bottom - top).value

    private companion object {
        /** The hub hero's text column at its widest. */
        val TEXT_WIDTH = 440.dp
        val FONTS = listOf(1f, 1.3f, 1.5f)
    }
}
