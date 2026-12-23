package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.LocalInAppToast
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.keepsToastBelow
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The app's one toast: which message shows, for how long, on which side, and over which window. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class MonoToastTest {
    @get:Rule val rule = createComposeRule()

    private val toast = InAppToastState()
    private var popupOpen by mutableStateOf(false)
    private var stagePopup = true
    private var cardShown by mutableStateOf(false)

    private fun open(direction: LayoutDirection = LayoutDirection.Ltr) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction, LocalInAppToast provides toast) {
                MonoTheme(MonoFormFactor.TV) {
                    Box(Modifier.fillMaxSize()) {
                        if (cardShown) Box(Modifier.keepsToastBelow().width(100.dp).height(200.dp))
                        if (popupOpen) OwnTVPopup(onDismissRequest = {}, stageLayout = stagePopup, stageScaled = false) { Box(Modifier.fillMaxSize()) }
                        MonoToastHost(toast)
                    }
                }
            }
        }
        advance(100)
    }

    /** In small steps: one long jump runs the timers before anything is drawn. */
    private fun advance(ms: Long) = repeat((ms / 100).toInt()) {
        rule.mainClock.advanceTimeBy(100, ignoreFrameDuration = true)
        rule.waitForIdle()
    }

    private fun bounds(): Rect = rule.onNodeWithTag(MONO_TOAST_TAG).fetchSemanticsNode().boundsInRoot
    private fun count() = rule.onAllNodesWithTag(MONO_TOAST_TAG).fetchSemanticsNodes().size
    private fun px(dp: Int) = dp * rule.density.density

    @Test
    fun `a message from another place replaces the shown one and gets its own full time`() {
        open()
        val first = toast.show("First")
        advance(2_500)
        rule.onNodeWithText("First", substring = true).assertExists()
        toast.show("Second")
        advance(1_000)
        // The first one's three seconds are over by now, and its sender takes it back.
        toast.dismiss(first)
        advance(1_500)
        rule.onNodeWithText("First", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Second", substring = true).assertExists()
        assertEquals(1, count())
        advance(1_000)
        assertEquals(0, count())
    }

    @Test
    fun `it stays three seconds unless told otherwise`() {
        open()
        toast.show("Short")
        advance(2_900)
        assertEquals(1, count())
        advance(600)
        assertEquals(0, count())
        toast.show("Long", durationMs = 6_000)
        advance(5_800)
        assertEquals(1, count())
        advance(700)
        assertEquals(0, count())
    }

    @Test
    fun `top right in English`() {
        open()
        toast.show("Hello")
        advance(500)
        assertEquals(px(960 - 48), bounds().right, 1f)
        assertTrue(bounds().bottom < px(540) / 2)
    }

    @Test
    fun `top left in Arabic`() {
        open(LayoutDirection.Rtl)
        toast.show("مرحبا")
        advance(500)
        assertEquals(px(48), bounds().left, 1f)
        assertTrue(bounds().bottom < px(540) / 2)
    }

    @Test
    fun `it shows once, over an open popup, and stays when the popup closes`() = overPopup()

    @Test
    fun `it shows over an old centred popup too`() {
        stagePopup = false
        overPopup()
    }

    private fun overPopup() {
        open()
        popupOpen = true
        advance(300)
        toast.show("Hidden")
        advance(500)
        assertEquals(1, count())
        rule.onNode(hasTestTag(MONO_TOAST_TAG) and inPopup()).assertExists()
        popupOpen = false
        advance(300)
        assertEquals(1, count())
        rule.onNode(hasTestTag(MONO_TOAST_TAG) and inPopup()).assertDoesNotExist()
        advance(3_000)
        assertEquals(0, count())
    }

    @Test
    fun `it stands under a card that shares its corner and goes back up without it`() {
        open()
        toast.show("Hello", durationMs = 20_000)
        advance(1_000)
        val alone = bounds().top
        cardShown = true
        advance(2_000)
        assertTrue(bounds().top >= px(200))
        cardShown = false
        advance(2_000)
        assertEquals(alone, bounds().top, 1f)
    }

    @Test
    fun `the longest failure is shown whole, long enough to read`() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        for (tag in listOf("en", "ar", "de", "ru")) {
            val config = android.content.res.Configuration(app.resources.configuration).apply { setLocale(java.util.Locale(tag)) }
            longest += app.createConfigurationContext(config).getString(tv.own.owntv.core.R.string.player_error_hardware_fallback, "3840x2160")
        }
        open()
        for (text in longest) {
            toast.show(text)
            advance(6_000)
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            rule.onNodeWithText(text, substring = true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(results)
            assertTrue(text, results.single().lineCount > 2)
            results.single().let { r -> assertTrue("${r.lineCount} lines: $text", !r.isLineEllipsized(r.lineCount - 1) && !r.didOverflowHeight) }
        }
    }

    private val longest = mutableListOf<String>()

    private fun inPopup() = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())

    @Test
    fun `a path stands under the message, in reading order`() {
        fun left(text: String) = rule.onNodeWithText(text, substring = true).fetchSemanticsNode().boundsInRoot.left
        open(LayoutDirection.Rtl)
        toast.show("Hidden", path = listOf("One", "Two", "Three"))
        advance(500)
        val message = rule.onNodeWithText("Hidden", substring = true).fetchSemanticsNode().boundsInRoot
        val first = rule.onNodeWithText("One", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$first $message", first.top >= message.bottom)
        assertTrue("${left("One")} ${left("Two")} ${left("Three")}", left("One") > left("Two") && left("Two") > left("Three"))
    }

    @Test
    fun `a detail stands under the message`() {
        open()
        toast.show("Done", details = listOf("3 channels", "2 movies"))
        advance(500)
        val message = rule.onNodeWithText("Done", substring = true).fetchSemanticsNode().boundsInRoot
        val detail = rule.onNodeWithText("3 channels", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$detail $message", detail.top >= message.bottom)
    }
}
