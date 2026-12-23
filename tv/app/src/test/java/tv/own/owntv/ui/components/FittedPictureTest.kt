package tv.own.owntv.ui.components

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** A logo's round corners are where the picture is drawn, not where its tile ends. */
class FittedPictureTest {
    private val tile = Size(68f, 32f)

    @Test
    fun `a square logo in a wide tile is rounded at its own corners`() {
        val shape = FittedPictureShape(Size(300f, 300f), ContentScale.Fit, CornerSize(6.dp))
        val outline = shape.createOutline(tile, LayoutDirection.Ltr, Density(1f)) as Outline.Rounded
        assertEquals(Rect(18f, 0f, 50f, 32f), outline.bounds)
        assertEquals(6f, outline.roundRect.topLeftCornerRadius.x, 0.01f)
    }

    @Test
    fun `a wide logo keeps to the tile's width`() {
        assertEquals(Rect(0f, 7.5f, 68f, 24.5f), fittedPicture(Size(400f, 100f), tile))
        assertEquals("a low one is no pill", 2f, pictureCorner(Size(68f, 8f), 6f), 0.01f)
    }

    @Test
    fun `from the start edge its corners follow it in both directions`() {
        val shape = FittedPictureShape(Size(300f, 300f), ContentScale.Fit, CornerSize(6.dp), atStart = true)
        fun bounds(direction: LayoutDirection) = (shape.createOutline(tile, direction, Density(1f)) as Outline.Rounded).bounds
        assertEquals(Rect(0f, 0f, 32f, 32f), bounds(LayoutDirection.Ltr))
        assertEquals(Rect(36f, 0f, 68f, 32f), bounds(LayoutDirection.Rtl))
    }

    @Test
    fun `a picture that fills or has no size takes the whole tile`() {
        assertEquals(Rect(0f, 0f, 68f, 32f), fittedPicture(Size(300f, 300f), tile, ContentScale.Crop))
        assertEquals(Rect(0f, 0f, 68f, 32f), fittedPicture(Size.Zero, tile))
    }

    @Test
    fun `the plate's round corners leave the artwork's corners on it`() {
        for (radius in 1..12) {
            // From the middle of the plate's corner circle to the picture's corner.
            val away = radius - plateOverhang(radius.toFloat())
            assertTrue("$radius", hypot(away, away) <= radius)
        }
    }
}
