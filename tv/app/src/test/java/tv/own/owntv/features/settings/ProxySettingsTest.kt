package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.ui.components.mono.LocalPanelRows
import tv.own.owntv.core.network.ProxyConfig
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ProxySettingsTest {
    @get:Rule val rule = createComposeRule()

    private val dependentRows = listOf("Host", "Port", "Username (optional)", "Password (optional)", "Test proxy")

    @Test
    fun `proxy off keeps rows enabled and toggling keeps stored host and port`() {
        val stored = ProxyConfig(enabled = false, host = "proxy.local", port = 8080, username = "alice", password = "secret-password")
        var saved: ProxyConfig? = null
        show {
            NetworkSettingsContent(
                config = stored,
                testState = SettingsViewModel.ProxyTestState.Idle,
                onSave = { on, host, port, user, pass -> saved = ProxyConfig(on, host, port, user, pass) },
                onTest = { _, _, _, _ -> },
                onBack = {},
            )
        }
        row("Use proxy").assertIsEnabled()
        dependentRows.forEach { row(it).assertIsEnabled() }
        assertFalse(stored.password in shownFields())

        // Rows ignore OK during the startup hold-guard window.
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        row("Use proxy").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertEquals(stored.copy(enabled = true), saved)
        dependentRows.forEach { row(it).assertIsEnabled() }
        val fieldsOn = shownFields()
        assertTrue("proxy.local" in fieldsOn)
        assertTrue("8080" in fieldsOn)
        assertFalse(stored.password in fieldsOn)

        row("Use proxy").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(stored.copy(enabled = false), saved)
        dependentRows.forEach { row(it).assertIsEnabled() }

        row("Use proxy").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        dependentRows.forEach { row(it).assertIsEnabled() }
        val fieldsBackOn = shownFields()
        assertTrue("proxy.local" in fieldsBackOn)
        assertTrue("8080" in fieldsBackOn)
        assertFalse(stored.password in fieldsBackOn)
    }

    @Test
    fun `saving a host while proxy is off keeps it off`() {
        val stored = ProxyConfig(enabled = false, host = "proxy.local", port = 8080, username = "alice", password = "secret-password")
        var saved: ProxyConfig? = null
        show {
            NetworkSettingsContent(
                config = stored,
                testState = SettingsViewModel.ProxyTestState.Idle,
                onSave = { on, host, port, user, pass -> saved = ProxyConfig(on, host, port, user, pass) },
                onTest = { _, _, _, _ -> },
                onBack = {},
            )
        }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        row("Host").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText), useUnmergedTree = true)[0]
            .performTextReplacement("new.local")
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText), useUnmergedTree = true)[0]
            .performImeAction()
        rule.waitForIdle()
        assertEquals(stored.copy(host = "new.local", enabled = false), saved)
    }

    @Test
    fun `empty proxy fields show not set instead of examples`() {
        show {
            NetworkSettingsContent(
                config = ProxyConfig(enabled = true),
                testState = SettingsViewModel.ProxyTestState.Idle,
                onSave = { _, _, _, _, _ -> },
                onTest = { _, _, _, _ -> },
                onBack = {},
            )
        }
        assertEquals(4, rule.onAllNodes(hasText("Not set", substring = true)).fetchSemanticsNodes().size)
        assertTrue(rule.onAllNodes(hasText("proxy.example.com", substring = true)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText("8080", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    private fun row(label: String) = rule.onNode(hasText(label, substring = true) and hasClickAction())

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) { CompositionLocalProvider(LocalInputModeManager provides Keyboard, LocalPanelRows provides true) { content() } }
        }
        rule.waitForIdle()
    }

    /** What the eye sees in the text fields. */
    private fun shownFields(): List<String> {
        rule.waitForIdle()
        return rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
