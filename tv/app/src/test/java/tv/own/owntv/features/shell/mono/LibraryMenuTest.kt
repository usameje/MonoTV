package tv.own.owntv.features.shell.mono

import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.features.library.DevicePlace
import tv.own.owntv.features.library.LibraryList
import tv.own.owntv.features.library.LibraryListPage
import tv.own.owntv.features.library.LibraryPageHost
import tv.own.owntv.features.library.LibraryPlaces
import tv.own.owntv.features.library.LibraryRow
import tv.own.owntv.features.library.LibraryRowsPage
import tv.own.owntv.features.library.LibraryTool
import tv.own.owntv.features.library.PlaceList
import tv.own.owntv.features.library.libraryPageStart
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.components.mono.TabBarWeather
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Library's menu beside a page of cards: every name is readable, nothing touches the bar, and the remote finds its way. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class LibraryMenuTest {
    @get:Rule val rule = createComposeRule()

    private val menuRow = FocusRequester()
    private val focus = MonoFocus()
    private var open by mutableStateOf(LibraryPage.HISTORY)
    private var enter: (() -> Boolean)? = null
    private val opened = mutableListOf<LibraryPage>()
    private var toBar = 0
    private lateinit var context: android.content.Context

    private var rows by mutableStateOf(ROWS)

    /** History, say: rows of posters under a pill that is there with them. */
    @Composable
    private fun Cards(host: LibraryPageHost) = LibraryRowsPage(
        rows, { it }, host, { HeroContent(title = "About $it", backdrop = null, description = "A few words. ".repeat(20)) }, hintHidden = false,
        empty = { modifier, _ -> EmptyState("Nothing here", "Watch something first.", modifier.testTag("empty")) },
        tool = LibraryTool(context.getString(R.string.settings_clear_history), OwnTVIcon.TRASH) { rows = emptyList() }.takeIf { rows.isNotEmpty() },
    ) { PosterCard(title = it, image = null, onClick = {}, modifier = Modifier.testTag(it), showCaption = false) }

    /** Downloads without one: the pill stays, and the message has a button. */
    @Composable
    private fun EmptyWithButton(host: LibraryPageHost) = LibraryRowsPage<String>(
        emptyList(), { it }, host, { HeroContent(title = it, backdrop = null) }, hintHidden = false,
        empty = { modifier, button -> EmptyState("Nothing here", "Look around.", modifier, actionLabel = "Browse", buttonModifier = Modifier.focusRequester(button).testTag("button")) },
        tool = LibraryTool("Folder", OwnTVIcon.FOLDER) {},
    ) {}

    /** Recordings: titled lines. */
    @Composable
    private fun Lines(host: LibraryPageHost) = LibraryListPage(
        rows, { it }, host, hintHidden = false,
        empty = { modifier, button -> EmptyState("Nothing here", "Record something.", modifier, actionLabel = "Browse", buttonModifier = Modifier.focusRequester(button).testTag("button")) },
    ) { item, focus -> Box(focus.testTag(item).fillMaxWidth().height(64.dp).clickable {}) }

    /** Files: its places, the first one open, beside the files of the folder. */
    @Composable
    private fun PlacesAndFiles(host: LibraryPageHost) {
        val chosen = remember { FocusRequester() }
        val places = remember { LibraryPlaces(listOf("disk", "stick").map { DevicePlace(File("/$it"), it) }, access = true) }
        DisposableEffect(host) {
            host.setEntry { chosen.requestFocus() }
            onDispose { }
        }
        Row(Modifier.fillMaxSize().padding(start = libraryPageStart, top = 160.dp)) {
            PlaceList(places, places.all.first().key, chosen, onOpen = {}, onAdd = {}, onUp = host.onUp, modifier = Modifier.width(252.dp).testTag("places"))
            LibraryList(
                rows, { it }, LibraryPageHost(null, {}, {}, host.onUp, host.onMenu), enterEmpty = { false },
                modifier = Modifier.weight(1f), exits = setOf(towardsStart()),
            ) { item, focus -> Box(focus.testTag(item).fillMaxWidth().height(64.dp).clickable {}) }
        }
    }

    private fun show(language: String, page: @Composable (LibraryPageHost) -> Unit = { Cards(it) }) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        context = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
        val direction = if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
        val host = LibraryPageHost(null, {}, { enter = it }, onUp = { toBar++ }, onMenu = { menuRow.requestFocus() })
        // A remote, not a finger: what can be clicked can have focus.
        lateinit var input: InputModeManager
        rule.setContent {
            input = LocalInputModeManager.current
            CompositionLocalProvider(
                LocalContext provides context, LocalConfiguration provides context.resources.configuration,
                LocalResources provides context.resources, LocalLayoutDirection provides direction,
            ) {
                MonoTheme(MonoFormFactor.TV) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.testTag("page")) { page(host) }
                        TabBar(
                            tabs = listOf("Library"), selected = 0, onSelect = {}, searchLabel = "Search", onSearch = {},
                            profileLabel = "Profile", onProfile = {}, clock = { "2:42 PM" },
                            modifier = Modifier.padding(top = MonoThemeTokens.spacing.tvSafeVertical).testTag("bar"),
                            weather = { TabBarWeather(OwnTVIcon.SUN, "10°", "10° North") },
                        )
                        LibraryMenu(
                            LibraryPage.entries, open, focus, menuRow,
                            onOpen = { opened += it; open = it }, onInto = { open = it; enter?.invoke() }, onStep = {}, onUp = { toBar++ }, modifier = Modifier.testTag("menu"),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        rule.runOnIdle { menuRow.requestFocus() }
    }

    private fun name(id: Int) = rule.onNode(hasClickAction() and hasAnyDescendant(hasText(context.getString(id), substring = true)) and hasAnyAncestor(hasTestTag(if (id == R.string.settings_clear_history) "page" else "menu")), useUnmergedTree = true)
    private fun press(key: Key) {
        rule.onNode(isRoot()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun checkLook(language: String) {
        show(language)
        val rtl = language == "ar"
        fun part(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }
        val names = NAMES.map { name(it).fetchSemanticsNode().let { n -> Rect(n.positionInRoot, n.size.toSize()) } }
        names.forEachIndexed { at, it ->
            val text = rule.onNode(hasText(context.getString(NAMES[at]), substring = true) and hasAnyAncestor(hasTestTag("menu")), useUnmergedTree = true).fetchSemanticsNode()
            assertTrue("name $at is readable", text.size.width >= 20 * 2)
            assertTrue("name $at is under the last one", at == 0 || it.top >= names[at - 1].bottom)
        }
        assertTrue("room under the bar", names.first().top - part("bar").bottom >= 16 * 2)
        assertEquals("in the middle of the screen", 667f, (names.first().top + names.last().bottom) / 2, 3f)
        val card = part("film 0")
        val width = 1185 * 2f
        assertEquals("cards beside the menu", libraryPageStart.value * 2, if (rtl) width - card.right else card.left, 2f)
    }

    @Test fun english() = checkLook("en")
    @Test fun arabic() = checkLook("ar")
    @Test fun german() = checkLook("de")
    @Test fun french() = checkLook("fr")
    @Test fun malayalam() = checkLook("ml")

    private fun checkWays(language: String, into: Key, back: Key) {
        show(language)
        name(R.string.content_category_history).assertIsFocused()
        press(back)
        name(R.string.content_category_history).assertIsFocused()
        press(into)
        rule.onNodeWithTag("film 0").assertIsFocused()
        press(into)
        rule.onNodeWithTag("film 1").assertIsFocused()
        press(back)
        press(back)
        name(R.string.content_category_history).assertIsFocused()
        // From the second row too, and up again through the page's pill to the bar.
        press(into)
        press(Key.DirectionDown)
        rule.onNodeWithTag("show 0").assertIsFocused()
        press(back)
        name(R.string.content_category_history).assertIsFocused()
        press(into)
        rule.onNodeWithTag("film 0").assertIsFocused()
        press(Key.DirectionUp)
        name(R.string.settings_clear_history).assertIsFocused()
        press(into)
        name(R.string.settings_clear_history).assertIsFocused()
        press(back)
        name(R.string.content_category_history).assertIsFocused()
        press(into)
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        rule.onNodeWithTag("film 0").assertIsFocused()
        press(Key.DirectionUp)
        assertEquals(0, toBar)
        press(Key.DirectionUp)
        assertEquals(1, toBar)
    }

    @Test fun `the remote in English`() = checkWays("en", into = Key.DirectionRight, back = Key.DirectionLeft)
    @Test fun `the remote in Arabic`() = checkWays("ar", into = Key.DirectionLeft, back = Key.DirectionRight)

    @Test
    fun `resting on a page opens it, passing by does not`() {
        show("en")
        rule.mainClock.autoAdvance = false
        repeat(2) {
            rule.onNode(isRoot()).performKeyInput { pressKey(Key.DirectionDown) }
            rule.mainClock.advanceTimeBy(100)
        }
        assertEquals(emptyList<LibraryPage>(), opened)
        rule.mainClock.advanceTimeBy(400)
        assertEquals(listOf(LibraryPage.RECORDINGS), opened)
        rule.mainClock.autoAdvance = true
        name(R.string.recording_title).assertIsFocused()
        // The end of the menu.
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        name(R.string.files_title).assertIsFocused()
        repeat(5) { press(Key.DirectionUp) }
        assertEquals(1, toBar)
    }

    @Test
    fun `an empty page leaves the menu alone`() {
        rows = emptyList()
        show("ar")
        press(Key.DirectionLeft)
        name(R.string.content_category_history).assertIsFocused()
        val message = rule.onNodeWithTag("empty").fetchSemanticsNode()
        assertTrue("beside the menu", message.positionInRoot.x + message.size.width <= (1185 - libraryPageStart.value) * 2 + 1)
    }

    private fun eachWay(check: (into: Key, back: Key) -> Unit) =
        if (context.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) check(Key.DirectionLeft, Key.DirectionRight)
        else check(Key.DirectionRight, Key.DirectionLeft)

    private fun clearing(language: String) {
        show(language)
        eachWay { into, _ ->
            press(into)
            press(Key.DirectionUp)
            name(R.string.settings_clear_history).assertIsFocused()
            press(Key.DirectionCenter)
            rule.onNodeWithTag("empty").assertExists()
            name(R.string.content_category_history).assertIsFocused()
        }
    }

    @Test fun `after clearing everything focus is on the menu, in English`() = clearing("en")
    @Test fun `after clearing everything focus is on the menu, in Arabic`() = clearing("ar")

    private fun button(language: String) {
        show(language) { EmptyWithButton(it) }
        eachWay { into, back ->
            press(into)
            rule.onNodeWithTag("button").assertIsFocused()
            press(Key.DirectionDown)
            press(into)
            rule.onNodeWithTag("button").assertIsFocused()
            press(back)
            name(R.string.content_category_history).assertIsFocused()
            press(into)
            press(Key.DirectionUp)
            assertEquals(0, toBar)
            press(Key.DirectionDown)
            rule.onNodeWithTag("button").assertIsFocused()
            press(Key.DirectionUp)
            press(Key.DirectionUp)
            assertEquals(1, toBar)
        }
    }

    @Test fun `an empty page's button in English`() = button("en")
    @Test fun `an empty page's button in Arabic`() = button("ar")

    private fun lines(language: String) {
        show(language) { Lines(it) }
        eachWay { into, back ->
            press(into)
            rule.onNodeWithTag("film 0").assertIsFocused()
            // Far below the menu's last name.
            repeat(7) { press(Key.DirectionDown) }
            rule.onNodeWithTag("film 7").assertIsFocused()
            press(back)
            name(R.string.content_category_history).assertIsFocused()
            press(into)
            rule.onNodeWithTag("film 7").assertIsFocused()
            repeat(7) { press(Key.DirectionUp) }
            assertEquals(0, toBar)
            press(Key.DirectionUp)
            assertEquals(1, toBar)
            // Without a line left, the message's button.
            rows = emptyList()
            rule.waitForIdle()
            rule.onNodeWithTag("button").assertIsFocused()
            press(back)
            name(R.string.content_category_history).assertIsFocused()
        }
    }

    @Test fun `a page of lines in English`() = lines("en")
    @Test fun `a page of lines in Arabic`() = lines("ar")

    private fun files(language: String) {
        show(language) { PlacesAndFiles(it) }
        val place = rule.onNode(hasClickAction() and hasAnyDescendant(hasText("disk", substring = true)), useUnmergedTree = true)
        eachWay { into, back ->
            press(into)
            place.assertIsFocused()
            press(into)
            rule.onNodeWithTag("film 0").assertIsFocused()
            repeat(6) { press(Key.DirectionDown) }
            press(back)
            place.assertIsFocused()
            press(back)
            name(R.string.content_category_history).assertIsFocused()
            press(into)
            press(Key.DirectionUp)
            assertEquals(1, toBar)
        }
    }

    @Test fun `places and files in English`() = files("en")
    @Test fun `places and files in Arabic`() = files("ar")

    private companion object {
        val NAMES = listOf(
            R.string.browse_row_my_list, R.string.content_category_history, R.string.common_nav_downloads,
            R.string.recording_title, R.string.files_title,
        )
        val ROWS = listOf(
            LibraryRow("films", "Movies", List(12) { "film $it" }),
            LibraryRow("shows", "Series", List(12) { "show $it" }),
        )
    }
}
