package tv.own.owntv.player

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        rule.onNodeWithText("Winter Is Coming").assertIsDisplayed()
        rule.onNodeWithText("Game of Thrones · Season 1 · Episode 1").assertIsDisplayed()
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
        rule.onNodeWithText("Winter Is Coming").assertIsDisplayed()
        rule.onNodeWithText("The Kingsroad").assertIsDisplayed()
        rule.onNodeWithText("Season 1").assertIsDisplayed()
        rule.onNodeWithText("The North Remembers").assertDoesNotExist()
        rule.onNodeWithText("Now playing").assertDoesNotExist()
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
        rule.onNodeWithText("Grilled").assertIsDisplayed()
        rule.onNodeWithText("Breaking Bad · Season 2 · Episode 2").assertIsDisplayed()
        rule.onNodeWithText("4K · HDR10 · 5.1", substring = true).assertIsDisplayed()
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
        rule.onNodeWithText("Klara and the Sun").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_fallsBackToInitialsOrQuestionMark() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = "sports hd", subtitle = "#7", logoUrl = null)
            }
        }
        rule.onNodeWithText("SPO", substring = true).assertIsDisplayed()
        rule.onNodeWithText("sports").assertIsDisplayed()
        rule.onNodeWithText("#7").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_nullTitle_showsQuestionMarkPlaceholder() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = null, subtitle = null, logoUrl = null)
            }
        }
        rule.onNodeWithText("?", substring = true).assertIsDisplayed()
    }

    @Test
    fun channelNumberCard_rendersDigitsAndError_withAnimationsOff() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ChannelNumberCard(digits = "108", error = "No channel")
            }
        }
        rule.onNodeWithText("108", substring = true).assertIsDisplayed()
        rule.onNodeWithText("No channel").assertIsDisplayed()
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
    fun primeLiveTopHeader_cleansProviderPrefixesOnChannelSubtitle() {
        val now = System.currentTimeMillis()
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    PrimeLiveTopHeader(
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
        rule.onNodeWithText("Evening News").assertIsDisplayed()
        rule.onNodeWithText("ITV 1 +1").assertIsDisplayed()
        rule.onNodeWithText("UK: ITV 1 +1").assertDoesNotExist()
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
        rule.onNodeWithText("BBC 4 / CBEEBIES").assertIsDisplayed()
        rule.onNodeWithText("Next: Planet Earth").assertIsDisplayed()
        rule.onNodeWithText("LIVE NEXT", ignoreCase = true).assertDoesNotExist()
    }
}
