package tv.own.owntv.features.settings.page

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.health.ServiceFinding
import tv.own.owntv.core.health.ServiceFix
import tv.own.owntv.core.health.ServiceKind
import tv.own.owntv.core.health.ServiceReport
import tv.own.owntv.core.health.inOrder
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The full service result page: every service, its words, its OK, focus and Back. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ServiceResultsTest {
    @get:Rule val rule = createComposeRule()

    private val done = mutableListOf<String>()
    private val actions = ServiceActions(run = { done += "check" }, fix = { fix, report -> done += "$fix ${report.key}" })
    private var ui by mutableStateOf(ServicesUi())
    private lateinit var state: SettingsPageState
    private lateinit var input: InputModeManager
    private lateinit var back: OnBackPressedDispatcher

    private fun show(screen: ServicesUi, row: String? = null, direction: LayoutDirection = LayoutDirection.Ltr) {
        ui = screen
        state = SettingsPageState(place = SettingsPlace.FIX, row = row)
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize()) {
                        val inner = remember { SettingsInner(state, SettingsPlace.entries, null, {}, {}) }
                        CompositionLocalProvider(LocalSettingsInner provides inner) {
                            ServiceResults(ui, state, actions, onBack = { done += "back" })
                        }
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun row(name: String): SemanticsNodeInteraction =
        rule.onNode(hasClickAction() and hasAnyDescendant(hasText(name, substring = true)), useUnmergedTree = true)

    /** The whole text of a node, without the invisible direction marks around it. */
    private fun says(text: String) = SemanticsMatcher("says $text") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.replace(Regex("[\\u200E\\u200F\\u2066-\\u2069]"), "") == text }
    }

    private fun click(name: String) {
        row(name).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private val found = listOf(
        ServiceReport(ServiceKind.INTERNET, ServiceFinding.WORKS),
        ServiceReport(ServiceKind.PLAYLIST, ServiceFinding.PLAYLIST_REFUSED, sourceId = 7, name = "Mine"),
        ServiceReport(ServiceKind.GUIDE, ServiceFinding.GUIDE_OLD, guides = listOf(3), days = 5),
        ServiceReport(ServiceKind.FILM_INFO, ServiceFinding.NO_FILM_INFO),
        ServiceReport(ServiceKind.TRAILERS, ServiceFinding.WORKS),
        ServiceReport(ServiceKind.SUBTITLES, ServiceFinding.NO_SUBTITLE_ACCOUNT),
        ServiceReport(ServiceKind.SKIPS, ServiceFinding.WORKS),
        ServiceReport(ServiceKind.STORAGE, ServiceFinding.STORAGE_LOW, freeBytes = 1024),
    ).inOrder()

    @Test
    fun `every service is on the page with its badge and reason`() {
        show(ServicesUi(found), row = "services")
        row("Check").assertIsFocused()
        for (title in listOf("Internet", "Mine", "TV guide", "Film information", "Trailers", "OpenSubtitles account", "Skip intro & credits", "Storage")) {
            assertTrue(title, rule.onAllNodes(hasText(title, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        }
        rule.onAllNodes(says("Works"), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasContentDescription("Works"), useUnmergedTree = true).assertCountEquals(3)
        rule.onAllNodes(says("Problem"), useUnmergedTree = true).assertCountEquals(3)
        rule.onAllNodes(says("Not set up"), useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodes(says("login refused"), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(says("not updated for 5 days"), useUnmergedTree = true).assertCountEquals(1)
        rule.runOnIdle { state.focus("service_guide_0") }
        settle()
        row("TV guide").assertIsFocused()
        rule.onAllNodes(hasText("Wrong programs may show under the channels.", substring = true), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `a working service does nothing and says so`() {
        show(ServicesUi(listOf(ServiceReport(ServiceKind.INTERNET, ServiceFinding.WORKS))), row = "service_internet_0")
        row("Internet").assertIsFocused()
        rule.onAllNodes(says("This service answered. You do not have to do anything."), useUnmergedTree = true).assertCountEquals(1)
        click("Internet")
        assertTrue(done.isEmpty())
    }

    @Test
    fun `OK repairs or checks again from the result page`() {
        val reports = listOf(
            ServiceReport(ServiceKind.PLAYLIST, ServiceFinding.PLAYLIST_ENDED, sourceId = 7, name = "Mine"),
            ServiceReport(ServiceKind.GUIDE, ServiceFinding.GUIDE_OLD, guides = listOf(3), days = 5),
            ServiceReport(ServiceKind.SUBTITLES, ServiceFinding.NO_SUBTITLE_ACCOUNT),
        ).inOrder()
        show(ServicesUi(reports))
        click("Mine")
        click("TV guide")
        click("OpenSubtitles account")
        assertEquals(
            listOf("check", "${ServiceFix.REFRESH_GUIDE} service_guide_0", "${ServiceFix.SUBTITLE_ACCOUNT} service_subtitles_0"),
            done,
        )
    }

    @Test
    fun `an update of the guide is not started twice on the result page`() {
        val reports = listOf(ServiceReport(ServiceKind.GUIDE, ServiceFinding.GUIDE_OLD, guides = listOf(3), days = 5))
        show(ServicesUi(reports, updatingGuide = true))
        rule.onAllNodes(hasText("Updating…", substring = true), useUnmergedTree = true).assertCountEquals(1)
        click("TV guide")
        assertTrue(done.isEmpty())
    }

    @Test
    fun `the check runs from its row and not while it runs`() {
        show(ServicesUi())
        row("Check").assertIsFocused()
        click("Check")
        rule.runOnIdle { ui = ui.copy(running = true) }
        settle()
        rule.onAllNodes(says("Checking…"), useUnmergedTree = true).assertCountEquals(1)
        click("Check")
        assertEquals(listOf("check"), done)
    }

    /** The list puts problems first, so a repaired service moves; OK must not land on its neighbour. */
    @Test
    fun `the focus stays with a service that starts to work`() {
        val film = ServiceReport(ServiceKind.FILM_INFO, ServiceFinding.NO_FILM_INFO)
        show(ServicesUi(found), row = film.key)
        row("Film information").assertIsFocused()
        rule.runOnIdle { ui = ServicesUi(found.map { if (it.key == film.key) it.copy(finding = ServiceFinding.WORKS) else it }.inOrder()) }
        settle()
        row("Film information").assertIsFocused()
        assertEquals(film.key, state.row)
        row("Film information").assertIsDisplayed()
    }

    @Test
    fun `Back leaves the result page`() {
        show(ServicesUi())
        rule.runOnIdle { back.onBackPressed() }
        settle()
        assertEquals(listOf("back"), done)
    }
}
