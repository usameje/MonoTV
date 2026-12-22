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
    private val palettes = MonoThemeId.entries.flatMap { theme -> listOf(true, false).map { "$theme dark=$it" to MonoPalettes.of(theme, it) } }

    @Test fun theEmptyPart_isTranslucent_lightOnPictures_andTheTextColourOnSurfaces() {
        for ((case, c) in palettes) {
            assertEquals(case, Color(0xFFF2F2EE).copy(alpha = 0.35f), c.progressTrackOnPicture)
            assertEquals(case, c.onBackground.copy(alpha = 0.35f), c.progressTrack)
            assertEquals("$case accent", 1f, c.accent.alpha)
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
