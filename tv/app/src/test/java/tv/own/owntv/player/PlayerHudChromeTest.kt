package tv.own.owntv.player

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.features.shell.components.ZapGuideLines
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerHudChromeTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun volumeIcon_mapsBoundaries() {
        assertEquals(OwnTVIcon.VOLUME_MUTE, volumeIcon(0))
        assertEquals(OwnTVIcon.VOLUME_LOW, volumeIcon(-1))
        assertEquals(OwnTVIcon.VOLUME_LOW, volumeIcon(1))
        assertEquals(OwnTVIcon.VOLUME_LOW, volumeIcon(49))
        assertEquals(OwnTVIcon.VOLUME_HIGH, volumeIcon(50))
        assertEquals(OwnTVIcon.VOLUME_HIGH, volumeIcon(100))
        assertEquals(OwnTVIcon.VOLUME_HIGH, volumeIcon(150))
    }

    @Test
    fun controls_areNotDrawnBehindAnOpenList() {
        assertTrue(hudControlsShown(controlsVisible = true, hasError = false, inert = false))
        assertFalse(hudControlsShown(controlsVisible = true, hasError = false, inert = true))
        assertFalse(hudControlsShown(controlsVisible = true, hasError = true, inert = false))
        assertFalse(hudControlsShown(controlsVisible = false, hasError = false, inert = false))
    }

    @Test
    fun cleanHudTitle_stripsProviderPrefixesAndPreservesLegitimateTitles() {
        assertEquals("Klara and the Sun", cleanHudTitle("TOP: Klara and the Sun"))
        assertEquals("Breaking Bad", cleanHudTitle("4K-AR: Breaking Bad"))
        assertEquals("Dune", cleanHudTitle("4K: Dune"))
        assertEquals("Arrival", cleanHudTitle("UHD: Arrival"))
        assertEquals("The Matrix", cleanHudTitle("FHD: The Matrix"))
        assertEquals("الكثيب", cleanHudTitle("AR: الكثيب"))
        assertEquals("ITV 1 +1", cleanHudTitle("UK: ITV 1 +1"))
        assertEquals("BBC 4 / CBEEBIES", cleanHudTitle("UK: BBC 4 / CBEEBIES RAW"))
        assertEquals("MBC 1", cleanHudTitle("AR: MBC 1 RAW"))
        assertEquals("beIN SPORTS 3", cleanHudTitle("F: beIN SPORTS 3 RAW"))
        assertEquals("beIN SPORTS 3", cleanLiveChannelTitle("F: beIN SPORTS 3 RAW"))
        assertEquals("Raw", cleanHudTitle("Raw"))
        assertEquals("Mission: Impossible", cleanHudTitle("Mission: Impossible"))
        assertEquals("2001: A Space Odyssey", cleanHudTitle("2001: A Space Odyssey"))
        assertEquals("TRON: LEGACY", cleanHudTitle("TRON: LEGACY"))
        assertEquals(
            listOf("4K", "HDR10", "5.1"),
            formatTechSpecs(listOf("MPV", "4K", "HDR10", "4K", "5.1"), "4K", excludeBackend = "MPV"),
        )
    }

    @Test
    fun cleanEpisodeDisplayTitle_stripsRedundantSeriesAndEpisodePrefixesWithSafeFallback() {
        assertEquals(
            "Winter Is Coming",
            cleanEpisodeDisplayTitle("Game of Thrones - S01E01 - Winter Is Coming", "Game of Thrones", 1, 1),
        )
        assertEquals(
            "Back in the Saddle",
            cleanEpisodeDisplayTitle("Tulsa King - S02E01 - Back in the Saddle", "Tulsa King", 2, 1),
        )
        assertEquals(
            "The Kingsroad",
            cleanEpisodeDisplayTitle("TOP: Game of Thrones - S01E02 - The Kingsroad", "TOP: Game of Thrones", 1, 2),
        )
        assertEquals(
            "Baelor",
            cleanEpisodeDisplayTitle("Game of Thrones - 1x09 - Baelor", "Game of Thrones", 1, 9),
        )
        assertEquals(
            "Fire and Blood",
            cleanEpisodeDisplayTitle("S01E10 - Fire and Blood", "Game of Thrones", 1, 10),
        )
        assertEquals(
            "The Wolf and the Lion",
            cleanEpisodeDisplayTitle("E05 - The Wolf and the Lion", "Game of Thrones", 1, 5),
        )
        // Safe fallback when raw title contains only episode code (no real title remains).
        assertEquals(
            "S01E01",
            cleanEpisodeDisplayTitle("S01E01", "Game of Thrones", 1, 1),
        )
        assertEquals(
            "Game of Thrones",
            cleanEpisodeDisplayTitle("Game of Thrones - S01E01", "Game of Thrones", 1, 1),
        )
        // Must NOT chop legitimate episode title starting with the series name as a word prefix.
        assertEquals(
            "Darkness Falls",
            cleanEpisodeDisplayTitle("Darkness Falls", "Dark", 1, 1),
        )
        // Arabic episode titles with and without redundant prefix.
        assertEquals(
            "الشتاء قادم",
            cleanEpisodeDisplayTitle("لعبة العروش - S01E01 - الشتاء قادم", "لعبة العروش", 1, 1),
        )
        assertEquals(
            "الشتاء قادم",
            cleanEpisodeDisplayTitle("الشتاء قادم", "لعبة العروش", 1, 1),
        )
    }

    @Test
    fun primeVodTopHeader_stripsRedundantSeriesPrefixFromEpisodeLine() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ProvidePlayerCinemaTheme {
                    PrimeVodTopHeader(
                        meta = MediaMeta(
                            title = "Game of Thrones - S01E01 - Winter Is Coming",
                            subtitle = "Game of Thrones",
                            seasonNumber = 1,
                            episodeNumber = 1,
                        ),
                        specs = listOf("4K", "HDR10"),
                        watchingMs = null,
                    )
                }
            }
        }
        rule.onNodeWithMonoText("Winter Is Coming").assertIsDisplayed()
        rule.onNodeWithMonoText("Game of Thrones · Season 1 · Episode 1").assertIsDisplayed()
    }

    @Test
    fun expandedEpisodesShelf_filtersActiveSeasonAndRendersCleanTitlesWithoutOverlayPills() {
        val episodes = listOf(
            HudEpisodeItem(
                id = 1L,
                seasonNumber = 1,
                episodeNumber = 1,
                title = cleanEpisodeDisplayTitle("Game of Thrones - S01E01 - Winter Is Coming", "Game of Thrones", 1, 1),
                artworkUrl = null,
                progressFraction = 0.4f,
                playing = true,
            ),
            HudEpisodeItem(
                id = 2L,
                seasonNumber = 1,
                episodeNumber = 2,
                title = cleanEpisodeDisplayTitle("Game of Thrones - S01E02 - The Kingsroad", "Game of Thrones", 1, 2),
                artworkUrl = null,
                progressFraction = null,
                playing = false,
            ),
            HudEpisodeItem(
                id = 3L,
                seasonNumber = 2,
                episodeNumber = 1,
                title = cleanEpisodeDisplayTitle("Game of Thrones - S02E01 - The North Remembers", "Game of Thrones", 2, 1),
                artworkUrl = null,
                progressFraction = null,
                playing = false,
            ),
        )
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ProvidePlayerCinemaTheme {
                    HudExpandedShelfOverlay(
                        shelf = HudShelf.VOD_EPISODES,
                        episodes = episodes,
                        liveChannels = emptyList(),
                        onPickEpisode = {},
                        onPickChannel = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.onNodeWithMonoText("Winter Is Coming").assertIsDisplayed()
        rule.onNodeWithMonoText("The Kingsroad").assertIsDisplayed()
        rule.onNodeWithMonoText("Season 1").assertIsDisplayed()
        rule.onNodeWithMonoText("The North Remembers").assertDoesNotExist()
        rule.onNodeWithMonoText("Now playing").assertDoesNotExist()
    }

    @Test
    fun primeVodTopHeader_rendersCleanedTitleAndPlainSpecs() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ProvidePlayerCinemaTheme {
                    PrimeVodTopHeader(
                        meta = MediaMeta(title = "TOP: Grilled", subtitle = "Breaking Bad", seasonNumber = 2, episodeNumber = 2),
                        specs = listOf("4K", "HDR10", "5.1"),
                        watchingMs = null,
                    )
                }
            }
        }
        rule.onNodeWithMonoText("Grilled").assertIsDisplayed()
        rule.onNodeWithMonoText("Breaking Bad · Season 2 · Episode 2").assertIsDisplayed()
        rule.onNodeWithMonoText("4K", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("HDR10", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("5.1", substring = true).assertIsDisplayed()
    }

    @Test
    fun minimalQuietHeader_rendersSingleLineTitleWithoutClock() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ProvidePlayerCinemaTheme {
                    MinimalQuietHeader(
                        isLive = false,
                        meta = MediaMeta(title = "TOP: Klara and the Sun"),
                        channelName = "",
                        logoUrl = null,
                        epg = null,
                    )
                }
            }
        }
        rule.onNodeWithMonoText("Klara and the Sun").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_fallsBackToInitialsOrQuestionMark() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = "sports hd", subtitle = "#7", logoUrl = null)
            }
        }
        rule.onNodeWithMonoText("SPO", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("sports").assertIsDisplayed()
        rule.onNodeWithMonoText("#7").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_nullTitle_showsQuestionMarkPlaceholder() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = null, subtitle = null, logoUrl = null)
            }
        }
        rule.onNodeWithMonoText("?", substring = true).assertIsDisplayed()
    }

    @Test
    fun channelNumberCard_rendersDigitsAndError_withAnimationsOff() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ChannelNumberCard(digits = "108", error = "No channel")
            }
        }
        rule.onNodeWithMonoText("108", substring = true).assertIsDisplayed()
        rule.onNodeWithMonoText("No channel").assertIsDisplayed()
    }

    @Test
    fun cinemaSpinnerAndLivePulseDot_composeSafelyWithAnimationsOff() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    CinemaLoadingSpinner()
                    LivePulseDot()
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun liveBottomMetadataBlock_cleansProviderPrefixesOnChannelAndProgramme() {
        val now = System.currentTimeMillis()
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    LiveBottomMetadataBlock(
                        channelName = "UK: ITV 1 +1",
                        logoUrl = null,
                        epg = EpgNowNext(
                            now = XtEpgEntry(title = "Evening News", description = null, startMs = now - 600_000L, stopMs = now + 1_200_000L),
                            next = null,
                        ),
                        timeshiftOffsetSec = null,
                        watchingMs = null,
                        matchLine = null,
                    )
                }
            }
        }
        rule.onNodeWithMonoText("Evening News").assertIsDisplayed()
        rule.onNodeWithMonoText("ITV 1 +1").assertIsDisplayed()
        rule.onNodeWithMonoText("UK: ITV 1 +1").assertDoesNotExist()
    }

    @Test
    fun zapGuideLines_rendersNextOnlyWithoutLiveNextCollision() {
        val now = System.currentTimeMillis()
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    ChannelOsdCard(
                        title = "UK: BBC 4 / CBEEBIES RAW",
                        subtitle = null,
                        logoUrl = null,
                        guide = {
                            ZapGuideLines(
                                EpgNowNext(
                                    now = null,
                                    next = XtEpgEntry(title = "UK: Planet Earth RAW", description = null, startMs = now + 600_000L, stopMs = now + 3_600_000L),
                                ),
                            )
                        },
                    )
                }
            }
        }
        rule.onNodeWithMonoText("BBC 4 / CBEEBIES").assertIsDisplayed()
        rule.onNodeWithMonoText("Next: Planet Earth").assertIsDisplayed()
        rule.onNodeWithMonoText("LIVE NEXT", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun vodActionRow_staysLeftToRightInArabicWhileTheShelfCueFollowsTheLanguage() {
        val playFocus = FocusRequester()
        lateinit var input: InputModeManager
        var pauseLabel = ""
        var nextLabel = ""
        var subsLabel = ""
        var audioLabel = ""
        var moreLabel = ""
        var episodesLabel = ""

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ProvidePlayerCinemaTheme {
                        input = LocalInputModeManager.current
                        pauseLabel = stringResource(R.string.player_pause)
                        nextLabel = stringResource(R.string.content_action_next_episode)
                        subsLabel = stringResource(R.string.player_tool_subtitles)
                        audioLabel = stringResource(R.string.player_tool_audio)
                        moreLabel = stringResource(R.string.common_nav_more)
                        episodesLabel = stringResource(R.string.content_episodes)
                        Column(Modifier.fillMaxWidth()) {
                            PlayerLtr {
                                VodActionRow(
                                    isPlaying = true,
                                    playFocus = playFocus,
                                    hasNextEpisode = true,
                                    onTogglePlay = {},
                                    onNextOrRestart = {},
                                    onSubtitles = {},
                                    onAudio = {},
                                    onMore = {},
                                    onOpenShelf = {},
                                )
                            }
                            HudShelfAffordanceCue(isLive = false, onClick = {})
                        }
                    }
                }
            }
        }
        rule.runOnIdle {
            assertTrue(input.requestInputMode(InputMode.Keyboard))
            assertTrue(playFocus.requestFocus())
        }
        rule.waitForIdle()

        val pauseBounds = rule.onNodeWithContentDescription(pauseLabel).getUnclippedBoundsInRoot()
        val nextBounds = rule.onNodeWithContentDescription(nextLabel).getUnclippedBoundsInRoot()
        val subsBounds = rule.onNodeWithContentDescription(subsLabel).getUnclippedBoundsInRoot()
        val audioBounds = rule.onNodeWithContentDescription(audioLabel).getUnclippedBoundsInRoot()
        val moreBounds = rule.onNodeWithContentDescription(moreLabel).getUnclippedBoundsInRoot()
        val captionBounds = rule.onNodeWithMonoText(pauseLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val cueBounds = rule.onNodeWithMonoText(episodesLabel).assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Play/Pause must be physical left of Next in RTL", pauseBounds.left < nextBounds.left)
        assertTrue("Next must be physical left of Subtitles in RTL", nextBounds.left < subsBounds.left)
        assertTrue("Subtitles must be physical left of Audio in RTL", subsBounds.left < audioBounds.left)
        assertTrue("Audio must be physical left of More in RTL", audioBounds.left < moreBounds.left)
        assertTrue("Focused caption must be anchored on physical right in RTL", captionBounds.left > moreBounds.right)
        assertTrue("Focused caption must sit near physical right edge", captionBounds.right > 700.dp)
        assertTrue("Play/Pause must sit near physical left edge", pauseBounds.left < 100.dp)
        assertTrue("Episodes shelf cue must stand at the right in Arabic", cueBounds.right > 760.dp)

        // D-pad Right moves physically left-to-right across the LTR action bar even in Arabic RTL.
        rule.onNodeWithContentDescription(pauseLabel).assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(nextLabel).assertIsFocused()
        rule.onNodeWithMonoText(nextLabel).assertIsDisplayed()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(subsLabel).assertIsFocused()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(audioLabel).assertIsFocused()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(moreLabel).assertIsFocused()

        // D-pad Left moves physically right-to-left back toward Play/Pause.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(audioLabel).assertIsFocused()

        repeat(3) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
            rule.waitForIdle()
        }
        rule.onNodeWithContentDescription(pauseLabel).assertIsFocused()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun liveActionRow_staysLeftToRightInArabicWhileTheShelfCueFollowsTheLanguage() {
        val playFocus = FocusRequester()
        lateinit var input: InputModeManager
        var pauseLabel = ""
        var subsLabel = ""
        var audioLabel = ""
        var guideLabel = ""
        var recordLabel = ""
        var moreLabel = ""
        var onNowLabel = ""

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ProvidePlayerCinemaTheme {
                        input = LocalInputModeManager.current
                        pauseLabel = stringResource(R.string.player_pause)
                        subsLabel = stringResource(R.string.player_tool_subtitles)
                        audioLabel = stringResource(R.string.player_tool_audio)
                        guideLabel = stringResource(R.string.settings_seg_guide)
                        recordLabel = stringResource(R.string.recording_record)
                        moreLabel = stringResource(R.string.common_nav_more)
                        onNowLabel = stringResource(R.string.home_row_on_now)
                        Column(Modifier.fillMaxWidth()) {
                            PlayerLtr {
                                LiveActionRow(
                                    isPlaying = true,
                                    showPlayPause = true,
                                    playFocus = playFocus,
                                    behindLive = false,
                                    onTogglePlay = {},
                                    onGoToLive = null,
                                    onSubtitles = {},
                                    onAudio = {},
                                    onGuideOrArchive = {},
                                    archiveLabel = false,
                                    onRecordThis = {},
                                    recordingThis = false,
                                    onMore = {},
                                    onOpenShelf = {},
                                )
                            }
                            HudShelfAffordanceCue(isLive = true, onClick = {})
                        }
                    }
                }
            }
        }
        rule.runOnIdle {
            assertTrue(input.requestInputMode(InputMode.Keyboard))
            assertTrue(playFocus.requestFocus())
        }
        rule.waitForIdle()

        val pauseBounds = rule.onNodeWithContentDescription(pauseLabel).getUnclippedBoundsInRoot()
        val subsBounds = rule.onNodeWithContentDescription(subsLabel).getUnclippedBoundsInRoot()
        val audioBounds = rule.onNodeWithContentDescription(audioLabel).getUnclippedBoundsInRoot()
        val guideBounds = rule.onNodeWithContentDescription(guideLabel).getUnclippedBoundsInRoot()
        val recordBounds = rule.onNodeWithContentDescription(recordLabel).getUnclippedBoundsInRoot()
        val moreBounds = rule.onNodeWithContentDescription(moreLabel).getUnclippedBoundsInRoot()
        val captionBounds = rule.onNodeWithMonoText(pauseLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val cueBounds = rule.onNodeWithMonoText(onNowLabel).assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(pauseBounds.left < subsBounds.left)
        assertTrue(subsBounds.left < audioBounds.left)
        assertTrue(audioBounds.left < guideBounds.left)
        assertTrue(guideBounds.left < recordBounds.left)
        assertTrue(recordBounds.left < moreBounds.left)
        assertTrue(captionBounds.left > moreBounds.right)
        assertTrue("On now shelf cue must stand at the right in Arabic", cueBounds.right > 760.dp)

        rule.onNodeWithContentDescription(pauseLabel).assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(subsLabel).assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription(pauseLabel).assertIsFocused()
    }
}
