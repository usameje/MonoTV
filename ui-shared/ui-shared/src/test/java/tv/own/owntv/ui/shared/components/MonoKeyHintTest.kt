package tv.own.owntv.ui.shared.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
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

/** The key hints with the app's real font; the pictures go to build/reports/key-hint. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoKeyHintTest {
    @get:Rule val rule = createComposeRule()

    private class Bar(val hold: String, val hints: List<Pair<String, String>>, val zap: String)

    private val english = Bar("Hold OK", listOf("Watch" to "Options", "Catch-up" to "Options", "Remind me" to "Options"), "Change channel")
    private val arabic = Bar("اضغط مطولًا OK", listOf("مشاهدة" to "الخيارات", "مشاهدة البث الفائت" to "الخيارات", "ذكّرني" to "الخيارات"), "تغيير القناة")

    private fun draw(bar: Bar, rtl: Boolean, name: String): Bitmap {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV) {
                    Column(Modifier.testTag("root").background(MonoThemeTokens.colors.background).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                        bar.hints.forEachIndexed { at, (ok, hold) ->
                            Row(Modifier.testTag("bar$at"), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                MonoKeyHint(listOf("OK"), ok, Modifier.testTag("ok$at"))
                                MonoKeyHint(listOf(bar.hold), hold)
                            }
                        }
                        MonoKeyHint(listOf("▲", "▼", "CH+", "CH−"), bar.zap)
                    }
                }
            }
        }
        rule.waitForIdle()
        val picture = rule.onNodeWithTag("root").captureToImage().asAndroidBitmap()
        File("build/reports/key-hint").mkdirs()
        File("build/reports/key-hint/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        for (at in bar.hints.indices) {
            val width = rule.onNodeWithTag("bar$at").fetchSemanticsNode().size.width / DENSITY
            // At the largest zoom the page is 711 dp wide; the guide's category list takes 236 of it, and 48 are free at each edge.
            assertTrue("$name: a long hint reaches the category list: $width", width <= 711 - 2 * 48 - 236 - 16)
            assertTrue("$name: it stays in its strip", rule.onNodeWithTag("bar$at").fetchSemanticsNode().size.height <= 20 * DENSITY)
        }
        return picture
    }

    @Test
    fun capAndWordShareABaselineInEnglish() {
        val picture = draw(english, rtl = false, "en")
        val root = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        fun bottom(text: String): Int {
            val box = rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
            fun green(x: Int, y: Int) = (picture.getPixel(x - root.left.toInt(), y - root.top.toInt()) shr 8) and 255
            return (box.top.toInt() until box.bottom.toInt()).last { y ->
                (box.left.toInt() + 2 until box.right.toInt() - 2).any { green(it, y) > 110 }
            }
        }
        assertTrue("${bottom("OK")} and ${bottom("Watch")}", abs(bottom("OK") - bottom("Watch")) <= 1)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun theArabicBarFitsItsStripToo() { draw(arabic, rtl = true, "ar") }

    @Test
    fun aRightToLeftKeyNameReadsThatWay() {
        assertEquals("\u200FOK ڕابگرە", inReadingDirection("OK ڕابگرە", rtl = true))
        assertEquals("CH+", inReadingDirection("CH+", rtl = true))
        assertEquals("OK", inReadingDirection("OK", rtl = false))
    }

    @Test
    fun capAndWordAreReadableInEveryPalette() {
        for (theme in MonoThemeId.entries) {
            val colors = MonoPalettes.of(theme)
            for (under in listOf(colors.keyFill.compositeOver(colors.background), colors.background)) {
                val ratio = (colors.onSurfaceMuted.luminance() + 0.05f) / (under.luminance() + 0.05f)
                assertTrue("$theme: $ratio", ratio >= 4.5f)
            }
        }
    }

    private companion object {
        const val DENSITY = 2
    }
}
