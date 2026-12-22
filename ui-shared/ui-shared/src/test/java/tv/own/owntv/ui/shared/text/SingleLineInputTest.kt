package tv.own.owntv.ui.shared.text

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The text of the TV's 44dp search field, drawn with the real font: an input next to the same text without a clip. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class SingleLineInputTest {
    @get:Rule val rule = createComposeRule()

    private class Ink(val top: Int, val bottom: Int, val pieces: Int, val height: Int)

    private val typed = "حىخغعج"

    /** Every Arabic key as a letter of its own, where its tail is longest, in texts that fit the field. */
    private val letters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.ARABIC).flatten().chunked(12).map { it.joinToString(" ") }

    @Test
    fun arabicIsNotCut_inAFieldThatStaysAsHigh() {
        val texts = letters + typed
        show { style -> texts.forEachIndexed { i, text -> Field("field$i", text, style); Free("free$i", text, style) } }
        for (i in texts.indices) {
            val field = ink("field$i")
            val free = ink("free$i")
            assertEquals("top of '${texts[i]}'", free.top, field.top)
            assertEquals("bottom of '${texts[i]}'", free.bottom, field.bottom)
            assertEquals("the field's height", 88, field.height)
        }
    }

    @Test
    fun theTextStaysWhereItWas() {
        val plain = @Composable { MonoThemeTokens.typography.body.copy(color = Color.White) }
        show { style -> Field("before", "E", plain()); Field("after", "E", style); Hint("hint", "E", style) }
        val before = ink("before")
        val after = ink("after")
        assertTrue("${before.top} -> ${after.top}", abs(before.top - after.top) <= 1)
        assertTrue("the placeholder ${ink("hint").top}, the text ${after.top}", abs(ink("hint").top - after.top) <= 1)
    }

    @Test
    fun typedLettersJoin() {
        show { style -> Field("word", typed, style); Field("spaced", typed.toList().joinToString(" "), style) }
        assertEquals(1, ink("word").pieces)
        assertEquals(typed.length, ink("spaced").pieces)
    }

    private fun show(content: @Composable (TextStyle) -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MonoTheme(MonoFormFactor.TV) {
                    val style = MonoThemeTokens.typography.body.singleLineInput().copy(color = Color.White, textDirection = TextDirection.Content)
                    Column(Modifier.width(300.dp).background(Color.Black)) { content(style) }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun Pill(tag: String, content: @Composable () -> Unit) {
        Box(Modifier.testTag(tag).fillMaxWidth().heightIn(min = 44.dp), Alignment.CenterStart) { content() }
    }

    @Composable
    private fun Field(tag: String, text: String, style: TextStyle) =
        Pill(tag) { BasicTextField(text, {}, Modifier.fillMaxWidth(), textStyle = style, singleLine = true) }

    @Composable
    private fun Free(tag: String, text: String, style: TextStyle) = Pill(tag) { BasicText(text, Modifier.fillMaxWidth(), style = style) }

    @Composable
    private fun Hint(tag: String, text: String, style: TextStyle) = Pill(tag) { MonoText(text, style = style, color = Color.White, maxLines = 1) }

    private fun ink(tag: String): Ink {
        val bitmap: Bitmap = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val rows = sortedSetOf<Int>()
        val columns = sortedSetOf<Int>()
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            if (((bitmap.getPixel(x, y) shr 8) and 255) > 48) { rows += y; columns += x }
        }
        return Ink(rows.first(), rows.last(), columns.count { it - 1 !in columns }, bitmap.height)
    }
}
