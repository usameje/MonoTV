package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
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

/** The age badge reads "+12", plus on the left, in both layouts, and is read out as a sentence. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class AgeRatingBoxTest {
    @get:Rule val rule = createComposeRule()

    @Test fun english() = check("Suitable from age 12")

    @Test @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi") fun arabic() = check("مناسب من عمر 12 سنة")

    private fun check(spoken: String) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV, darkTheme = true) {
                Column {
                    listOf(LayoutDirection.Ltr, LayoutDirection.Rtl).forEach { direction ->
                        CompositionLocalProvider(LocalLayoutDirection provides direction) {
                            AgeRatingBox(12, modifier = Modifier.testTag("spoken"))
                            // The same badge with its text's semantics kept, to read the laid out order.
                            MonoTechBadge(ageTierLabel(12), textModifier = Modifier.testTag("text_$direction"))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        listOf(LayoutDirection.Ltr, LayoutDirection.Rtl).forEachIndexed { i, direction ->
            rule.onAllNodesWithTag("spoken")[i].assertContentDescriptionEquals(spoken)
            val laidOut = mutableListOf<TextLayoutResult>()
            rule.onNodeWithTag("text_$direction", useUnmergedTree = true).fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(laidOut)
            val layout = laidOut.single()
            val text = layout.layoutInput.text.text
            val lefts = "+12".map { layout.getBoundingBox(text.indexOf(it)).left }
            assertTrue("$direction: $lefts", lefts[0] < lefts[1] && lefts[1] < lefts[2])
        }
        val (ltr, rtl) = listOf(0, 1).map {
            rule.onAllNodesWithTag("age_box", useUnmergedTree = true)[it].captureToImage().asAndroidBitmap()
        }
        assertEquals("the badge looks the same in both layouts", true, ltr.sameAs(rtl))
    }
}
