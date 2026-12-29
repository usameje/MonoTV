package tv.own.owntv.features.settings.page

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The Settings page with real focus and made-up rows: between menu and rows, into a panel or page and back. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsPageTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var state: SettingsPageState
    private lateinit var input: InputModeManager
    private lateinit var back: OnBackPressedDispatcher
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var hidden by mutableStateOf(emptySet<String>())
    private var toBar = 0
    private var left = 0
    private var switched = 0
    private val who = SettingsWho("Someone", -1, "", onSwitch = { switched++ }, onPickAvatar = {})

    /** Six rows a place, in two cards: "look 0" to "look 5". */
    private fun cards(place: SettingsPlace): List<SettingsCard> = List(2) { card ->
        SettingsCard(
            "card $card",
            List(3) { "${place.name.lowercase()} ${card * 3 + it}" }.filter { it !in hidden }.map { name ->
                SettingsRow(name, OwnTVIcon.GEAR, name, help = "about it", words = "old$name".replace(" ", ""), preview = { Box(Modifier.size(40.dp).testTag("preview")) }, onClick = {
                    if (name.endsWith("4")) state.open(SettingsSub.DNS, name) else state.open(SettingsSheet.THEME, name)
                })
            },
        )
    }

    private fun show(to: LayoutDirection = LayoutDirection.Ltr, start: SettingsPlace? = null, restoration: StateRestorationTester? = null) {
        direction = to
        val content = @androidx.compose.runtime.Composable {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize()) {
                        state = rememberSettingsPageState(start)
                        if (state.sub == null) SettingsPage(state, { cards(it) }, onFocusBar = { toBar++ }, onBack = { left++ }, who = who)
                    }
                }
            }
        }
        if (restoration != null) restoration.setContent(content) else rule.setContent(content)
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun row(name: String): SemanticsNodeInteraction = rule.onNode(hasClickAction() and hasAnyDescendant(hasText("$name", substring = true)), useUnmergedTree = true)

    private val into get() = if (direction == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
    private val out get() = if (direction == LayoutDirection.Ltr) Key.DirectionLeft else Key.DirectionRight

    private fun menuAndRows(to: LayoutDirection) {
        show(to, SettingsPlace.PROFILE)
        row("profile 0").assertIsFocused()
        press(Key.DirectionDown, 3)
        row("profile 3").assertIsFocused()
        // To the menu, down to another place: its rows show, and going in lands on the first.
        press(out)
        assertEquals(false, rule.runOnIdle { state.inRows })
        press(Key.DirectionDown)
        assertEquals(SettingsPlace.PLAYLISTS, rule.runOnIdle { state.place })
        press(into)
        row("playlists 0").assertIsFocused()
        // Sideways out of the rows goes nowhere at the end side.
        press(into)
        row("playlists 0").assertIsFocused()
        assertEquals(0, toBar)
        press(Key.DirectionUp)
        assertEquals(1, toBar)
    }

    @Test fun `menu and rows in English`() = menuAndRows(LayoutDirection.Ltr)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1185dp-h667dp-xhdpi")
    fun `menu and rows in Arabic`() = menuAndRows(LayoutDirection.Rtl)

    /** Opened from the bar: on the menu, with the profile over it. */
    private fun profileOverTheMenu(to: LayoutDirection) {
        show(to)
        assertEquals(false, rule.runOnIdle { state.inRows })
        press(Key.DirectionDown)
        assertEquals(SettingsPlace.PLAYLISTS, rule.runOnIdle { state.place })
        press(Key.DirectionUp, 3)
        row("Someone").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, switched)
        press(out)
        row("Someone").assertIsFocused()
        assertEquals(0, toBar)
        press(Key.DirectionUp)
        assertEquals(1, toBar)
        press(into)
        assertEquals(true, rule.runOnIdle { state.inRows })
    }

    /** The profile and all seven places fit under the bar without scrolling. */
    @Test
    fun `the whole menu is on the screen`() {
        show()
        val profile = row("Someone").getUnclippedBoundsInRoot()
        val last = row("Fix problems").getUnclippedBoundsInRoot()
        println("menu from ${profile.top} to ${last.bottom}")
        assertTrue(profile.top >= 80.dp)
        assertTrue(last.bottom <= 587.dp)
        row("Fix problems").assertIsDisplayed()
    }

    /** The portrait (8 dp into its row), the title's letters and the explanation. */
    @Test
    fun `the three columns start at the same height`() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        val picture = rule.onNodeWithTag("preview").getUnclippedBoundsInRoot().top
        val portrait = row("Someone").getUnclippedBoundsInRoot().top + 8.dp
        val title = rule.onAllNodes(hasText(ApplicationProvider.getApplicationContext<Application>().getString(state.place.title), substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().minOf { it.boundsInRoot.top / it.layoutInfo.density.density }
        assertEquals(picture.value, portrait.value, 0.6f)
        assertEquals(picture.value, title + MonoListRhythm.TitleInk.value, 0.6f)
    }

    @Test fun `the profile over the menu in English`() = profileOverTheMenu(LayoutDirection.Ltr)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1185dp-h667dp-xhdpi")
    fun `the profile over the menu in Arabic`() = profileOverTheMenu(LayoutDirection.Rtl)

    @Test
    fun `Back goes from the rows to the menu and from there out`() {
        show(start = SettingsPlace.LOOK)
        rule.runOnIdle { back.onBackPressed() }
        settle()
        assertEquals(false, rule.runOnIdle { state.inRows })
        assertEquals(0, left)
        rule.runOnIdle { back.onBackPressed() }
        settle()
        assertEquals(1, left)
    }

    @Test
    fun `a panel and a page of its own give the focus back to their row`() {
        show(start = SettingsPlace.LOOK)
        press(Key.DirectionDown, 4)
        row("look 4").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(SettingsSub.DNS, rule.runOnIdle { state.sub })
        rule.runOnIdle { state.close() }
        settle()
        row("look 4").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(SettingsSheet.THEME, rule.runOnIdle { state.sheet })
        rule.runOnIdle { state.close() }
        settle()
        row("look 5").assertIsFocused()
    }

    /** A change of language: the direction turns, and place, row and focus stay. */
    @Test
    fun `another direction keeps the place, the row and the focus`() {
        show(start = SettingsPlace.APP)
        press(Key.DirectionDown, 2)
        rule.runOnIdle { direction = LayoutDirection.Rtl }
        settle()
        assertEquals(SettingsPlace.APP, rule.runOnIdle { state.place })
        row("app 2").assertIsFocused()
    }

    @Test
    fun `place and row are there again after the activity is made anew`() {
        val restoration = StateRestorationTester(rule)
        show(start = SettingsPlace.WATCHING, restoration = restoration)
        press(Key.DirectionDown)
        restoration.emulateSavedInstanceStateRestore()
        settle()
        assertEquals(SettingsPlace.WATCHING, rule.runOnIdle { state.place })
        assertEquals("watching 1", rule.runOnIdle { state.row })
    }

    @Test
    fun `a row that goes away leaves the focus to its neighbour`() {
        show(start = SettingsPlace.FIX)
        press(Key.DirectionDown)
        rule.runOnIdle { hidden = setOf("fix 1") }
        settle()
        row("fix 2").assertIsFocused()
    }

    @Test
    fun `the search finds a row by its old name`() {
        show(start = SettingsPlace.SEARCH)
        rule.runOnIdle { state.query = "oldlook3" }
        settle()
        rule.onAllNodes(hasClickAction() and hasAnyDescendant(hasText("look 3", substring = true)), useUnmergedTree = true).assertCountEquals(1)
        press(Key.DirectionDown)
        row("look 3").assertIsFocused()
        press(out)
        assertEquals(false, rule.runOnIdle { state.inRows })
    }

    @Test
    fun `search with a blank query shows the tips and not the hint twice`() {
        show(start = SettingsPlace.SEARCH)
        rule.onAllNodes(hasText("Good to know", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("Type the name of a setting", substring = true), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `search with a query hides the tips`() {
        show(start = SettingsPlace.SEARCH)
        rule.runOnIdle { state.query = "missing setting" }
        settle()
        rule.onAllNodes(hasText("Good to know", substring = true), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("No settings match", substring = true), useUnmergedTree = true).assertCountEquals(1)
    }
}
