package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Density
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

/** The rating chip leads the Details facts line: with every source name, runtime and year still show in full. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class RatingInFactsFitTest {
    @get:Rule val rule = createComposeRule()

    @Test @Config(qualifiers = "de-rDE-w960dp-h540dp-xhdpi")
    fun german() = runtimeAndYearStay(listOf("Science-Fiction & Fantasy, Action & Abenteuer", "2 Std. 05 Min.", "2025"), LayoutDirection.Ltr)

    @Test @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabic() = runtimeAndYearStay(listOf("خيال علمي وفانتازيا، حركة ومغامرة", "ساعتان و5 دقائق", "2025"), LayoutDirection.Rtl)

    private fun runtimeAndYearStay(facts: List<String>, direction: LayoutDirection) {
        val cases = RatingSource.entries.flatMap { source -> listOf(1f, 1.3f).flatMap { font -> listOf(DETAILS_COLUMN, 900.dp).map { Triple(source, font, it) } } }
        rule.setContent {
            val density = LocalDensity.current
            MonoTheme(MonoFormFactor.TV) {
                Column {
                    cases.forEach { (source, font, width) ->
                        CompositionLocalProvider(LocalLayoutDirection provides direction, LocalDensity provides Density(density.density, font)) {
                            Box(Modifier.width(width)) {
                                HeroFacts(8.2, source, facts, ratingPlacement = HeroRatingPlacement.FirstInFacts, shrinkIndex = 0)
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        cases.forEachIndexed { i, case ->
            if (case.third != DETAILS_COLUMN) return@forEachIndexed
            val line = bounds("facts_line", i)
            for (tag in listOf("facts_rating", "fact_1", "fact_2")) {
                val item = bounds(tag, i)
                assertTrue("$case $tag inside", item.left >= line.left - 0.5.dp && item.right <= line.right + 0.5.dp)
                assertEquals("$case $tag full width", bounds(tag, i + 1).w, item.w, 0.5f)
            }
            assertTrue("$case genres still readable", bounds("fact_0", i).w >= 24f)
        }
    }

    private fun bounds(tag: String, i: Int): DpRect = rule.onAllNodesWithTag(tag, useUnmergedTree = true)[i].getBoundsInRoot()
    private val DpRect.w: Float get() = (right - left).value

    private companion object {
        /**
         * The Details hero's middle column on a TV at 110% UI zoom, a narrow case: the page is about 1066dp wide,
         * less the safe area (2 x 48dp) and two gaps (24dp), of which the column has 40%. At 100% it has 416dp.
         */
        val DETAILS_COLUMN = 368.dp
    }
}
