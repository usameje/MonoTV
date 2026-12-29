package tv.own.owntv.features.profiles

import android.app.Application
import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.categorylock.PinAttempt
import tv.own.owntv.core.categorylock.PinAttemptLimiter
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.home.GateTitle
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.profiles.gate.GateActions
import tv.own.owntv.features.profiles.gate.nextGateTitle
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The "Who's watching?" start screen: its list, its title and its PIN. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ProfileGateTest {
    @get:Rule val rule = createComposeRule()

    private val profiles = listOf(
        ProfileEntity(id = 1, name = "Alex", avatarColor = 0),
        ProfileEntity(id = 2, name = "Sam", avatarColor = 0, pinHash = "stored"),
        ProfileEntity(id = 3, name = "Kim", avatarColor = 0, isKids = true),
    )
    private val film = title(1, "The Old Quarter")
    private val done = mutableListOf<String>()
    private var wanted by mutableStateOf<GateTitle?>(null)

    @After fun tearDown() = SingletonImageLoader.reset()

    @Test
    fun `the profile used last has the focus, and names keep their place`() {
        scene(lastUsed = 2)
        row("Sam").assertIsFocused()
        val before = nameStarts()
        assertEquals(1, before.toSet().size)
        press(Key.DirectionDown)
        row("Kim").assertIsFocused()
        assertEquals(before, nameStarts())
    }

    @Test
    fun `without a profile used last the first has the focus`() {
        scene(lastUsed = 99)
        row("Alex").assertIsFocused()
    }

    @Test fun `the pencil is one step out and back, left to right`() = pencil(LayoutDirection.Ltr)

    @Test fun `the pencil is one step out and back, right to left`() = pencil(LayoutDirection.Rtl)

    private fun pencil(to: LayoutDirection) {
        val out = if (to == LayoutDirection.Ltr) Key.DirectionLeft else Key.DirectionRight
        val into = if (to == LayoutDirection.Ltr) Key.DirectionRight else Key.DirectionLeft
        scene(lastUsed = 1, direction = to)
        press(out)
        rule.onNodeWithTag("gate_pencil_1").assertIsFocused()
        press(out)
        rule.onNodeWithTag("gate_pencil_1").assertIsFocused()
        press(into)
        row("Alex").assertIsFocused()
        // Down from a pencil is the next profile, not its pencil.
        press(out)
        press(Key.DirectionDown)
        row("Sam").assertIsFocused()
        press(out)
        press(Key.DirectionUp)
        row("Alex").assertIsFocused()
        press(out)
        press(Key.Enter)
        assertEquals(listOf("edit Alex"), done)
    }

    @Test
    fun `new shows what a profile is for and hides the title, and OK adds`() {
        pictures(work = true)
        scene(lastUsed = 3, titles = listOf(film))
        rule.onNode(hasText("The Old Quarter", substring = true)).assertExists()
        press(Key.DirectionDown)
        row("New").assertIsFocused()
        rule.onNode(hasText("A profile for everyone at home", substring = true)).assertExists()
        rule.onNode(hasText("The Old Quarter", substring = true)).assertDoesNotExist()
        press(Key.Enter)
        assertEquals(listOf("add"), done)
    }

    @Test
    fun `more details keeps the title and gives the focus back to the profile`() {
        pictures(work = true)
        scene(lastUsed = 3, titles = listOf(film))
        press(Key.DirectionRight)
        row("More Details").assertIsFocused()
        press(Key.DirectionLeft)
        row("Kim").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.Enter)
        assertEquals(film, wanted)
        row("Kim").assertIsFocused()
        rule.onNode(hasText("Choose who is watching to open it", substring = true)).assertExists()
        rule.onNode(hasText("Who's watching?", substring = true)).assertDoesNotExist()
    }

    @Test
    fun `no titles or no picture, no button`() {
        pictures(work = false)
        scene(lastUsed = 1, titles = listOf(film))
        rule.onNode(hasText("More Details", substring = true)).assertDoesNotExist()
        press(Key.DirectionRight)
        row("Alex").assertIsFocused()
    }

    @Test
    fun `the next title goes round and skips broken pictures`() {
        val (a, b, c) = listOf(title(1, "a"), title(2, "b"), title(3, "c"))
        assertEquals(a, nextGateTitle(listOf(a, b, c), null, emptySet()))
        assertEquals(c, nextGateTitle(listOf(a, b, c), a, setOf(b)))
        assertEquals(a, nextGateTitle(listOf(a, b, c), c, emptySet()))
        assertNull(nextGateTitle(listOf(a), a, emptySet()))
        assertNull(nextGateTitle(emptyList(), null, emptySet()))
    }

    @Test
    fun `without a PIN a profile opens at once, with one only after the right PIN`() {
        val sheets = GateSheets()
        val enter = { p: ProfileEntity -> done += "enter ${p.name}"; sheets.pinFor = null }
        sheets(sheets, enter)
        rule.runOnIdle { sheets.choose(profiles[0], enter) }
        assertEquals(listOf("enter Alex"), done)
        rule.runOnIdle { sheets.choose(profiles[1], enter) }
        rule.waitForIdle()
        type("111111")
        assertEquals(listOf("enter Alex"), done)
        rule.onNode(hasText("Wrong PIN", substring = true)).assertExists()
        type(RIGHT)
        assertEquals(listOf("enter Alex", "enter Sam"), done)
    }

    @Test
    fun `after too many wrong entries the screen waits`() {
        val sheets = GateSheets()
        val enter = { p: ProfileEntity -> done += "enter ${p.name}" }
        sheets(sheets, enter)
        rule.runOnIdle { sheets.choose(profiles[1], enter) }
        rule.waitForIdle()
        repeat(5) { type("111111") }
        rule.onNode(hasText("Wrong PIN", substring = true)).assertDoesNotExist()
        assertEquals(PinAttempt.Wait(30), limiter.attempt { true })
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun `the pencil of a protected profile opens the editor after a PIN`() {
        val sheets = GateSheets()
        sheets(sheets) {}
        rule.runOnIdle { sheets.editPinFor = profiles[1] }
        rule.waitForIdle()
        rule.onNode(hasText("editor", substring = true)).assertDoesNotExist()
        type(RIGHT)
        assertEquals(profiles[1], sheets.editing)
        assertNull(sheets.editPinFor)
    }

    private val limiter = PinAttemptLimiter(clock = { 0L })

    private fun sheets(sheets: GateSheets, enter: (ProfileEntity) -> Unit) = show(LayoutDirection.Ltr) {
        GateSheetsHost(
            sheets,
            verifyEnter = { _, pin -> limiter.attempt { pin == RIGHT } },
            verifyEdit = { _, pin -> limiter.attempt { pin == RIGHT } },
            onEnter = enter,
            editor = {},
        )
    }

    private fun scene(lastUsed: Long, titles: List<GateTitle> = emptyList(), direction: LayoutDirection = LayoutDirection.Ltr) {
        val refocus = FocusRequester()
        val actions = GateActions(onOpen = { done += "open ${it.name}" }, onEdit = { done += "edit ${it.name}" }, onAdd = { done += "add" })
        show(direction) {
            GateScene(profiles, lastUsed, titles, wanted, sheetOpen = false, actions, onWant = { wanted = it }, refocus)
        }
        settle()
    }

    private fun show(direction: LayoutDirection, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard, LocalLayoutDirection provides direction) { content() }
            }
        }
        rule.waitForIdle()
    }

    private fun pictures(work: Boolean) {
        val answer = Interceptor { chain ->
            check(work) { "no picture" }
            SuccessResult(ColorImage(0xFF336699.toInt(), 16, 9), chain.request, DataSource.MEMORY)
        }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(RuntimeEnvironment.getApplication()).components { add(answer) }.build())
    }

    /** The remote's number keys: on the pad no digit says which one it is. */
    private fun type(pin: String) = pin.forEach { digit ->
        rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key(NativeKeyEvent.KEYCODE_0 + digit.digitToInt())) }
        settle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun row(name: String): SemanticsNodeInteraction = rule.onNode(hasText(name, substring = true) and hasClickAction())

    private fun nameStarts() = profiles.map { rule.onNodeWithTag("gate_name_${it.id}", useUnmergedTree = true).getUnclippedBoundsInRoot().left }

    private fun title(id: Long, name: String) =
        GateTitle(sourceId = 1, itemId = id, mediaType = MediaType.MOVIE, title = name, genres = listOf("Drama"), ageTier = 12, backdropPath = "/$id.jpg", logoPath = null)

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private companion object {
        const val RIGHT = "246802"
    }
}
