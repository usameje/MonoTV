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
    private val palettes = MonoThemeId.entries.flatMap { theme -> listOf(true, false).map { "$theme dark=$it" to MonoPalettes.of(theme, it) } }

    @Test fun theEmptyPart_isTranslucent_lightOnPictures_andTheTextColourOnSurfaces() {
        for ((case, c) in palettes) {
            assertEquals(case, Color(0xFFF2F2EE).copy(alpha = 0.35f), c.progressTrackOnPicture)
            assertEquals(case, c.onBackground.copy(alpha = 0.35f), c.progressTrack)
            assertEquals("$case accent", 1f, c.accent.alpha)
        }
    }

    @Test fun theBarsColours_followWhatIsBehindIt() {
        for (theme in MonoThemeId.entries) for (dark in listOf(true, false)) {
            val c = MonoPalettes.of(theme, dark)
            val case = "$theme dark=$dark"
            assertEquals(case, MonoPalettes.dark(theme).accent, c.accentOnDark)
            assertEquals(case, ProgressBarColors(c.accentOnDark, c.progressTrackOnPicture), progressBarColors(c, BarBackground.Dark))
            assertEquals(case, ProgressBarColors(c.accent, c.progressTrack), progressBarColors(c, BarBackground.Page))
            // A dark theme's bar is the same on both.
            if (dark) assertEquals(case, progressBarColors(c, BarBackground.Dark), progressBarColors(c, BarBackground.Page))
        }
    }

    /** At the bar's place on a card (the gradient at 66%), over the worst grey picture: 1.30 (Midnight). */
    @Test fun onADarkGradient_theFilledPartIsBrighter_onEveryPicture() {
        for ((case, c) in palettes) {
            val (fill, track) = progressBarColors(c, BarBackground.Dark)
            for (picture in greys) {
                val empty = track.compositeOver(c.pictureShade.copy(alpha = 0.66f).compositeOver(picture))
                assertTrue("$case ${picture.red}", fill.luminance() > empty.luminance())
                assertTrue("$case ${picture.red}: ${contrast(fill, empty)}", contrast(fill, empty) >= 1.28f)
            }
        }
    }

    /** On a hero's wash (the page colour at 90%): the parts at least 1.90 (light Amber), the empty part 2.1 from the wash. */
    @Test fun onAWash_bothPartsShow_onEveryPicture() {
        for ((case, c) in palettes) {
            val (fill, track) = progressBarColors(c, BarBackground.Page)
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
     * The owner's choice is 70% in every theme, aiming at 4.5:1. Dark themes reach it on all but the brightest
     * pictures: 4.09 (Graphite) to 4.27 (Midnight) on pure white.
     */
    @Test fun theBadgesInk_readsOnAnyPicture() {
        for ((case, c) in palettes) {
            val onWhite = contrast(c.onBackground, c.badgeOnPicture.compositeOver(Color.White))
            val onBlack = contrast(c.onBackground, c.badgeOnPicture.compositeOver(Color.Black))
            assertTrue("$case on white $onWhite", onWhite >= if (c.isDark) 4.0f else 4.5f)
            assertTrue("$case on black $onBlack", onBlack >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return if (x > y) x / y else y / x
    }
}
