package tv.own.owntv.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.features.live.LiveNowPlaying
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerLiveEpgShelfTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun liveEpgShelf_switchesBetweenOnNowInfoAndScheduleTabsAndClosesOnUp() {
        val now = System.currentTimeMillis()
        var closed = false
        var pickedCatchupId: Long? = null
        lateinit var input: InputModeManager

        val channels = listOf(
            HudLiveChannelItem(
                id = 1L,
                name = "UK: ITV 1 +1",
                logoUrl = null,
                programmeTitle = "The Royal Variety Performance 2026",
                progressFraction = 0.45f,
                playing = true,
            ),
            HudLiveChannelItem(
                id = 2L,
                name = "UK: BBC 4 / CBEEBIES RAW",
                logoUrl = null,
                programmeTitle = "This is BBC Four",
                progressFraction = 0.25f,
                playing = false,
            ),
            HudLiveChannelItem(
                id = 3L,
                name = "Channel 4",
                logoUrl = null,
                programmeTitle = null,
                progressFraction = null,
                playing = false,
            ),
        )
        val epgData = HudLiveEpgShelfData(
            channelName = "UK: ITV 1 +1",
            channelLogoUrl = null,
            nowNext = EpgNowNext(
                now = XtEpgEntry(
                    title = "The Royal Variety Performance 2026",
                    description = "An evening of comedy, music and theatre from the Royal Albert Hall.",
                    startMs = now - 20 * 60_000L,
                    stopMs = now + 40 * 60_000L,
                ),
                next = XtEpgEntry(
                    title = "ITV News at Ten",
                    description = "National and international news.",
                    startMs = now + 40 * 60_000L,
                    stopMs = now + 70 * 60_000L,
                ),
            ),
            schedule = listOf(
                HudScheduleItem(
                    id = 101L,
                    title = "Coronation Street",
                    description = "Past episode on catch-up.",
                    startMs = now - 80 * 60_000L,
                    stopMs = now - 20 * 60_000L,
                    canCatchup = true,
                ),
                HudScheduleItem(
                    id = 102L,
                    title = "The Royal Variety Performance 2026",
                    description = "Live broadcast.",
                    startMs = now - 20 * 60_000L,
                    stopMs = now + 40 * 60_000L,
                    canCatchup = false,
                ),
                HudScheduleItem(
                    id = 103L,
                    title = "ITV News at Ten",
                    description = "National and international news.",
                    startMs = now + 40 * 60_000L,
                    stopMs = now + 70 * 60_000L,
                    canCatchup = false,
                ),
            ),
            onPickScheduleCatchup = { pickedCatchupId = it },
        )

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    HudExpandedShelfOverlay(
                        shelf = HudShelf.LIVE_ON_NOW,
                        episodes = emptyList(),
                        liveChannels = channels,
                        liveEpgShelf = epgData,
                        onPickEpisode = {},
                        onPickChannel = {},
                        onClose = { closed = true },
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        // Default On now tab renders all 3 tab pills and cleaned channel names + EPG titles.
        rule.onNodeWithMonoText("On now").assertIsDisplayed()
        rule.onNodeWithMonoText("Info").assertIsDisplayed()
        rule.onNodeWithMonoText("Schedule").assertIsDisplayed()
        rule.onNodeWithMonoText("ITV 1 +1").assertIsDisplayed()
        rule.onNodeWithMonoText("The Royal Variety Performance 2026").assertIsDisplayed()
        rule.onNodeWithMonoText("BBC 4 / CBEEBIES").assertIsDisplayed()
        rule.onNodeWithMonoText("This is BBC Four").assertIsDisplayed()

        // Press Up from On now card -> focuses On now tab pill; Right -> switches to Info tab.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()

        rule.onNodeWithMonoText("An evening of comedy, music and theatre from the Royal Albert Hall.").assertIsDisplayed()
        rule.onNodeWithMonoText("ITV News at Ten").assertIsDisplayed()
        rule.onNodeWithMonoText("National and international news.").assertIsDisplayed()

        // Right again -> switches to Schedule tab with catch-up, live, and upcoming slots.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()

        rule.onNodeWithMonoText("Coronation Street").assertIsDisplayed()
        rule.onNodeWithMonoText("Catch-up").assertIsDisplayed()
        rule.onNodeWithMonoText("Coronation Street").performClick()
        rule.waitForIdle()
        assertEquals(101L, pickedCatchupId)
        assertTrue(closed)
    }

    @Test
    fun liveEpgShelf_pressingUpOnTabRowClosesShelf() {
        var closed = false
        lateinit var input: InputModeManager

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    LiveEpgExpandedShelf(
                        liveChannels = emptyList(),
                        epgData = HudLiveEpgShelfData(
                            channelName = "UK: ITV 1 +1",
                            channelLogoUrl = null,
                            nowNext = null,
                        ),
                        onPickChannel = {},
                        onClose = { closed = true },
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        rule.onNodeWithMonoText("No guide.").assertIsDisplayed()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        assertTrue(closed)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun liveNowPlaying_anEndedProgrammeIsNotKnownAnyMore() = runTest {
        val board = LiveNowPlaying(TestScope(StandardTestDispatcher(testScheduler))) { emptyMap() }
        assertTrue(board.shouldAsk(10L, nowMs = 1_500L))
        board.put(10L, XtEpgEntry("News", null, 1_000L, 2_000L))
        assertFalse(board.shouldAsk(10L, nowMs = 1_500L))
        assertTrue(board.shouldAsk(10L, nowMs = 2_500L))
    }

    @Test
    fun liveNowPlaying_aChannelWithoutAGuideIsNotAskedAboutEveryMinute() = runTest {
        val board = LiveNowPlaying(TestScope(StandardTestDispatcher(testScheduler))) { emptyMap() }
        board.foundNothing(10L, nowMs = 0L)
        assertFalse(board.shouldAsk(10L, nowMs = 60_000L))
        assertTrue(board.shouldAsk(10L, nowMs = 5 * 60_000L))
    }

    @Test
    fun liveNowPlaying_putPreservesShortEpgAcrossSubsequentRefresh() = runTest {
        val now = System.currentTimeMillis()
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val ch1 = ChannelEntity(id = 10L, sourceId = 1L, name = "UK: ITV 1 +1", streamUrl = "http://example/1")
        val ch2 = ChannelEntity(id = 20L, sourceId = 1L, name = "UK: BBC 4 RAW", streamUrl = "http://example/2")
        val board = LiveNowPlaying(scope) { emptyMap() }
        val job = scope.backgroundScope.launch { board.programmes.collect {} }

        // Initial batch lookup returns nothing (short-EPG channels not in bulk DB -> cached as null).
        board.ensure(listOf(ch1, ch2))
        scope.advanceUntilIdle()
        assertTrue(board.programmes.value.isEmpty())

        // Short-EPG / nowNext resolves ITV 1 +1 and BBC 4 and writes via put().
        val itvProg = XtEpgEntry("The Royal Variety Performance 2026", null, now - 600_000L, now + 1_200_000L)
        val bbcProg = XtEpgEntry("This is BBC Four", null, now - 300_000L, now + 900_000L)
        board.put(ch1.id, itvProg)
        board.put(ch2.id, bbcProg)
        scope.advanceUntilIdle()
        assertEquals("The Royal Variety Performance 2026", board.programmes.value[ch1.id]?.title)
        assertEquals("This is BBC Four", board.programmes.value[ch2.id]?.title)

        // Subsequent batch refresh returning emptyMap must NOT clobber fresh entries!
        board.refresh(listOf(ch1, ch2))
        scope.advanceUntilIdle()
        assertEquals("The Royal Variety Performance 2026", board.programmes.value[ch1.id]?.title)
        assertEquals("This is BBC Four", board.programmes.value[ch2.id]?.title)
        job.cancel()
    }

    @Test
    fun activeScheduleIndex_prefersLiveThenLaterThenLast() {
        val now = 1_000_000L
        val past = HudScheduleItem(1L, "Past", null, now - 200L, now - 100L, true)
        val live = HudScheduleItem(2L, "Live", null, now - 50L, now + 50L, false)
        val later = HudScheduleItem(3L, "Later", null, now + 50L, now + 150L, false)

        assertEquals(1, activeScheduleIndex(listOf(past, live, later), now))
        assertEquals(1, activeScheduleIndex(listOf(past, later), now))
        assertEquals(0, activeScheduleIndex(listOf(past), now))
        assertEquals(0, activeScheduleIndex(emptyList(), now))
    }

    @Test
    fun liveEpgShelf_keepsOnNowFocusWhenChannelsRebuildWithNewProgress() {
        lateinit var input: InputModeManager
        var channels by mutableStateOf(
            (1..10).map { i ->
                HudLiveChannelItem(
                    id = i.toLong(),
                    name = "Channel $i",
                    logoUrl = null,
                    programmeTitle = "Programme $i",
                    progressFraction = 0.1f,
                    playing = i == 1,
                )
            },
        )

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    LiveEpgExpandedShelf(
                        liveChannels = channels,
                        epgData = null,
                        onPickChannel = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        rule.onNodeWithMonoText("Channel 1").assertIsFocused()
        repeat(5) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            rule.waitForIdle()
        }
        rule.onNodeWithMonoText("Channel 6").assertIsFocused()

        rule.runOnIdle {
            channels = channels.mapIndexed { idx, item ->
                item.copy(progressFraction = 0.2f + idx * 0.05f)
            }
        }
        rule.waitForIdle()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithMonoText("Channel 6").assertIsFocused()
    }

    @Test
    fun liveEpgShelf_keepsScheduleFocusWhenScheduleRebuilds() {
        val now = System.currentTimeMillis()
        fun makeSchedule(): List<HudScheduleItem> = buildList {
            add(
                HudScheduleItem(
                    id = 1L,
                    title = "Show 0",
                    description = null,
                    startMs = now - 10 * 60_000L,
                    stopMs = now + 20 * 60_000L,
                    canCatchup = false,
                ),
            )
            for (i in 1..7) {
                add(
                    HudScheduleItem(
                        id = i + 1L,
                        title = "Show $i",
                        description = null,
                        startMs = now + (20 + 30 * (i - 1)) * 60_000L,
                        stopMs = now + (20 + 30 * i) * 60_000L,
                        canCatchup = false,
                    ),
                )
            }
        }
        var schedule by mutableStateOf(makeSchedule())
        lateinit var input: InputModeManager

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    LiveEpgExpandedShelf(
                        liveChannels = listOf(
                            HudLiveChannelItem(1L, "Channel 1", null, "Programme 1", 0.1f, playing = true),
                        ),
                        epgData = HudLiveEpgShelfData(
                            channelName = "Channel 1",
                            channelLogoUrl = null,
                            nowNext = null,
                            schedule = schedule,
                        ),
                        onPickChannel = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithMonoText("Show 0").assertIsFocused()
        repeat(5) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            rule.waitForIdle()
        }
        rule.onNodeWithMonoText("Show 5").assertIsFocused()

        rule.runOnIdle { schedule = schedule.map { it.copy(description = "updated") } }
        rule.waitForIdle()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithMonoText("Show 5").assertIsFocused()
    }

    @Test
    fun liveEpgShelf_loadsScheduleAgainWhenChannelChanges() {
        val now = System.currentTimeMillis()
        var loads = 0
        var epgData by mutableStateOf(
            HudLiveEpgShelfData(
                channelName = "Channel 1",
                channelLogoUrl = null,
                nowNext = null,
                channelId = 1L,
                schedule = listOf(
                    HudScheduleItem(1L, "Old Show", null, now - 10 * 60_000L, now + 20 * 60_000L, false),
                ),
                onLoadSchedule = { loads++ },
            ),
        )
        lateinit var input: InputModeManager

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    LiveEpgExpandedShelf(
                        liveChannels = listOf(
                            HudLiveChannelItem(1L, "Channel 1", null, "Programme 1", 0.1f, playing = true),
                        ),
                        epgData = epgData,
                        onPickChannel = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()
        assertEquals(1, loads)

        rule.runOnIdle {
            epgData = HudLiveEpgShelfData(
                channelName = "Channel 2",
                channelLogoUrl = null,
                nowNext = null,
                channelId = 2L,
                schedule = listOf(
                    HudScheduleItem(2L, "New Show", null, now - 5 * 60_000L, now + 25 * 60_000L, false),
                ),
                onLoadSchedule = { loads++ },
            )
        }
        rule.waitForIdle()
        assertEquals(2, loads)

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithMonoText("New Show").assertIsDisplayed()
    }

    @Test
    fun liveEpgShelf_scheduleDownScrollsToOffScreenTargetAfterScheduleChanges() {
        val now = System.currentTimeMillis()
        fun makeSchedule(idBase: Long, titlePrefix: String, offsetMs: Long): List<HudScheduleItem> {
            val liveStart = now + offsetMs
            val items = mutableListOf(
                HudScheduleItem(
                    id = idBase,
                    title = "$titlePrefix 0",
                    description = null,
                    startMs = liveStart - 10 * 60_000L,
                    stopMs = liveStart + 20 * 60_000L,
                    canCatchup = false,
                ),
            )
            for (i in 1..7) {
                val start = liveStart + (20 + 30 * (i - 1)) * 60_000L
                items.add(
                    HudScheduleItem(
                        id = idBase + i,
                        title = "$titlePrefix $i",
                        description = null,
                        startMs = start,
                        stopMs = start + 30 * 60_000L,
                        canCatchup = false,
                    ),
                )
            }
            return items
        }
        var schedule by mutableStateOf(makeSchedule(1L, "Old", 0L))
        lateinit var input: InputModeManager

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    LiveEpgExpandedShelf(
                        liveChannels = listOf(
                            HudLiveChannelItem(1L, "Channel 1", null, "Programme 1", 0.1f, playing = true),
                        ),
                        epgData = HudLiveEpgShelfData(
                            channelName = "Channel 1",
                            channelLogoUrl = null,
                            nowNext = null,
                            schedule = schedule,
                        ),
                        onPickChannel = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        repeat(5) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            rule.waitForIdle()
        }
        rule.onNodeWithMonoText("Old 5").assertIsFocused()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.runOnIdle { schedule = makeSchedule(101L, "New", 3L * 60_000L) }
        rule.waitForIdle()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithMonoText("New 0").assertIsFocused()
    }
}
