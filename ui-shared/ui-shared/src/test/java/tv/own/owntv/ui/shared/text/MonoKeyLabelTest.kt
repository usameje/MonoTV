package tv.own.owntv.ui.shared.text

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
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
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The keyboard's action keys, drawn with the real font and the icons' own paths, at rest and focused. The icon
 * and the word are each measured by their ink; the picture is written to build/reports/key-label.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class MonoKeyLabelTest {
    @get:Rule val rule = createComposeRule()

    /** [room]: the empty units at each side of [path] on its 24-unit grid. [tail]: Latin letters under the line, not centred by. */
    private class Key(val text: String, val path: String?, val icon: Dp = 15.dp, val room: Float = 0f, val tail: Boolean = false)

    private val globe = "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM3 12h18M12 3c2.2 2.5 3.4 5.5 3.4 9s-1.2 6.5-3.4 9c-2.2-2.5-3.4-5.5-3.4-9S9.8 5.5 12 3z"
    private val delete = "M9 5H19a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H9L3.6 12.7Q3 12 3.6 11.3ZM12.5 10l4 4M16.5 10l-4 4"
    private val clear = "M5 5l14 14M19 5L5 19"

    private val rows = listOf(
        listOf(Key("AR", globe, 17.dp, 2f), Key("مسافة", null), Key("حذف", delete, room = 2f), Key("مسح", clear, room = 4f)),
        listOf(Key("EN", globe, 17.dp, 2f), Key("Space", null, tail = true), Key("Delete", delete, room = 2f), Key("Clear", clear, room = 4f)),
        listOf(Key("KU", globe, 17.dp, 2f), Key("بۆشایی", null), Key("سڕینەوە", delete, room = 2f), Key("پاک", clear, room = 4f)),
    )

    @Test
    fun iconAndWordShareTheMiddleOfTheKey() {
        rule.setContent { MonoTheme(MonoFormFactor.TV) { Keys() } }
        rule.waitForIdle()
        val picture = rule.onNodeWithTag("root").captureToImage().asAndroidBitmap()
        File("build/reports/key-label").mkdirs()
        File("build/reports/key-label/keys.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val off = mutableListOf<String>()
        for (focused in listOf(false, true)) rows.flatten().forEach { key ->
            val bitmap = rule.onNodeWithTag("$focused ${key.text}").captureToImage().asAndroidBitmap()
            val ink = ink(bitmap)
            val split = if (key.path == null) null else widestGap(ink.keys)
            val icon = split?.let { at -> ink.filterKeys { it < at } }
            val word = if (split == null) ink else ink.filterKeys { it >= split }
            fun check(what: String, middle: Float, size: Int) {
                if (abs(middle - size / 2f) > 1.5f) off += "$focused ${key.text} $what: $middle in $size"
            }
            check("across", (ink.keys.min() + ink.keys.max() + 1) / 2f, bitmap.width)
            icon?.let { check("icon", middle(it), bitmap.height) }
            if (!key.tail) check("word", middle(word), bitmap.height)
        }
        assertTrue(off.joinToString("\n"), off.isEmpty())
    }

    private fun middle(ink: Map<Int, IntRange>) = (ink.values.minOf { it.first } + ink.values.maxOf { it.last } + 1) / 2f

    /** The first column after the widest empty stretch: the icon is before it, the word after it. */
    private fun widestGap(columns: Set<Int>): Int = columns.sorted().zipWithNext().maxBy { (a, b) -> b - a }.second

    /** Per column with ink, its first and last inked row. The colour at the key's middle left is its fill. */
    private fun ink(bitmap: Bitmap): Map<Int, IntRange> {
        fun green(x: Int, y: Int) = (bitmap.getPixel(x, y) shr 8) and 255
        val fill = green(3, bitmap.height / 2)
        val columns = sortedMapOf<Int, IntRange>()
        for (x in 12 until bitmap.width - 12) {
            val inked = (0 until bitmap.height).filter { abs(green(x, it) - fill) > 60 }
            if (inked.isNotEmpty()) columns[x] = inked.first()..inked.last()
        }
        return columns
    }

    @Composable
    private fun Keys() {
        val colors = MonoThemeTokens.colors
        Column(Modifier.testTag("root").background(colors.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (focused in listOf(false, true)) rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEach { DrawnKey(it, focused) } }
            }
        }
    }

    @Composable
    private fun DrawnKey(key: Key, focused: Boolean) {
        val colors = MonoThemeTokens.colors
        val color = if (focused) colors.onFocus else colors.onBackground
        // Opaque, as a capture of one key has nothing under it.
        val fill = if (focused) colors.focusFill else colors.keyFill.compositeOver(colors.surface)
        Box(Modifier.testTag("$focused ${key.text}").width(104.dp).height(34.dp).background(fill, MonoThemeTokens.shapes.small), Alignment.Center) {
            MonoKeyLabel(key.text, MonoThemeTokens.typography.meta, color, gap = 4.dp, iconRoom = key.icon * (key.room / 24f)) {
                if (key.path != null) Icon(key.path, key.icon, color)
            }
        }
    }

    @Composable
    private fun Icon(path: String, size: Dp, color: Color) = Canvas(Modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        scale(unit, unit, Offset.Zero) {
            drawPath(PathParser().parsePathString(path).toPath(), color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
