package tv.own.owntv.ui.shared.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The top of the match window as the popup sets it, with the real font; pictures in build/reports/match. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoMatchSummaryTest {
    @get:Rule val rule = createComposeRule()

    private fun draw(title: String, explanation: String, label: String, value: String?, rtl: Boolean, file: String) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV) {
                    val spacing = MonoThemeTokens.spacing
                    Column(
                        Modifier.testTag("root").width(560.dp).background(MonoThemeTokens.colors.popupSurface).padding(spacing.xl),
                        Arrangement.spacedBy(spacing.md),
                    ) {
                        MonoText(title, style = MonoThemeTokens.typography.title, color = MonoThemeTokens.colors.onBackground)
                        MonoMatchSummary(explanation, label, value)
                    }
                }
            }
        }
        rule.waitForIdle()
        val picture = rule.onNodeWithTag("root").captureToImage().asAndroidBitmap()
        File("build/reports/match").mkdirs()
        File("build/reports/match/$file.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun box(text: String): Rect = rule.onNodeWithText(text, substring = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun labelAndValueShareALineUnderTheExplanation() {
        draw("Match EPG", "Pick the guide channel for “North One”.", "Current match:", "north.one (HD)", rtl = false, "en")
        val label = box("Current match:")
        val value = box("north.one (HD)")
        assertEquals(label.center.y, value.center.y, 2f)
        assertTrue(label.right < value.left && value.left - label.right <= 16f)
        assertTrue(label.top > box("Pick the guide channel for “North One”.").bottom)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun inArabicTheValueFollowsOnTheLeft() {
        draw("مطابقة دليل البرامج", "اختر قناة دليل البرامج المطابقة لـ «North One».", "المطابقة الحالية:", "north.one (HD)", rtl = true, "ar")
        val label = box("المطابقة الحالية:")
        val value = box("north.one (HD)")
        assertEquals(label.center.y, value.center.y, 2f)
        assertTrue(value.right < label.left && label.left - value.right <= 16f)
    }

    @Test
    fun aLongValueStaysOnItsLine() {
        val long = "a.very.long.guide.channel.name.".repeat(6)
        draw("Match EPG", "Pick the guide channel for “North One”.", "Current match:", long, rtl = false, "long")
        assertEquals(box("Current match:").height, box(long).height, 2f)
    }
}
