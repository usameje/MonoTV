package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.settings.page.BadgeTone
import tv.own.owntv.features.settings.page.SettingsBadge
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsBadgeTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `a narrow row with a long title still shows its badge`() {
        show {
            Box(Modifier.width(260.dp)) {
                SettingsInnerRow(
                    icon = OwnTVIcon.PLAYLIST,
                    title = "A very long playlist name that wraps and gets cut off before the end of the row",
                    line = null,
                    value = null,
                    onClick = {},
                    badge = SettingsBadge("Default", BadgeTone.ACCENT),
                )
            }
        }
        rule.onNode(hasText("Default", substring = true), useUnmergedTree = true).assertIsDisplayed()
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
