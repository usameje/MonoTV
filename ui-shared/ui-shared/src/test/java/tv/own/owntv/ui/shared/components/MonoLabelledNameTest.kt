package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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

/** Where the badge after a category's name stands, with the app's real font at TV density. All names are invented. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoLabelledNameTest {
    @get:Rule val rule = createComposeRule()

    private class Placed(val row: Rect, val name: Rect, val badge: Rect?)

    private fun place(name: String, label: String?, rtl: Boolean, width: Int = 330, compact: Boolean = false): Placed {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV) {
                    Box(Modifier.width(width.dp).testTag("row")) {
                        MonoSidePanelRow(text = name, label = label, count = 128, onClick = {}, wrapText = !compact, compact = compact)
                    }
                }
            }
        }
        fun bounds(text: String) = rule.onNode(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        return Placed(rule.onNodeWithTag("row").fetchSemanticsNode().boundsInRoot, bounds(name), label?.let(::bounds))
    }

    private fun Placed.checkOneLine(rtl: Boolean) {
        val badge = badge!!
        val gap = if (rtl) name.left - badge.right else badge.left - name.right
        assertTrue("right after the name: $gap", gap in 8f..40f)
        assertTrue("on the same line", badge.center.y in name.top..name.bottom)
        assertEquals("the row keeps its height", MonoSidePanelDefaults.RowHeight.value * DENSITY, row.height, 1f)
    }

    @Test fun oneWordLtr() = place("North Sports", "4K", rtl = false).checkOneLine(rtl = false)

    @Test fun oneWordRtl() = place("رياضة الشمال", "4K", rtl = true).checkOneLine(rtl = true)

    @Test fun severalWordsAreOneBadge() = place("North Sports", "VIP RAW", rtl = false).checkOneLine(rtl = false)

    @Test fun aLatinNameInArabicHasItOnItsLeft() = place("North Sports", "M RAW", rtl = true).checkOneLine(rtl = true)

    @Test fun aRowWithoutALabelIsAsTall() = assertEquals(MonoSidePanelDefaults.RowHeight.value * DENSITY, place("North Sports", null, rtl = false).row.height, 1f)

    private fun compact(rtl: Boolean) {
        val placed = place("A category with a very long name that needs a second line", "RAW", rtl, width = 236, compact = true)
        val badge = placed.badge!!
        assertEquals("the low row keeps its height", MonoSidePanelDefaults.CompactRowHeight.value * DENSITY, placed.row.height, 1f)
        assertTrue("one line", placed.name.height < 30f * DENSITY)
        assertTrue("room for the name: ${placed.name.width}", placed.name.width >= 90f * DENSITY)
        assertTrue("beside it, whole", if (rtl) badge.right <= placed.name.left else badge.left >= placed.name.right)
    }

    @Test fun aLowRowKeepsANameWithLabelAndCountInOneLineLtr() = compact(rtl = false)

    @Test fun aLowRowKeepsANameWithLabelAndCountInOneLineRtl() = compact(rtl = true)

    private fun wrapped(rtl: Boolean) {
        val placed = place("A category with a very long name that needs a second line", "BE RAW", rtl)
        val badge = placed.badge!!
        assertTrue("two lines", placed.name.height > 30f * DENSITY)
        assertTrue("beside the last line", badge.center.y > placed.name.center.y)
        assertTrue("inside the row", badge.left >= placed.row.left && badge.right <= placed.row.right && badge.bottom <= placed.row.bottom)
        assertTrue("whole", badge.width > 40f * DENSITY)
    }

    @Test fun aLongNameWrapsAndTheBadgeFollowsItsLastLineLtr() = wrapped(rtl = false)

    @Test fun aLongNameWrapsAndTheBadgeFollowsItsLastLineRtl() = wrapped(rtl = true)

    @Test
    fun theWidestQualityFitsBesideALogoOnTheLiveCard() {
        rule.setContent { MonoTheme(MonoFormFactor.TV) { MonoTechBadge("FHD", Modifier.testTag("badge")) } }
        assertTrue(rule.onNodeWithTag("badge").fetchSemanticsNode().size.width <= 44 * DENSITY)
    }

    private companion object {
        const val DENSITY = 2f
    }
}
