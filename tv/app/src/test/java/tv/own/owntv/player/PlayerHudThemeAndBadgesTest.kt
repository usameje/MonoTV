package tv.own.owntv.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun formatTechSpecs_dropsAspectRatioAndNormalizesInLogicalOrder() {
        assertEquals(
            listOf("FHD", "50 FPS"),
            formatTechSpecs(chips = emptyList(), videoRes = "FHD", videoFps = 50f),
        )
        assertEquals(
            listOf("4K", "60 FPS", "5.1"),
            formatTechSpecs(chips = listOf("EXO", "16:9", "21:9", "4K", "60 FPS", "12.5 Mbps", "5.1"), videoRes = "4K", excludeBackend = "EXO"),
        )
        assertTrue(isAspectRatioBadge("21:9"))
        assertTrue(isAspectRatioBadge("16:9"))
        assertTrue(isAspectRatioBadge("4:3"))
        assertTrue(isAspectRatioBadge("2.39:1"))
        assertFalse(isAspectRatioBadge("5.1"))
    }

    @Test
    fun buildPlayerTechBadges_extractsAndOrdersExoPlayerAndMpvMetadataCleanly() {
        val exoRows = listOf(
            StreamInfoRow(StreamInfoLabel.VIDEO, StreamInfoValue.Video(codec = "HEVC", width = 3840, height = 2160, fps = 23.976)),
            StreamInfoRow(StreamInfoLabel.HDR, StreamInfoValue.Hdr(StreamHdrMode.HDR10_PQ)),
            StreamInfoRow(StreamInfoLabel.AUDIO, StreamInfoValue.Audio(codec = "EAC3-JOC", channelCount = 8)),
        )
        assertEquals(
            listOf("4K", "HDR10", "24 FPS", "7.1"),
            buildPlayerTechBadges(streamInfo = exoRows, chips = listOf("21:9", "4K", "24 FPS"), excludeBackend = "EXO"),
        )

        val mpvRows = listOf(
            StreamInfoRow(StreamInfoLabel.VIDEO, StreamInfoValue.Video(codec = "h264 (H.264 / AVC)", width = 1920, height = 1080, fps = 50.0)),
            StreamInfoRow(StreamInfoLabel.HDR, StreamInfoValue.Hdr(StreamHdrMode.SDR)),
            StreamInfoRow(StreamInfoLabel.AUDIO, StreamInfoValue.Audio(codec = "DTS", channelCount = 6)),
        )
        assertEquals(
            listOf("FHD", "50 FPS", "5.1"),
            buildPlayerTechBadges(streamInfo = mpvRows, chips = listOf("16:9", "FHD", "50 FPS"), excludeBackend = "MPV"),
        )

        val dvRows = listOf(
            StreamInfoRow(StreamInfoLabel.VIDEO, StreamInfoValue.Video(codec = "DOLBY-VISION", width = 3840, height = 2160, fps = 24.0)),
            StreamInfoRow(StreamInfoLabel.AUDIO, StreamInfoValue.Audio(codec = "TRUEHD", channelCount = 8)),
        )
        assertEquals(
            listOf("4K", "DV", "24 FPS", "7.1"),
            buildPlayerTechBadges(streamInfo = dvRows),
        )
    }

    @Test
    fun buildPlayerTechBadges_keepsOnlyStandardFrameRatesAndOmitsCodecsAndSmallQualities() {
        assertEquals(
            emptyList<String>(),
            buildPlayerTechBadges(videoFps = 28f, chips = listOf("28 FPS")),
        )
        assertEquals(
            listOf("24 FPS"),
            buildPlayerTechBadges(videoFps = 23.976f),
        )
        assertEquals(
            listOf("FHD"),
            buildPlayerTechBadges(
                streamInfo = listOf(
                    StreamInfoRow(StreamInfoLabel.VIDEO, StreamInfoValue.Video(codec = "H.264", width = 1920, height = 1080)),
                    StreamInfoRow(StreamInfoLabel.AUDIO, StreamInfoValue.Audio(codec = "AAC", channelCount = 2)),
                ),
                chips = listOf("H.264", "AAC"),
            ),
        )
        val hevcRows = listOf(
            StreamInfoRow(StreamInfoLabel.VIDEO, StreamInfoValue.Video(codec = "HEVC", width = 3840, height = 2160, fps = 24.0)),
            StreamInfoRow(StreamInfoLabel.HDR, StreamInfoValue.Hdr(StreamHdrMode.HDR10_PQ)),
            StreamInfoRow(StreamInfoLabel.AUDIO, StreamInfoValue.Audio(codec = "EAC3", channelCount = 6)),
        )
        assertEquals(
            listOf("4K", "HDR10", "24 FPS", "5.1"),
            buildPlayerTechBadges(streamInfo = hevcRows),
        )
        val sdRows = listOf(
            StreamInfoRow(StreamInfoLabel.VIDEO, StreamInfoValue.Video(codec = "H.264", width = 1024, height = 576)),
        )
        assertEquals(
            emptyList<String>(),
            buildPlayerTechBadges(streamInfo = sdRows, chips = listOf("FHD", "1080p", "SD"), videoRes = "FHD"),
        )
    }

    @Test
    fun playerHudPalette_derivesCalibratedGradientsAndLighterContrastSafeHudControlSurface() {
        MonoThemeId.entries.forEach { themeId ->
            val theme = MonoPalettes.of(themeId)
            val palette = playerHudPalette(theme)
            assertEquals(theme.background, palette.scrimBase)
            assertEquals(theme.accent, palette.accent)
            assertTrue(
                "hudControlSurface must be measurably lighter than scrimBase (${themeId.name})",
                palette.hudControlSurface.luminance() > palette.scrimBase.luminance() + 0.04f,
            )
            assertTrue(
                "hudControlSurface must be lighter than base surface (${themeId.name})",
                palette.hudControlSurface.luminance() > theme.surface.luminance(),
            )
            assertTrue("hudControlSurface alpha must be in 0.72..0.82", palette.hudControlSurface.alpha in 0.72f..0.82f)
            assertTrue(
                "hudControlSurfaceActive must stay stronger than resting hudControlSurface",
                palette.hudControlSurfaceActive.alpha > palette.hudControlSurface.alpha,
            )
            val contrast = wcagContrastRatio(palette.ink, palette.hudControlSurface.copy(alpha = 1f))
            assertTrue("White ink on hudControlSurface must preserve >= 4.5:1 contrast (${themeId.name}: $contrast)", contrast >= 4.5f)
            assertEquals(0.72f, palette.topScrimStart.alpha, 0.005f)
            assertEquals(0.38f, palette.topScrimMid.alpha, 0.005f)
            assertEquals(0.12f, palette.topScrimTail.alpha, 0.005f)
            assertEquals(0.18f, palette.bottomScrimTail.alpha, 0.005f)
            assertEquals(0.45f, palette.bottomScrimMid.alpha, 0.005f)
            assertEquals(0.68f, palette.bottomScrimEnd.alpha, 0.005f)
            assertEquals(0.22f, palette.shelfScrimTail.alpha, 0.005f)
            assertEquals(0.50f, palette.shelfScrimMid.alpha, 0.005f)
            assertEquals(0.72f, palette.shelfScrimEnd.alpha, 0.005f)

            val subStyleColors = subtitleStyleOverlayMonoColors(theme)
            assertTrue("Subtitle style scrim must stay light", subStyleColors.scrim.alpha <= 0.28f)
            assertEquals(Color.Transparent, subStyleColors.popupBorder)
            assertEquals(palette.panelSurface, subStyleColors.popupSurface)
            assertEquals(palette.onFocus, subStyleColors.onFocusMuted)
        }
    }

    private fun wcagContrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05f) / (lo + 0.05f)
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
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0f, 0f..1f))).assertIsDisplayed()
        rule.onNodeWithMonoText("LIVE").assertIsDisplayed()
    }

    @Test
    fun liveBottomMetadataBlock_cleansBeinRawTitleAndShowsRedLiveBadgeAndTechBadges() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.EMERALD) {
                    ProvidePlayerCinemaTheme {
                        LiveBottomMetadataBlock(
                            channelName = "F: beIN SPORTS 3 RAW",
                            logoUrl = null,
                            epg = null,
                            timeshiftOffsetSec = null,
                            watchingMs = null,
                            matchLine = null,
                            specs = listOf("1080p", "HEVC", "50 FPS"),
                        )
                    }
                }
            }
        }
        rule.onNodeWithMonoText("beIN SPORTS 3").assertIsDisplayed()
        rule.onNodeWithMonoText("F: beIN SPORTS 3 RAW").assertDoesNotExist()
        rule.onNodeWithMonoText("LIVE", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("ON NOW", ignoreCase = true).assertDoesNotExist()
        rule.onNodeWithMonoText("1080p", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("HEVC", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("50 FPS", substring = true).assertIsDisplayed()
    }

    @Test
    fun shouldShowLiveZapPeek_gatesBottomOnlyZapPeekCleanly() {
        assertTrue(shouldShowLiveZapPeek(isLive = true, showFlash = true, hasTuned = false, controlsVisible = false, menuOrShelfOpen = false, hasError = false, hasLiveFailure = false))
        assertTrue(shouldShowLiveZapPeek(isLive = true, showFlash = false, hasTuned = true, controlsVisible = false, menuOrShelfOpen = false, hasError = false, hasLiveFailure = false))
        assertFalse(shouldShowLiveZapPeek(isLive = false, showFlash = true, hasTuned = false, controlsVisible = false, menuOrShelfOpen = false, hasError = false, hasLiveFailure = false))
        assertFalse(shouldShowLiveZapPeek(isLive = true, showFlash = true, hasTuned = false, controlsVisible = true, menuOrShelfOpen = false, hasError = false, hasLiveFailure = false))
        assertFalse(shouldShowLiveZapPeek(isLive = true, showFlash = true, hasTuned = false, controlsVisible = false, menuOrShelfOpen = true, hasError = false, hasLiveFailure = false))
        assertFalse(shouldShowLiveZapPeek(isLive = true, showFlash = true, hasTuned = false, controlsVisible = false, menuOrShelfOpen = false, hasError = true, hasLiveFailure = false))
        assertFalse(shouldShowLiveZapPeek(isLive = true, showFlash = true, hasTuned = false, controlsVisible = false, menuOrShelfOpen = false, hasError = false, hasLiveFailure = true))
    }

    @Test
    fun hudLiveZapBottomPeekLayer_rendersBottomMetadataAndTimelineOnlyWithoutTopHeaderOrActions() {
        val fakePlayer = FakeHudEngine(isLiveContent = true, title = "F: beIN SPORTS 1 RAW")
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.VIOLET) {
                    ProvidePlayerCinemaTheme {
                        Box(Modifier.fillMaxSize()) {
                            HudLiveZapBottomPeekLayer(
                                player = fakePlayer,
                                zapInfo = DirectTuneChannelInfo(number = 1, name = "F: beIN SPORTS 1 RAW", logoUrl = null),
                                specs = listOf("1080p", "HEVC", "50 FPS"),
                                timeshiftOffsetSec = null,
                                watchingWallMs = null,
                                liveNowNextFlow = null,
                                archiveNowNextFlow = null,
                                matchLine = null,
                            )
                        }
                    }
                }
            }
        }
        val channelBounds = rule.onNodeWithMonoText("beIN SPORTS 1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val barBounds = rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0f, 0f..1f)))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Zap peek channel metadata must sit at bottom of frame", channelBounds.top > 300.dp)
        assertTrue("Zap peek progress bar must sit directly below metadata", barBounds.top >= channelBounds.bottom)
        rule.onNodeWithMonoText("LIVE", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("HEVC", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Subtitles").assertDoesNotExist()
        rule.onNodeWithContentDescription("Audio").assertDoesNotExist()
        rule.onNodeWithMonoText("On now").assertDoesNotExist()
    }

    @Test
    fun audioBottomBar_omitsVolumeAndKeepsLanguagesAndAudioSync() {
        val fakePlayer = FakeHudEngine(
            isLiveContent = false,
            title = "Dune",
            audioTracksList = listOf(TrackOption(id = 1, label = "English", lang = "en", selected = true)),
            audioDelaySupported = true,
        )
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.VIOLET) {
                    ProvidePlayerCinemaTheme {
                        AudioBottomBar(
                            player = fakePlayer,
                            audioDelayMs = 0,
                            tunneled = false,
                            onOpenTimingSync = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }
        rule.onNodeWithMonoText("Audio languages").assertIsDisplayed()
        rule.onNodeWithMonoText("Audio sync").assertIsDisplayed()
        rule.onNodeWithMonoText("Volume").assertDoesNotExist()
    }

    @Test
    fun vodSeekTimestampPill_rendersWesternDigitsCleanly() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.VIOLET) {
                    ProvidePlayerCinemaTheme {
                        VodSeekTimestampPill(timestamp = "34:55")
                    }
                }
            }
        }
        rule.onNodeWithMonoText("34:55", substring = true).assertIsDisplayed()
    }
}

private class FakeHudEngine(
    override val isLiveContent: Boolean,
    title: String,
    private val audioTracksList: List<TrackOption> = emptyList(),
    private val audioDelaySupported: Boolean = false,
) : PlaybackEngine {
    override val isPlaying: StateFlow<Boolean> = MutableStateFlow(true)
    override val buffering: StateFlow<Boolean> = MutableStateFlow(false)
    override val error: StateFlow<PlaybackFailure?> = MutableStateFlow(null)
    override val currentMeta: StateFlow<MediaMeta> = MutableStateFlow(MediaMeta(title = title))
    override val videoRes: StateFlow<String?> = MutableStateFlow(null)
    override val volume: StateFlow<Int> = MutableStateFlow(100)
    override val zoomMode: StateFlow<ZoomMode> = MutableStateFlow(ZoomMode.FIT)
    override val audioCount: StateFlow<Int> = MutableStateFlow(audioTracksList.size)
    override val subCount: StateFlow<Int> = MutableStateFlow(0)
    override fun togglePlayPause() {}
    override fun retry() {}
    override fun setZoomMode(mode: ZoomMode) {}
    override fun adjustVolume(delta: Int) {}
    override fun toggleMute() {}
    override fun audioTracks(): List<TrackOption> = audioTracksList
    override fun textTracks(): List<TrackOption> = emptyList()
    override fun selectAudio(id: Int) {}
    override fun selectSubtitle(id: Int) {}
    override fun disableSubtitles() {}
    override fun audioDelayAvailable(): Boolean = audioDelaySupported
}
