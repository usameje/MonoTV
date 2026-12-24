package tv.own.owntv.ui.components.mono

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation

private const val MIN_COUNTED_ALPHA = 128
private const val MAX_NEUTRAL_CHROMA = 40
private const val DARK_LUMA_LIMIT = 80
private const val LIGHT_LUMA_LIMIT = 180
private const val MIN_DARK_PERCENT = 60L
private const val MAX_LIGHT_PERCENT = 15L
private const val PERCENT_SCALE = 100L
private const val CHANNEL_MAX = 255
private const val CHANNEL_MASK = 0xFF
private const val LUMA_R = 299
private const val LUMA_G = 587
private const val LUMA_B = 114
private const val LUMA_SCALE = 1000

/**
 * Inverts neutral pixels of dark-ink transparent title logos so they remain readable on dark hero
 * backdrops, keeping coloured accents and semi-transparent edges intact.
 */
internal object DarkLogoTransformation : Transformation() {
    override val cacheKey: String = DarkLogoTransformation::class.java.name

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        if (width <= 0 || height <= 0 || input.isRecycled) return input

        val pixels = readPixels(input, width, height) ?: return input
        if (!isDarkInkLogo(pixels)) return input

        val recoloured = invertNeutralPixels(pixels)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        output.setPixels(recoloured, 0, width, 0, 0, width, height)
        return output
    }
}

private fun readPixels(bitmap: Bitmap, width: Int, height: Int): IntArray? {
    val pixels = IntArray(width * height)
    if (bitmap.config == Bitmap.Config.HARDWARE) {
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
        try {
            copy.getPixels(pixels, 0, width, 0, 0, width, height)
        } finally {
            copy.recycle()
        }
    } else {
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    }
    return pixels
}

internal fun isDarkInkLogo(pixels: IntArray): Boolean {
    var counted = 0
    var dark = 0
    var light = 0
    for (pixel in pixels) {
        val alpha = (pixel ushr 24) and CHANNEL_MASK
        if (alpha < MIN_COUNTED_ALPHA) continue
        counted++
        val r = (pixel ushr 16) and CHANNEL_MASK
        val g = (pixel ushr 8) and CHANNEL_MASK
        val b = pixel and CHANNEL_MASK
        val luma = lumaOf(r, g, b)
        if (isNeutral(r, g, b) && luma < DARK_LUMA_LIMIT) {
            dark++
        } else if (luma > LIGHT_LUMA_LIMIT) {
            light++
        }
    }
    if (counted == 0) return false
    return dark * PERCENT_SCALE >= counted * MIN_DARK_PERCENT &&
        light * PERCENT_SCALE <= counted * MAX_LIGHT_PERCENT
}

internal fun invertNeutralPixels(pixels: IntArray): IntArray = IntArray(pixels.size) { index ->
    invertIfNeutral(pixels[index])
}

private fun invertIfNeutral(pixel: Int): Int {
    val alpha = (pixel ushr 24) and CHANNEL_MASK
    if (alpha == 0) return pixel
    val r = (pixel ushr 16) and CHANNEL_MASK
    val g = (pixel ushr 8) and CHANNEL_MASK
    val b = pixel and CHANNEL_MASK
    if (!isNeutral(r, g, b)) return pixel
    return (alpha shl 24) or
        ((CHANNEL_MAX - r) shl 16) or
        ((CHANNEL_MAX - g) shl 8) or
        (CHANNEL_MAX - b)
}

private fun isNeutral(r: Int, g: Int, b: Int): Boolean =
    maxOf(r, g, b) - minOf(r, g, b) <= MAX_NEUTRAL_CHROMA

private fun lumaOf(r: Int, g: Int, b: Int): Int =
    (LUMA_R * r + LUMA_G * g + LUMA_B * b) / LUMA_SCALE
