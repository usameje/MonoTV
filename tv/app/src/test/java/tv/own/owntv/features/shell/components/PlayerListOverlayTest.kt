package tv.own.owntv.features.shell.components

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.shell.host.PlayerListPane
import tv.own.owntv.features.shell.host.after
import tv.own.owntv.player.hasMonoText
import tv.own.owntv.player.onAllNodesWithMonoText
import tv.own.owntv.player.onNodeWithMonoText
import tv.own.owntv.ui.components.mono.SideListPaging
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.theme.OwnTVTheme

/** The live player's list driven by the remote, in both directions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerListOverlayTest {
    @get:Rule val rule = createComposeRule()
    private var pane by mutableStateOf(PlayerListPane.CHANNELS)
    private var shown by mutableStateOf<LiveKey>(LiveKey.Folder(1))
    private val watched = mutableListOf<Long>()
    private val rested = mutableListOf<Long>()

    @Test
    fun english_leftGoesToTheCategoriesAndRightComesBack() = walk(LayoutDirection.Ltr, Key.DirectionLeft, Key.DirectionRight)

    @Test
    fun arabic_rightGoesToTheCategoriesAndLeftComesBack() = walk(LayoutDirection.Rtl, Key.DirectionRight, Key.DirectionLeft)

    private fun walk(direction: LayoutDirection, toward: Key, away: Key) {
        show(direction)
        assertFocusOn("Channel 3")
        press(toward)
        // One list at a time: the categories took the place of the channels, on the category that was shown.
        assertFocusOn("Sport")
        assertEquals(0, rule.onAllNodesWithMonoText("Channel 3").fetchSemanticsNodes().size)
        press(away)
        assertFocusOn("Channel 3")
        press(away)
        assertEquals(PlayerListPane.CLOSED, pane)
    }

    @Test
    fun okOnACategoryShowsItsChannelsAndOkOnAChannelWatchesIt() {
        show(LayoutDirection.Ltr)
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        assertFocusOn("News")
        press(Key.DirectionCenter)
        assertFocusOn("Channel 21")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(22L), watched)
    }

    @Test
    fun theFocusedCardAloneShowsTheProgrammeAndStaysInsideTheList() {
        show(LayoutDirection.Ltr)
        rule.onNodeWithMonoText("Match 3").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithMonoText("Match 2").fetchSemanticsNodes().size)
        repeat(6) { press(Key.DirectionUp) }
        assertFocusOn("Channel 1")
        rule.onNodeWithMonoText("Match 1").assertIsDisplayed()
    }

    @Test
    fun walkingDownKeepsTheCardOnTheScreenAndOnOneLine() {
        show(LayoutDirection.Rtl)
        val tops = (1..12).map {
            press(Key.DirectionDown)
            focused().getUnclippedBoundsInRoot().top
        }
        val settled = tops.drop(4)
        assertTrue("$tops", settled.all { (it - settled.first()).value in -2f..2f })
        assertTrue("$tops", settled.first() > 100.dp && settled.first() < 300.dp)
    }

    /** Its programme is asked for then: without it a channel only its provider knows stayed blank until it was opened. */
    @Test
    fun theProgrammeIsAskedForOnlyWhereTheFocusRests() {
        show(LayoutDirection.Rtl)
        assertEquals(listOf(3L), rested.distinct())
        repeat(3) {
            focused().performKeyInput { pressKey(Key.DirectionDown) }
            rule.mainClock.advanceTimeBy(100)
        }
        settle()
        assertEquals(listOf(3L, 6L), rested.distinct())
    }

    @Test
    fun recentlyWatchedIsOneOfTheCategories() {
        show(LayoutDirection.Ltr)
        press(Key.DirectionLeft)
        rule.onNodeWithMonoText("Recently watched").assertIsDisplayed()
    }

    @Test
    fun everyPaletteReadsOnAWhitePictureAndOnTheCard() {
        for (theme in MonoThemeId.entries) {
            val colors = MonoPalettes.of(theme)
            val worst = colors.background.copy(alpha = 0.88f).compositeOver(Color.White)
            assertTrue("$theme veil", contrast(colors.onBackground, worst) >= 7f)
            assertTrue("$theme card", contrast(colors.onFocus, colors.focusFill) >= 7f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun channels(key: LiveKey): List<ChannelEntity> {
        val from = if (key == LiveKey.Folder(1)) 1L else 21L
        return (from until from + 20).map {
            ChannelEntity(id = it, sourceId = 1, categoryId = 1, name = "Channel $it", streamUrl = "", remoteId = "$it")
        }
    }

    private fun show(direction: LayoutDirection) {
        val now = System.currentTimeMillis()
        val all = channels(LiveKey.Folder(1)) + channels(LiveKey.Folder(2))
        val programmes = all.associate { it.id to XtEpgEntry(title = "Match ${it.id}", description = "", startMs = now - 1_800_000, stopMs = now + 1_800_000) }
        val items = listOf(
            LiveRailItem(LiveKey.History),
            LiveRailItem(LiveKey.Folder(1), label = CategoryLabel("Sport")),
            LiveRailItem(LiveKey.Folder(2), label = CategoryLabel("News")),
        )
        rule.setContent {
            CompositionLocalProvider(LocalInputModeManager provides KeyboardMode, LocalLayoutDirection provides direction) {
                OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                    if (pane != PlayerListPane.CLOSED) {
                        PlayerListOverlay(
                            pane = pane,
                            channels = PlayerListChannels(shown, CategoryLabel("Sport"), channels(shown), 3L, programmes, emptySet()),
                            categories = PlayerListCategories(items, mapOf(LiveKey.Folder(1) to 20), shown),
                            entryChannelId = { 3L },
                            paging = SideListPaging(enabled = false, upSkip = 0, downSkip = 0),
                            onMove = { pane = pane.after(it) },
                            onPickCategory = { shown = it; pane = PlayerListPane.CHANNELS },
                            onFocusChannel = {},
                            onRestOnChannel = { rested += it.id },
                            onWatch = { watched += it.id },
                            onMinute = {},
                        )
                    }
                }
            }
        }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_500)
        rule.waitForIdle()
    }

    private fun focused() = rule.onNode(isFocused())

    private fun press(key: Key) {
        focused().performKeyInput { pressKey(key) }
        settle()
    }

    private fun assertFocusOn(text: String) {
        rule.onNode(isFocused() and (hasMonoText(text) or hasAnyDescendant(hasMonoText(text)))).assertExists("focus is not on $text")
    }

    private object KeyboardMode : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
    }
}
