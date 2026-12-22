package tv.own.owntv.ui.shared.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The parts of the message for a channel that does not play, with the real font; pictures in build/reports/failure. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoFailurePartsTest {
    @get:Rule val rule = createComposeRule()

    private fun draw(name: String, rtl: Boolean, file: String): Bitmap {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV) {
                    Column(Modifier.testTag("root").background(MonoThemeTokens.colors.surfaceVariant).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        MonoFailureMark(Modifier.testTag("mark"))
                        MonoQuietChannelName(name, "FHD")
                    }
                }
            }
        }
        rule.waitForIdle()
        return rule.onNodeWithTag("root").captureToImage().asAndroidBitmap().also { picture ->
            File("build/reports/failure").mkdirs()
            File("build/reports/failure/$file.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** The middle of the text's inked rows. */
    private fun Bitmap.middle(text: String): Float {
        val root = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        val box = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val rows = (box.top.toInt() until box.bottom.toInt()).filter { y ->
            (box.left.toInt() until box.right.toInt()).any { x -> ((getPixel(x - root.left.toInt(), y - root.top.toInt()) shr 8) and 255) > 130 }
        }
        return (rows.first() + rows.last() + 1) / 2f
    }

    @Test
    fun nameAndQualityShareTheirCentreLine() {
        val picture = draw("NORTH", rtl = false, "en")
        assertTrue("${picture.middle("NORTH")} and ${picture.middle("FHD")}", abs(picture.middle("NORTH") - picture.middle("FHD")) <= 1f)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun theArabicNameToo() {
        // Letters between the baseline and the height of a capital, without tails or dots.
        val picture = draw("الاهلا", rtl = true, "ar")
        assertTrue("${picture.middle("الاهلا")} and ${picture.middle("FHD")}", abs(picture.middle("الاهلا") - picture.middle("FHD")) <= 3f)
    }

    @Test
    fun theMarkIsLargeAndInTheMiddle() {
        val picture = draw("NORTH", rtl = false, "mark")
        val root = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        val box = rule.onNodeWithTag("mark").fetchSemanticsNode().boundsInRoot
        val x = (box.center.x - root.left).toInt()
        val inner = (box.top.toInt() + 8 until box.bottom.toInt() - 8).map { it - root.top.toInt() }
        val error = picture.getPixel(x - 16, (box.center.y - root.top).toInt())
        val inked = inner.filter { picture.getPixel(x, it) != error }
        assertEquals("16 dp tall", 16f * 2, (inked.last() - inked.first() + 1).toFloat(), 2f)
        assertEquals("in the middle", box.center.y - root.top, (inked.first() + inked.last() + 1) / 2f, 1f)
    }

    @Test
    fun theMarkIsReadableInEveryPalette() {
        for (theme in MonoThemeId.entries) {
            val colors = MonoPalettes.of(theme)
            val ratio = (colors.error.luminance() + 0.05f) / (colors.background.luminance() + 0.05f)
            assertTrue("$theme: $ratio", ratio >= 4.5f)
        }
    }
}
