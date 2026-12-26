package tv.own.owntv.player

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerHudThemeAndBadgesTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun cleanLiveChannelTitle_stripsSingleLetterAndRawTagsWhilePreservingNamesAndYears() {
        assertEquals("beIN SPORTS 3", cleanLiveChannelTitle("F: beIN SPORTS 3 RAW"))
        assertEquals("beIN SPORTS 3", cleanLiveChannelTitle("F: beIN SPORTS 3 ᴿᴬᵂ"))
        assertEquals("beIN SPORTS 3", cleanLiveChannelTitle("F: beIN SPORTS 3 [RAW]"))
        assertEquals("beIN SPORTS 3", cleanLiveChannelTitle("F: beIN SPORTS 3 (RAW)"))
        assertEquals("beIN SPORTS 3", cleanLiveChannelTitle("F: beIN SPORTS 3 HD RAW"))
        assertEquals("ITV 1 +1", cleanLiveChannelTitle("UK: ITV 1 +1"))
        assertEquals("MBC 1", cleanLiveChannelTitle("AR: MBC 1 RAW"))
        assertEquals("The Royal Variety Performance 2026", cleanEpgProgrammeTitle("F: The Royal Variety Performance 2026 RAW"))
        assertEquals("beIN SPORTS 3", cleanHudTitle("F: beIN SPORTS 3 RAW"))
        assertEquals("Raw", cleanLiveChannelTitle("Raw"))
    }

    @Test
    fun formatTechSpecs_appendsFpsWhenMissingAndDeduplicates() {
        assertEquals(
            listOf("FHD", "50 FPS"),
            formatTechSpecs(chips = emptyList(), videoRes = "FHD", fpsChip = "50 FPS"),
        )
        assertEquals(
            listOf("16:9", "4K", "60 FPS", "5.1"),
            formatTechSpecs(chips = listOf("EXO", "16:9", "4K", "60 FPS", "5.1"), videoRes = "4K", fpsChip = "60 FPS", excludeBackend = "EXO"),
        )
    }

    @Test
    fun playerHudPalette_derivesTranslucentSurfacesScrimsAndAccentFromActiveMonoTheme() {
        MonoThemeId.entries.forEach { themeId ->
            val theme = MonoPalettes.of(themeId)
            val palette = playerHudPalette(theme)
            assertEquals(theme.background, palette.scrimBase)
            assertEquals(theme.accent, palette.accent)
            assertEquals(theme.surface.red, palette.panelSurface.red, 0.001f)
            assertEquals(theme.surface.green, palette.panelSurface.green, 0.001f)
            assertEquals(theme.surface.blue, palette.panelSurface.blue, 0.001f)
            assertTrue("Panel surface must be translucent", palette.panelSurface.alpha in 0.72f..0.82f)
            assertTrue("Card surface must be translucent", palette.cardSurface.alpha in 0.70f..0.80f)
            assertTrue("Top scrim must stay soft", palette.topScrimStart.alpha in 0.60f..0.72f)
            assertTrue("Bottom scrim must stay soft", palette.bottomScrimEnd.alpha in 0.70f..0.82f)
        }
    }

    @Test
    fun playerHudPalette_keepsDarkVideoScrimAndReadableInkForLightMonoColors() {
        val light = MonoColors(
            background = Color(0xFFF6F7FA),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9ECF2),
            accent = Color(0xFF2B6CB0),
            onAccent = Color(0xFFFFFFFF),
            onBackground = Color(0xFF101318),
            onSurfaceMuted = Color(0xFF5A6270),
            scrim = Color(0x88000000),
            error = Color(0xFFD93025),
        )
        val palette = playerHudPalette(light)
        assertEquals(light.accent, palette.accent)
        assertTrue("Light theme video scrim must fall back dark", palette.scrimBase.red < 0.15f)
        assertTrue("Light theme video ink must remain bright", palette.ink.red > 0.85f)
    }

    @Test
    fun providePlayerCinemaTheme_preservesActiveMonoThemeTokensInsteadOfHardcodedBlack() {
        lateinit var resolved: MonoColors
        rule.setContent {
            MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.EMERALD) {
                ProvidePlayerCinemaTheme {
                    resolved = MonoThemeTokens.colors
                }
            }
        }
        rule.waitForIdle()
        assertEquals(MonoPalettes.EmeraldDark.background, resolved.background)
        assertEquals(MonoPalettes.EmeraldDark.accent, resolved.accent)
        assertTrue("Popup surface must stay translucent", resolved.popupSurface.alpha in 0.72f..0.82f)
    }

    @Test
    fun liveMonoTimeline_rendersProgressBarEvenWhenEpgIsAbsent() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.VIOLET) {
                    ProvidePlayerCinemaTheme {
                        LiveMonoTimeline(
                            epg = null,
                            offsetSec = null,
                            programmes = emptyList(),
                            gaps = { emptyList() },
                            onScrubLive = null,
                            seekFocus = null,
                        )
                    }
                }
            }
        }
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(1f, 0f..1f))).assertIsDisplayed()
        rule.onNodeWithText("LIVE").assertIsDisplayed()
    }

    @Test
    fun primeLiveTopHeader_cleansBeinRawTitleAndShowsStreamBadgesViaMonoTechBadge() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.EMERALD) {
                    ProvidePlayerCinemaTheme {
                        PrimeLiveTopHeader(
                            channelName = "F: beIN SPORTS 3 RAW",
                            logoUrl = null,
                            epg = null,
                            timeshiftOffsetSec = null,
                            watchingMs = null,
                            matchLine = null,
                            specs = listOf("FHD", "50 FPS"),
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("beIN SPORTS 3").assertIsDisplayed()
        rule.onNodeWithText("F: beIN SPORTS 3 RAW").assertDoesNotExist()
        rule.onNodeWithText("FHD", substring = true).assertIsDisplayed()
        rule.onNodeWithText("50 FPS", substring = true).assertIsDisplayed()
    }
}
