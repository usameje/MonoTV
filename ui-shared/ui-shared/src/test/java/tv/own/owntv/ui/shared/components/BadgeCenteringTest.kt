package tv.own.owntv.ui.shared.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/**
 * Renders the rating badge (chip and card), the age box and a facts line with the app's real font at TV
 * density (xhdpi, 1920 x 1080 px), in LTR, RTL and an Arabic locale, then measures the pixels: the ink
 * bounding box of the score, the ring (or dot), the source label and the age text against the centre of
 * their container. Every vertical offset, and the horizontal offset of the age text in its box, must be
 * within one pixel. The PNGs go to build/reports/badge-centering for a look.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class BadgeCenteringTest {
    @get:Rule val rule = createComposeRule()

    private val page = Color(0xFF14181B)
    private val report = mutableListOf<String>()
    private val failures = mutableListOf<String>()

    @Test fun ltr() = run("ltr", rtl = false)

    @Test fun rtl() = run("rtl", rtl = true)

    @Test @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi") fun arabicLocaleRtl() = run("ar", rtl = true)

    private fun run(name: String, rtl: Boolean) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MonoTheme(MonoFormFactor.TV) {
                    Column(Modifier.testTag("root").background(page).padding(16.dp)) {
                        Case("chip_imdb") { MonoRatingBadge(8.9, RatingSource.IMDB, Modifier.testTag("chip")) }
                        Case("chip_tmdb") { MonoRatingBadge(7.0, RatingSource.TMDB, Modifier.testTag("chip")) }
                        Case("chip_provider") { MonoRatingBadge(4.2, RatingSource.PROVIDER, Modifier.testTag("chip")) }
                        Case("card") { MonoRatingBadge(8.9, RatingSource.IMDB, Modifier.testTag("card_row"), size = RatingBadgeSize.CARD) }
                        Case("age") { AgeRatingBox(16) }
                        Case("age_0") { AgeRatingBox(0) }
                        Case("tech") { MonoTechBadge("4K", Modifier.testTag("tech_box"), textModifier = Modifier.testTag("tech_text")) }
                        Case("tech_compact") {
                            MonoTechBadge("FHD", Modifier.testTag("tech_box"), textModifier = Modifier.testTag("tech_text"), compact = true)
                        }
                        Case("tech_cam") {
                            MonoTechBadge("CAM", Modifier.testTag("tech_box"), TechBadgeTone.Warning, textModifier = Modifier.testTag("tech_text"))
                        }
                        Case("facts") {
                            HeroFacts(null, RatingSource.IMDB, listOf("Drama", "2h 10m", "2025"), ageRating = "16")
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val image = rule.onNodeWithTag("root").captureToImage()
        val bitmap = image.asAndroidBitmap()
        File("build/reports/badge-centering").mkdirs()
        File("build/reports/badge-centering/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val px = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
        val origin = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot

        fun ink(rect: androidx.compose.ui.geometry.Rect, bg: Int, padY: Int): IntArray? {
            val l = rect.left.toInt().coerceAtLeast(0)
            val r = rect.right.toInt().coerceAtMost(bitmap.width)
            val t = (rect.top.toInt() - padY).coerceAtLeast(0)
            val b = (rect.bottom.toInt() + padY).coerceAtMost(bitmap.height)
            var minX = Int.MAX_VALUE; var maxX = -1; var minY = Int.MAX_VALUE; var maxY = -1
            for (y in t until b) for (x in l until r) {
                val c = px[y * bitmap.width + x]
                val d = maxOf(abs(((c shr 16) and 255) - ((bg shr 16) and 255)), abs(((c shr 8) and 255) - ((bg shr 8) and 255)), abs((c and 255) - (bg and 255)))
                if (d > 48) { minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y) }
            }
            return if (maxX < 0) null else intArrayOf(minX, minY, maxX + 1, maxY + 1)
        }

        fun measure(case: String, container: String, parts: List<String>, bgFor: (androidx.compose.ui.geometry.Rect) -> Int, horizontalPart: String? = null, padY: Int = 4) {
            val c = boxOf(case, container)
            val bg = bgFor(c)
            val cy = (c.top + c.bottom) / 2f
            val cx = (c.left + c.right) / 2f
            for (part in parts) {
                val r = boxOf(case, part)
                val b = ink(r, bg, padY = padY)
                if (b == null) { failures += "$name/$case/$part: no ink"; continue }
                val dy = (b[1] + b[3]) / 2f - cy
                val dx = (b[0] + b[2]) / 2f - cx
                report += "%-5s %-14s %-14s dy=%+.1fpx%s".format(java.util.Locale.ROOT, name, case, part, dy, if (part == horizontalPart) " dx=%+.1fpx".format(java.util.Locale.ROOT, dx) else "")
                // The Arabic provider name has descenders, which the ink box includes: its baseline sits on the
                // centre line, so allow what they add (about 2.5px at this size).
                val limit = if (name == "ar" && case == "chip_provider" && part == "rating_source") 3.0f else 1.0f
                if (abs(dy) > limit) failures += "$name/$case/$part: vertical offset ${"%+.1f".format(java.util.Locale.ROOT, dy)}px"
                if (part == horizontalPart && abs(dx) > 1.0f) failures += "$name/$case/$part: horizontal offset ${"%+.1f".format(java.util.Locale.ROOT, dx)}px"
            }
        }
        // Each case is a Box tagged "case_<name>" holding the element under test.
        fun fillAt(c: androidx.compose.ui.geometry.Rect): Int = px[((c.top + c.bottom) / 2f).toInt() * bitmap.width + (c.left + 3f).toInt()]
        measure("chip_imdb", "chip", listOf("rating_ring", "rating_score", "rating_source"), ::fillAt)
        measure("chip_tmdb", "chip", listOf("rating_ring", "rating_score", "rating_source"), ::fillAt)
        measure("chip_provider", "chip", listOf("rating_ring", "rating_score", "rating_source"), ::fillAt)
        measure("card", "card_row", listOf("rating_dot", "rating_score"), { page.toArgb() })
        measure("age", "age_box", listOf("age_text"), ::fillAt, horizontalPart = "age_text")
        measure("age_0", "age_box", listOf("age_text"), ::fillAt, horizontalPart = "age_text")
        measure("tech", "tech_box", listOf("tech_text"), ::fillAt, horizontalPart = "tech_text")
        measure("tech_compact", "tech_box", listOf("tech_text"), ::fillAt, horizontalPart = "tech_text")
        // The warning fill differs from the page by more than the ink threshold: scan inside the text box only.
        measure("tech_cam", "tech_box", listOf("tech_text"), ::fillAt, horizontalPart = "tech_text", padY = 0)
        measure("facts", "facts_line", listOf("fact_0", "fact_1", "fact_2"), { page.toArgb() })
        measure("facts", "age_box", listOf("age_text"), ::fillAt, horizontalPart = "age_text")
        println("BADGE-CENTERING\n" + report.joinToString("\n"))
        File("build/reports/badge-centering/$name.txt").writeText(report.joinToString("\n"))
        assertTrue("Off-centre by more than 1px:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    // Looks a tag up inside one case's subtree.
    private fun boxOf(case: String, tag: String): androidx.compose.ui.geometry.Rect {
        val origin = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        val scope = rule.onNodeWithTag("case_$case", useUnmergedTree = true).fetchSemanticsNode()
        fun find(n: androidx.compose.ui.semantics.SemanticsNode): androidx.compose.ui.semantics.SemanticsNode? =
            if (n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) == tag) n
            else n.children.firstNotNullOfOrNull { find(it) }
        val node = scope.children.firstNotNullOfOrNull { find(it) } ?: find(scope) ?: error("no $tag in $case")
        return node.boundsInRoot.translate(-origin.left, -origin.top)
    }

    @Composable
    private fun Case(name: String, content: @Composable () -> Unit) {
        Box(Modifier.testTag("case_$name").padding(vertical = 6.dp)) { content() }
    }
}
