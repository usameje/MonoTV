package tv.own.owntv.ui.shared.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

class MonoProgressBarTest {
    /**
     * Filled against unfilled, and unfilled against the dark rim behind it: 3:1. In four dark palettes the
     * accent is under 9:1 on black, so 3:1 twice is impossible with the exact accent; there the two are split
     * evenly, at 2.8 or more (owner's choice).
     */
    @Test fun bothPartsStandOut_inEveryPalette() {
        val evenSplit = setOf(MonoThemeId.MIDNIGHT, MonoThemeId.GRAPHITE, MonoThemeId.VIOLET, MonoThemeId.ROSE)
        for (theme in MonoThemeId.entries) for (dark in listOf(true, false)) {
            val c = MonoPalettes.of(theme, dark)
            val least = if (dark && theme in evenSplit) 2.8f else 3f
            val case = "$theme dark=$dark"
            assertTrue("$case fill/track ${contrast(c.accent, c.progressTrack)}", contrast(c.accent, c.progressTrack) >= least)
            assertTrue("$case track/rim ${contrast(c.progressTrack, c.pictureShade)}", contrast(c.progressTrack, c.pictureShade) >= least)
            assertTrue("$case fill/rim", contrast(c.accent, c.pictureShade) >= 3f)
        }
    }

    /** The unfilled part is a colour of the theme, not a grey (Graphite's own accent is one). */
    @Test fun theTrackIsAShadeOfTheAccent() {
        for (theme in MonoThemeId.entries.filter { it != MonoThemeId.GRAPHITE }) for (dark in listOf(true, false)) {
            val track = MonoPalettes.of(theme, dark).progressTrack
            val spread = maxOf(track.red, track.green, track.blue) - minOf(track.red, track.green, track.blue)
            assertTrue("$theme dark=$dark $spread", spread > 0.08f)
        }
        // A changed accent changes the track with it.
        val colors = MonoPalettes.of(MonoThemeId.MIDNIGHT, true)
        assertFalse(colors.progressTrack == MonoPalettes.of(MonoThemeId.ROSE, true).progressTrack)
    }

    @Test fun fillsFromTheStartEdge_exceptMediaTime() {
        assertFalse(fillsFromRight(LayoutDirection.Ltr, alwaysLtr = false))
        assertTrue(fillsFromRight(LayoutDirection.Rtl, alwaysLtr = false))
        assertFalse(fillsFromRight(LayoutDirection.Rtl, alwaysLtr = true))
        assertEquals(ProgressFill(0f, 25f), progressFill(0.25f, 100f, 4f, fromRight = false))
        assertEquals(ProgressFill(75f, 25f), progressFill(0.25f, 100f, 4f, fromRight = true))
    }

    @Test fun aVerySmallProgressShowsAPiece_andNoneShowsNone() {
        assertEquals(ProgressFill(0f, 8f), progressFill(0.001f, 100f, 4f, fromRight = false))
        assertEquals(ProgressFill(92f, 8f), progressFill(0.001f, 100f, 4f, fromRight = true))
        assertEquals(0f, progressFill(0f, 100f, 4f, fromRight = false).width)
        assertEquals(100f, progressFill(1.7f, 100f, 4f, fromRight = false).width)
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.compositeOver(Color.Black).luminance() + 0.05f
        val y = b.compositeOver(Color.Black).luminance() + 0.05f
        return if (x > y) x / y else y / x
    }
}
