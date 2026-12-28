package tv.own.owntv.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** A square channel logo in a wide tile, as drawn: 90 dp large, in the middle of 160 dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class ChannelLogoPixelsTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    @Test
    fun aLogoThatFillsItsSquareHasRoundCorners() {
        show { drawColor(Color.Red.toArgb()) }
        await("the corner is cut off") { at(LEFT + 1f, 45f) == Color.Red && at(LEFT + 0.5f, 0.5f) == PAGE && at(LEFT + 89f, 89f) == PAGE }
        assertEquals("the middle of its side stays", Color.Red, at(LEFT + 1f, 45f))
    }

    @Test
    fun transparentArtworkKeepsItsCorners() {
        val paint = Paint().apply { color = Color.Yellow.toArgb() }
        show {
            drawRect(0f, 0f, 30f, 30f, paint)
            drawRect(150f, 150f, 180f, 180f, paint)
        }
        await("the logo is there") { at(LEFT + 5f, 5f) == Color.Yellow }
        settle()
        assertEquals(Color.Yellow, at(LEFT + 0.5f, 0.5f))
        assertEquals(Color.Yellow, at(LEFT + 89f, 89f))
        assertEquals("a readable logo gets no plate", PAGE, at(LEFT + 45f, 45f))
    }

    @Test
    fun aDarkLogoStillGetsItsPlateAndKeepsItsCorners() {
        val paint = Paint().apply { color = Color.Black.toArgb() }
        show { drawRect(0f, 0f, 60f, 60f, paint) }
        await("a light plate stands behind it") { at(LEFT + 60f, 60f).luminance() > 0.7f }
        assertEquals("its own corner lies whole on the plate", Color.Black, at(LEFT + 0.5f, 0.5f))
        assertEquals("the plate is as wide as the logo, not as the tile", PAGE, at(5f, 45f))
    }

    @Test
    fun aSolidBadgeWithItsOwnLightAndDarkGetsNoPlate() {
        show {
            drawCircle(90f, 90f, 90f, Paint().apply { color = 0xFF101090.toInt() })
            drawRect(50f, 30f, 130f, 135f, Paint().apply { color = Color.White.toArgb() })
        }
        await("the badge is there") { at(LEFT + 45f, 45f) == Color.White }
        settle()
        assertEquals("no box around the disc", PAGE, at(LEFT + 3f, 3f))
    }

    @Test
    fun fromTheStartEdgeTheCornersAreThePicturesOwn() {
        show(atStart = true) { drawColor(Color.Red.toArgb()) }
        await("it stands at the left edge, its corner cut") { at(1f, 45f) == Color.Red && at(0.5f, 0.5f) == PAGE }
        assertEquals("it ends where the picture does", PAGE, at(92f, 45f))
        assertEquals("round there too", PAGE, at(89f, 0.5f))
    }

    @Test
    fun inArabicTheStartEdgeIsTheRightOne() {
        val paint = Paint().apply { color = Color.Black.toArgb() }
        show(atStart = true, LayoutDirection.Rtl) { drawRect(0f, 0f, 60f, 60f, paint) }
        await("the plate goes with it") { at(130f, 60f).luminance() > 0.7f }
        assertEquals("the logo's corner lies on it", Color.Black, at(70.5f, 0.5f))
        assertEquals("nothing in the middle's left", PAGE, at(LEFT + 5f, 45f))
    }

    @Test
    fun aSmallLogoInALargeWhitePictureFillsItsTile() {
        val paint = Paint().apply { color = Color.Red.toArgb() }
        show {
            drawColor(Color.White.toArgb())
            drawRect(70f, 70f, 110f, 110f, paint)
        }
        await("the logo is as large as its tile lets it") { at(LEFT + 20f, 20f) == Color.Red && at(LEFT + 70f, 70f) == Color.Red }
        assertEquals("a little white stays around it", Color.White, at(LEFT + 4f, 45f))
    }

    private fun show(atStart: Boolean = false, direction: LayoutDirection = LayoutDirection.Ltr, art: Canvas.() -> Unit) {
        val picture = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888).apply { Canvas(this).art() }
        val file = files.newFile("logo.png").apply { outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.testTag("tile").background(PAGE)) {
                        ChannelLogoTile(file.toURI().toString(), Modifier.size(160.dp, 90.dp), surface = PAGE, atStart = atStart) {}
                    }
                }
            }
        }
    }

    private fun await(what: String, condition: () -> Boolean) {
        runCatching { rule.waitUntil(5_000, condition) }.onFailure { assertTrue(what, condition()) }
    }

    /** Time for the logo to be measured, which happens beside the test. */
    private fun settle() = repeat(5) { Thread.sleep(50); rule.waitForIdle() }

    /** The colour at a place in dp, drawn anew: ask for the picture before its cut corner, which looks like no picture. */
    private fun at(x: Float, y: Float): Color {
        val tile = rule.onNodeWithTag("tile").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val dp = tile.width / 160f
        return Color(tile.getPixel((x * dp).toInt(), (y * dp).toInt()))
    }

    private companion object {
        const val LEFT = 35f
        val PAGE = Color(0xFF101418)
    }
}
