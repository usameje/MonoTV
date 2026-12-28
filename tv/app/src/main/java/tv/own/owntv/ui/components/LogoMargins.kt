package tv.own.owntv.ui.components

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The part of a logo's picture that is drawn on, in shares of its sides: some providers put a small logo in the middle
 * of a large empty picture, white or transparent, and in its tile the logo is then tiny.
 */
internal data class LogoArt(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Only a picture this empty is cut: its logo is at most so much of its width, and of its height. */
private const val SMALL_ART = 0.7f

/** What stays around the logo, in shares of the picture. */
private const val AIR = 0.04f
private const val MOST_STEPS = 96
private const val CLEAR_ALPHA = 24

/** How far from the empty colour a pixel must be, so that a JPEG's noise is not taken for a drawing. */
private const val OTHER_COLOUR = 40

/** Where the drawing is when it is small in its picture; null when it is not, or when the picture has no one empty colour. */
internal fun Bitmap.smallArt(): LogoArt? {
    if (width < 2 || height < 2) return null
    val empty = getPixel(0, 0)
    val corners = listOf(getPixel(width - 1, 0), getPixel(0, height - 1), getPixel(width - 1, height - 1))
    if (corners.any { differs(it, empty) }) return null
    val stepX = max(1, width / MOST_STEPS)
    val stepY = max(1, height / MOST_STEPS)
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height step stepY) for (x in 0 until width step stepX) {
        if (!differs(getPixel(x, y), empty)) continue
        if (x < left) left = x
        if (x > right) right = x
        if (y < top) top = y
        if (y > bottom) bottom = y
    }
    if (right < 0) return null
    val art = LogoArt(
        (left - stepX).toFloat() / width - AIR, (top - stepY).toFloat() / height - AIR,
        (right + stepX).toFloat() / width + AIR, (bottom + stepY).toFloat() / height + AIR,
    )
    if (art.right - art.left > SMALL_ART || art.bottom - art.top > SMALL_ART) return null
    return LogoArt(art.left.coerceAtLeast(0f), art.top.coerceAtLeast(0f), art.right.coerceAtMost(1f), art.bottom.coerceAtMost(1f))
}

private fun differs(pixel: Int, empty: Int): Boolean {
    val clear = pixel ushr 24 < CLEAR_ALPHA
    if (empty ushr 24 < CLEAR_ALPHA) return !clear
    return clear || listOf(16, 8, 0).any { abs((pixel ushr it and 0xFF) - (empty ushr it and 0xFF)) > OTHER_COLOUR }
}

/** Cuts a picture down to its [art]. */
internal class LogoArtCut(private val art: LogoArt) : Transformation() {
    override val cacheKey: String = "LogoArtCut-$art"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val x = (art.left * input.width).roundToInt()
        val y = (art.top * input.height).roundToInt()
        val width = ((art.right - art.left) * input.width).roundToInt().coerceIn(1, input.width - x)
        val height = ((art.bottom - art.top) * input.height).roundToInt().coerceIn(1, input.height - y)
        return Bitmap.createBitmap(input, x, y, width, height)
    }
}
