package tv.own.owntv.ui.shared.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

/** The progress bar's empty part and the badge on a picture, in every palette. */
class PictureTokensTest {
    private val greys = (0..20).map { Color(it / 20f, it / 20f, it / 20f) }
    private val palettes = MonoThemeId.entries.map { "$it" to MonoPalettes.of(it) }

    @Test fun theEmptyPart_isTheLightTextColourAt35Percent_andDarkOnAFocusedRow() {
        for ((case, c) in palettes) {
            assertEquals(case, Color(0xFFF2F2EE).copy(alpha = 0.35f), progressTrackColor(c, onFocusFill = false))
            assertEquals(case, c.onFocus.copy(alpha = 0.35f), progressTrackColor(c, onFocusFill = true))
            assertEquals("$case accent", 1f, c.accent.alpha)
        }
    }

    /** At the bar's place on a card (the gradient at 66%), over the worst grey picture: 1.30 (Midnight). */
    @Test fun onADarkGradient_theFilledPartIsBrighter_onEveryPicture() {
        for ((case, c) in palettes) {
            val (fill, track) = c.accent to c.progressTrack
            for (picture in greys) {
                val empty = track.compositeOver(c.pictureShade.copy(alpha = 0.66f).compositeOver(picture))
                assertTrue("$case ${picture.red}", fill.luminance() > empty.luminance())
                assertTrue("$case ${picture.red}: ${contrast(fill, empty)}", contrast(fill, empty) >= 1.28f)
            }
        }
    }

    /** On a hero's wash (the page colour at 90%): the parts at least 1.94 (Midnight), the empty part 2 from the wash. */
    @Test fun onAWash_bothPartsShow_onEveryPicture() {
        for ((case, c) in palettes) {
            val (fill, track) = c.accent to c.progressTrack
            for (picture in greys) {
                val wash = c.background.copy(alpha = 0.90f).compositeOver(picture)
                val empty = track.compositeOver(wash)
                assertTrue("$case ${picture.red} parts ${contrast(fill, empty)}", contrast(fill, empty) >= 1.85f)
                assertTrue("$case ${picture.red} empty ${contrast(empty, wash)}", contrast(empty, wash) >= 2f)
            }
        }
    }

    @Test fun theBadgeOnAPicture_isThePlainBadgeOverThePage_at70Percent() {
        for ((case, c) in palettes) {
            val solid = c.onBackground.copy(alpha = 0.16f).compositeOver(c.background)
            assertEquals(case, solid.copy(alpha = 0.70f), c.badgeOnPicture)
            assertEquals(case, c.badgeOnPicture to c.onBackground, techBadgeColors(c, TechBadgeTone.Normal, false, Color.Unspecified, onPicture = true))
        }
    }

    /**
     * The owner's choice is 70% in every theme, aiming at 4.5:1. They reach it on all but the brightest
     * pictures: 4.09 (Graphite) to 4.27 (Midnight) on pure white.
     */
    @Test fun theBadgesInk_readsOnAnyPicture() {
        for ((case, c) in palettes) {
            val onWhite = contrast(c.onBackground, c.badgeOnPicture.compositeOver(Color.White))
            val onBlack = contrast(c.onBackground, c.badgeOnPicture.compositeOver(Color.Black))
            assertTrue("$case on white $onWhite", onWhite >= 4.0f)
            assertTrue("$case on black $onBlack", onBlack >= 4.5f)
        }
    }

    /** The player's light badge: dark ink on the see-through white box, over a black and over a white picture. */
    @Test fun theLightBadgesInk_readsOnAnyPicture() {
        for ((case, c) in palettes) {
            val (fill, ink) = techBadgeColors(c, TechBadgeTone.Normal, false, Color.Unspecified, light = true)
            assertEquals(case, c.focusFill.copy(alpha = LIGHT_FILL_ALPHA) to c.onFocus, fill to ink)
            for (picture in listOf(Color.Black, Color.White)) {
                val ratio = contrast(ink, fill.compositeOver(picture))
                assertTrue("$case ${picture.red} $ratio", ratio >= 7f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return if (x > y) x / y else y / x
    }
}
