package tv.own.owntv.ui.shared.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The TV's single-line controls (hero/pill button with an icon, a letter key, a wide key with an icon such
 * as Delete, a chip) at TV density, in LTR, RTL and an Arabic locale. Each is built the way the app builds
 * it (a Box or Row with the icon and the label centred vertically) and drawn twice: with the default
 * MonoText style ("before": top-aligned, untrimmed line box) and with [control] ("after"). The ink of the
 * label and of the icon is measured against the centre of the control; only "after" is asserted, to
 * within one pixel. Both sets of numbers are printed and written to build/reports/control-centering.
 *
 * The icon is a plain disc here (the ui-shared module has no icon set); what is measured is where the
 * Row puts it relative to the label, which is what the real icons inherit.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class ControlCenteringTest {
    @get:Rule val rule = createComposeRule()

    private val page = Color(0xFF14181B)
    private val fill = Color(0xFF2A3036)
    private val report = mutableListOf<String>()
    private val failures = mutableListOf<String>()

    @Test fun ltr() = run("ltr", rtl = false, latin = true)

    @Test fun rtl() = run("rtl", rtl = true, latin = true)

    @Test @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi") fun arabicLocaleRtl() = run("ar", rtl = true, latin = false)

    private class Case(val name: String, val label: String, val arabic: String, val height: Int, val icon: Int?, val pick: (TextStyle, TextStyle) -> TextStyle)

    // Labels without descenders in both scripts, so the ink box is the letters' own: Arabic "لا" and "الله"-style
    // forms sit on the baseline.
    private val cases = listOf(
        Case("pill_icon", "Home", "لا", 40, 18) { _, meta -> meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
        Case("key_letter", "E", "ا", 34, null) { button, _ -> button },
        Case("key_wide_icon", "Delete", "لا", 34, 15) { _, meta -> meta },
        Case("chip", "Sort", "لا", 36, 15) { button, _ -> button },
    )

    private fun run(name: String, rtl: Boolean, latin: Boolean) {
        measure(name, rtl, latin)
        println("CONTROL-CENTERING\n" + report.joinToString("\n"))
        File("build/reports/control-centering").mkdirs()
        File("build/reports/control-centering/$name.txt").writeText(report.joinToString("\n"))
        assertTrue("Off-centre by more than 1px:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private fun measure(name: String, rtl: Boolean, latin: Boolean) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV, darkTheme = true) {
                    Column(Modifier.testTag("root").background(page).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (after in listOf(false, true)) cases.forEach { c -> Control(c, if (latin) c.label else c.arabic, after) }
                    }
                }
            }
        }
        rule.waitForIdle()
        val bitmap = rule.onNodeWithTag("root").captureToImage().asAndroidBitmap()
        File("build/reports/control-centering").mkdirs()
        File("build/reports/control-centering/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val px = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
        val origin = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot

        fun rect(t: String): Rect = rule.onNodeWithTag(t, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.translate(-origin.left, -origin.top)

        fun inkCentreY(r: Rect, bg: Int): Float? {
            var minY = Int.MAX_VALUE; var maxY = -1
            for (y in (r.top.toInt() - 4).coerceAtLeast(0) until (r.bottom.toInt() + 4).coerceAtMost(bitmap.height)) {
                for (x in r.left.toInt().coerceAtLeast(0) until r.right.toInt().coerceAtMost(bitmap.width)) {
                    val c = px[y * bitmap.width + x]
                    val d = maxOf(abs(((c shr 16) and 255) - ((bg shr 16) and 255)), abs(((c shr 8) and 255) - ((bg shr 8) and 255)), abs((c and 255) - (bg and 255)))
                    if (d > 48) { minY = minOf(minY, y); maxY = maxOf(maxY, y) }
                }
            }
            return if (maxY < 0) null else (minY + maxY + 1) / 2f
        }

        for (tag in listOf("before", "after")) for (c in cases) {
            val after = tag == "after"
            val box = rect("${tag}_${c.name}_box")
            val bg = px[((box.top + box.bottom) / 2f).toInt() * bitmap.width + (box.left + 3f).toInt()]
            val cy = (box.top + box.bottom) / 2f
            val parts = listOfNotNull("label", if (c.icon != null) "icon" else null)
            for (part in parts) {
                val dy = (inkCentreY(rect("${tag}_${c.name}_$part"), bg) ?: run { failures += "$name/$tag/${c.name}/$part: no ink"; continue }) - cy
                report += "%-3s %-6s %-14s %-5s dy=%+.1fpx".format(Locale.ROOT, name, tag, c.name, part, dy)
                if (after && abs(dy) > 1.0f) failures += "$name/${c.name}/$part: vertical offset ${"%+.1f".format(Locale.ROOT, dy)}px"
            }
        }
    }

    @Composable
    private fun Control(c: Case, text: String, after: Boolean) {
        val id = (if (after) "after_" else "before_") + c.name
        val typography = MonoThemeTokens.typography
        val base = c.pick(typography.button, typography.meta)
        val style = if (after) base.control() else base
        val icon = @Composable {
            if (c.icon != null) {
                Canvas(Modifier.size(c.icon.dp).testTag("${id}_icon")) { drawCircle(Color.White, radius = size.minDimension * 0.4f) }
            }
        }
        Box(
            Modifier.testTag("${id}_box").width(if (c.icon == null) 40.dp else 160.dp).height(c.height.dp).background(fill),
            contentAlignment = if (c.name == "pill_icon") Alignment.CenterStart else Alignment.Center,
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon()
                MonoText(text, Modifier.testTag("${id}_label"), style = style, color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}
