package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.core.sports.GoalAlerts
import tv.own.owntv.features.sports.GoalAlertsRows
import tv.own.owntv.features.sports.formatChannelsCount
import tv.own.owntv.features.sports.formatLeaguesChosen
import tv.own.owntv.features.sports.formatTeamsCount
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SportsSettingsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `turning goal alerts off disables children and keeps stored values`() {
        var alerts by mutableStateOf(GoalAlerts(enabled = true, myTeams = true, followedLeagues = true))
        show { Column { GoalAlertsRows(alerts) { change -> alerts = change(alerts) } } }

        rule.onNode(hasText("Alert me about", substring = true)).assertExists()
        rule.onNode(hasText("My teams", substring = true) and hasClickAction()).assertIsEnabled()
        rule.onNode(hasText("Followed leagues", substring = true) and hasClickAction()).assertIsEnabled()

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Goal alerts", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertFalse(alerts.enabled)
        assertTrue(alerts.myTeams)
        assertTrue(alerts.followedLeagues)
        rule.onNode(hasText("My teams", substring = true) and hasClickAction()).assertIsNotEnabled()
        rule.onNode(hasText("Followed leagues", substring = true) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "en-w1185dp-h667dp-xhdpi")
    fun `chosen counts in English for 0, 1, 2 and 5 use words and ASCII digits`() {
        val res = RuntimeEnvironment.getApplication().resources
        val leagues = listOf(0, 1, 2, 5).map { formatLeaguesChosen(res, it, 40) }
        val teams = listOf(0, 1, 2, 5).map { formatTeamsCount(res, it) }
        val channels = listOf(0, 1, 2, 5).map { formatChannelsCount(res, it) }

        assertEquals(listOf("None", "1 of 40 chosen", "2 of 40 chosen", "5 of 40 chosen"), leagues)
        assertEquals(listOf("None", "1 team", "2 teams", "5 teams"), teams)
        assertEquals(listOf("None", "1 channel", "2 channels", "5 channels"), channels)
        (leagues + teams + channels).forEach { assertAsciiDigits(it) }
    }

    @Test
    @Config(qualifiers = "ar-w1185dp-h667dp-xhdpi")
    fun `chosen counts in Arabic for 0, 1, 2 and 5 use words and ASCII digits`() {
        val res = RuntimeEnvironment.getApplication().resources
        val leagues = listOf(0, 1, 2, 5).map { formatLeaguesChosen(res, it, 40) }
        val teams = listOf(0, 1, 2, 5).map { formatTeamsCount(res, it) }
        val channels = listOf(0, 1, 2, 5).map { formatChannelsCount(res, it) }

        assertEquals(listOf("لا شيء", "تم اختيار 1 من 40", "تم اختيار 2 من 40", "تم اختيار 5 من 40"), leagues)
        assertEquals(listOf("لا شيء", "فريق واحد", "فريقان", "5 فرق"), teams)
        assertEquals(listOf("لا شيء", "قناة واحدة: 1", "قناتان: 2", "5 قنوات"), channels)
        (leagues + teams + channels).forEach { assertAsciiDigits(it) }
    }

    private fun assertAsciiDigits(text: String) {
        assertTrue("Expected ASCII digits only in: $text", text.none { it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' })
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) { CompositionLocalProvider(LocalInputModeManager provides Keyboard) { content() } }
        }
        rule.waitForIdle()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
