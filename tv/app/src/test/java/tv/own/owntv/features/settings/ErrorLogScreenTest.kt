package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.PlayerFailureReason
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ErrorLogScreenTest {
    @get:Rule val rule = createComposeRule()

    private val accountError = PlaybackErrorLog.Entry(
        atMs = 0L,
        engine = "exo",
        live = false,
        reason = PlayerFailureReason.HTTP_401,
        spec = null,
        raw = "http 401 raw detail",
        model = "TestModel",
        android = "Android 14",
    )
    private val networkEvent = PlaybackErrorLog.Entry(
        atMs = 1_000L,
        engine = "exo",
        live = true,
        reason = PlayerFailureReason.NETWORK,
        spec = null,
        raw = "network raw detail",
        model = "TestModel",
        android = "Android 14",
        kind = PlaybackErrorLog.Kind.EVENT,
    )

    @Test
    fun `a row shows its badge and opens and closes its details with OK`() {
        show(accountError)
        rule.onAllNodes(hasText("Error", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("The provider did not accept the account", substring = true), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("http 401 raw detail", substring = true), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("TestModel", substring = true), useUnmergedTree = true).assertCountEquals(0)
        click("Provider rejected your login")
        rule.onAllNodes(hasText("The provider did not accept the account", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("http 401 raw detail", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("TestModel", substring = true), useUnmergedTree = true).assertCountEquals(1)
        click("Provider rejected your login")
        rule.onAllNodes(hasText("The provider did not accept the account", substring = true), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("http 401 raw detail", substring = true), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("TestModel", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `opening another row closes the first`() {
        show(accountError, networkEvent)
        click("Provider rejected your login")
        rule.onAllNodes(hasText("The provider did not accept the account", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("The provider could not be reached", substring = true), useUnmergedTree = true).assertCountEquals(0)
        click("Network problem reaching the provider")
        rule.onAllNodes(hasText("The provider could not be reached", substring = true), useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodes(hasText("The provider did not accept the account", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    private fun show(vararg entries: PlaybackErrorLog.Entry) {
        val list = entries.toList()
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) {
                    Column { ErrorLogRows(list) }
                }
            }
        }
        rule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
    }

    private fun click(title: String) {
        rule.onNode(hasText(title, substring = true) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
