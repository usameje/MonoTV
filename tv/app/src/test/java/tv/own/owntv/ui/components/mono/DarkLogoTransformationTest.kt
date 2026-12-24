package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkLogoTransformationTest {

    @Test
    fun allBlackLogoIsDetectedAndInvertedToWhite() {
        val black = argb(255, 0, 0, 0)
        val white = argb(255, 255, 255, 255)
        val pixels = IntArray(100) { black }

        assertTrue(isDarkInkLogo(pixels))
        assertArrayEquals(IntArray(100) { white }, invertNeutralPixels(pixels))
    }

    @Test
    fun blackLogoWithSmallWhiteFigureInvertsBoth() {
        val black = argb(255, 0, 0, 0)
        val white = argb(255, 255, 255, 255)
        val pixels = IntArray(100) { if (it < 90) black else white }

        assertTrue(isDarkInkLogo(pixels))
        val recoloured = invertNeutralPixels(pixels)
        assertArrayEquals(IntArray(100) { if (it < 90) white else black }, recoloured)
    }

    @Test
    fun whiteLogoIsNotDarkInk() {
        val white = argb(255, 255, 255, 255)
        val pixels = IntArray(100) { white }

        assertFalse(isDarkInkLogo(pixels))
    }

    @Test
    fun redLogoIsNotDarkInk() {
        val red = argb(255, 220, 20, 20)
        val pixels = IntArray(100) { red }

        assertFalse(isDarkInkLogo(pixels))
    }

    @Test
    fun blackPlateWithMuchWhiteTextIsNotDarkInk() {
        val black = argb(255, 0, 0, 0)
        val white = argb(255, 255, 255, 255)
        val pixels = IntArray(100) { if (it < 75) black else white }

        assertFalse(isDarkInkLogo(pixels))
    }

    @Test
    fun blackTextWithSmallRedAccentInvertsBlackAndKeepsRed() {
        val black = argb(255, 10, 10, 10)
        val invertedBlack = argb(255, 245, 245, 245)
        val red = argb(255, 220, 20, 20)
        val pixels = IntArray(100) { if (it < 80) black else red }

        assertTrue(isDarkInkLogo(pixels))
        val recoloured = invertNeutralPixels(pixels)
        assertArrayEquals(IntArray(100) { if (it < 80) invertedBlack else red }, recoloured)
    }

    @Test
    fun halfTransparentBlackEdgeIsInvertedWithAlphaKept() {
        val solidBlack = argb(255, 0, 0, 0)
        val softEdge = argb(64, 0, 0, 0)
        val midEdge = argb(127, 20, 20, 20)
        val pixels = intArrayOf(solidBlack, solidBlack, softEdge, midEdge)

        assertTrue(isDarkInkLogo(pixels))
        val recoloured = invertNeutralPixels(pixels)
        assertEquals(argb(255, 255, 255, 255), recoloured[0])
        assertEquals(argb(255, 255, 255, 255), recoloured[1])
        assertEquals(argb(64, 255, 255, 255), recoloured[2])
        assertEquals(argb(127, 235, 235, 235), recoloured[3])
    }

    @Test
    fun fullyTransparentLogoIsNotDarkInk() {
        val transparent = argb(0, 0, 0, 0)
        val pixels = IntArray(100) { transparent }

        assertFalse(isDarkInkLogo(pixels))
        assertFalse(isDarkInkLogo(IntArray(0)))
        assertArrayEquals(pixels, invertNeutralPixels(pixels))
    }

    @Test
    fun cacheKeyIsConstantAndNonBlank() {
        assertTrue(DarkLogoTransformation.cacheKey.isNotBlank())
        assertEquals(DarkLogoTransformation.cacheKey, DarkLogoTransformation.cacheKey)
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b
}
