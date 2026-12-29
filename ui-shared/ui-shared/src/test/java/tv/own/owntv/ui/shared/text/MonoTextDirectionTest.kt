package tv.own.owntv.ui.shared.text

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.epg.ageText
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.epg.isolated
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** In which order [MonoText] really draws a line, read from its layout with the real font. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoTextDirectionTest {
    @get:Rule val rule = createComposeRule()

    /** The [parts] of [text] from left to right, as they stand on the screen. */
    private fun drawn(cases: List<Case>): List<List<String>> {
        val layouts = arrayOfNulls<TextLayoutResult>(cases.size)
        rule.setContent {
            Column {
                cases.forEachIndexed { i, case -> Show(case) { layouts[i] = it } }
            }
        }
        rule.waitForIdle()
        return cases.mapIndexed { i, case ->
            val layout = layouts[i]!!
            val text = layout.layoutInput.text.text
            case.parts.sortedBy { part -> layout.getBoundingBox(text.indexOf(part)).center.x }
        }
    }

    private class Case(val text: String, val parts: List<String>, val rtl: Boolean, val direction: TextDirection? = null)

    @Composable
    private fun Show(case: Case, onLayout: (TextLayoutResult) -> Unit) {
        CompositionLocalProvider(LocalLayoutDirection provides if (case.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            MonoTheme(MonoFormFactor.TV) { MonoText(case.text, maxLines = 1, onTextLayout = onLayout, textDirection = case.direction) }
        }
    }

    @Test
    fun aTimeRangeRunsWithThePage() {
        val arabic = formatTimeRange("7:15 ص", "7:40 ص")
        val latin = formatTimeRange("7:15 AM", "7:40 AM")
        val day = formatTimeRange("07:15", "07:40")
        val times = listOf("7:15", "7:40")
        val cases = listOf(arabic, latin, day).flatMap { listOf(Case(it, times, rtl = true), Case(it, times, rtl = false)) } +
            // The player's card asks for the text's own direction.
            listOf(Case(arabic, times, rtl = true, TextDirection.Content), Case(latin, times, rtl = false, TextDirection.Content))
        val expected = cases.map { if (it.rtl) times.reversed() else times }
        assertEquals(expected, drawn(cases))
    }

    @Test
    fun eachTimeKeepsItsOwnMark() {
        val parts = listOf("7:15", "ص", "7:40", "م")
        val range = formatTimeRange("7:15 ص", "7:40 م")
        assertEquals(listOf(listOf("م", "7:40", "ص", "7:15")), drawn(listOf(Case(range, parts, rtl = true))))
    }

    @Test
    fun partsBesideARangeRunWithThePageToo() {
        val range = formatTimeRange("7:15 ص", "7:40 ص")
        val held = Case("${isolated("Late News")} · $range", listOf("Late", "7:15", "7:40"), rtl = true)
        val sheet = Case("$range · ${ageText("PG-13")} · ${isolated("About it")}", listOf("7:15", "7:40", "12", "About"), rtl = true)
        assertEquals(listOf(held, sheet).map { it.parts.reversed() }, drawn(listOf(held, sheet)))
    }

    @Test
    fun aPlainTextKeepsItsOwnDirection() {
        val cases = listOf(
            Case("12 / 40", listOf("12", "40"), rtl = true),
            Case("Late News", listOf("Late", "News"), rtl = true),
            Case("${isolated("Sport")} News", listOf("Sport", "News"), rtl = true),
        )
        assertEquals(cases.map { it.parts }, drawn(cases))
    }

    @Test
    fun aSentenceThatStartsWithALatinNameRunsWithThePage() {
        val parts = listOf("User", "اختياري")
        val sentence = "User-Agent (اختياري)"
        assertEquals(listOf(parts.reversed()), drawn(listOf(Case(sentence.inPageDirection(rtl = true), parts, rtl = true))))
        assertEquals(sentence, sentence.inPageDirection(rtl = false))
        assertEquals("Late News", "Late News".inPageDirection(rtl = true))
    }
}
