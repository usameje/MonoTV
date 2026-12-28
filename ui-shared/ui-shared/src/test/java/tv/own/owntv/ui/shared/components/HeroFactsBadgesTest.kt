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

/** The hubs' two lines: the badges side by side, CC, audio and HDR dropped when they do not fit, and under them the text, genres shortened. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class HeroFactsBadgesTest {
    @get:Rule val rule = createComposeRule()

    private val all = listOf("4K", "Dolby Vision", "5.1", "CC").map { TechBadge(it) }
    private val english = listOf("2025", "2 h 05 min", "Science Fiction & Fantasy, Action & Adventure")
    private val arabic = listOf("2025", "2 س 05 د", "خيال علمي وفانتازيا، حركة ومغامرة")

    private var facts by mutableStateOf(english)
    private var rating by mutableStateOf<Double?>(8.2)
    private var age by mutableStateOf<String?>("16")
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
    fun badgesStandBesideTheRating_andOnlyHdrAudioAndCcMayGo() {
        val cam = TechBadge("CAM", TechBadgeTone.Warning)
        val line = heroBadgesLine(true, "16", listOf(cam) + all)
        assertEquals(HeroFactsItem.Rating, line.first())
        assertEquals(HeroFactsItem.Age(16), line.last())
        assertEquals(
            listOf("CAM" to false, "4K" to false, "Dolby Vision" to true, "5.1" to true, "CC" to true),
            line.filterIsInstance<HeroFactsItem.Badge>().map { it.badge.text to it.droppable },
        )
        line.zipWithNext { a, b -> assertEquals(FactsJoint.BadgeGap, factsJoint(a, b, HeroRatingPlacement.OwnLine)) }
        // Without a rating the quality leads; a code without an age is no badge; an age among the badges ends them.
        assertEquals(listOf(HeroFactsItem.Badge(all[0], droppable = false)), heroBadgesLine(false, "NR", all.take(1)))
        val age = TechBadge("+16", ageTier = 16)
        assertEquals(listOf(all[0], age), heroBadgesLine(false, null, listOf(age, all[0])).map { (it as HeroFactsItem.Badge).badge })
    }

    @Test
    fun withoutAnyBadge_thereIsNoEmptyLine() {
        setUp()
        rating = null
        age = null
        show(english, emptyList(), TEXT_WIDTH, 1f)
        assertEquals(null, bounds("badges_line"))
        val without = bounds("header")!!.h
        show(english, all.take(1), TEXT_WIDTH, 1f)
        assertEquals(bounds("badges_line")!!.left, bounds("facts_badge_4K")!!.left)
        assertTrue(bounds("header")!!.h > without)
    }

    @Test
    fun everyLineFits_andKeepsWhatMustStay() {
        setUp()
        for (language in listOf(english, arabic)) for (scale in FONTS) for (w in listOf(TEXT_WIDTH, 900.dp)) {
            show(language, all, w, scale)
            val case = "rtl=$rtl font=$scale width=$w"
            for ((name, tags) in listOf("badges_line" to listOf("facts_rating", "facts_badge_4K", "age_box"), "facts_line" to listOf("fact_0", "fact_1", "fact_2"))) {
                val line = bounds(name)!!
                assertTrue("$case fits", line.w <= w.value + 0.5f)
                val kept = tags.map { it to bounds(it) }
                kept.forEach { (tag, b) -> assertTrue("$case shows $tag", b != null && b.inside(line)) }
                // In reading order: from the left in English, from the right in Arabic.
                val order = kept.map { it.second!! }.let { if (rtl) it.reversed() else it }
                order.zipWithNext { a, b -> assertTrue("$case order", a.right <= b.left) }
            }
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
            val wide = listOf("fact_0", "fact_1").map { bounds(it)!!.w }
            show(language, all, TEXT_WIDTH, scale)
            assertEquals(wide, listOf("fact_0", "fact_1").map { bounds(it)!!.w })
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

    @Test
    fun everyBadgeIsAsTallAsTheRating() {
        setUp()
        for (scale in FONTS) {
            show(english, listOf(TechBadge("4K"), TechBadge("CC")), 900.dp, scale)
            val rating = bounds("facts_rating")!!
            for (tag in listOf("facts_badge_4K", "facts_badge_CC", "age_box")) {
                val badge = bounds(tag)!!
                assertEquals("$tag top, font=$scale", rating.top.value, badge.top.value, 0.6f)
                assertEquals("$tag bottom, font=$scale", rating.bottom.value, badge.bottom.value, 0.6f)
            }
        }
    }

    private fun setUp() = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalDensity provides Density(density.density, font),
        ) {
            MonoTheme(MonoFormFactor.TV) {
                Box(Modifier.width(width)) {
                    HeroFacts(rating, RatingSource.IMDB, facts, Modifier.testTag("header"), age, shrinkIndex = 2, badges = badges)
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
