package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.settings.page.SettingsExplanation
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsExplanationFactsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `explanation shows each fact label and value`() {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) {
                    SettingsExplanation(
                        icon = OwnTVIcon.PLAYLIST,
                        title = "Main Playlist",
                        text = "OK opens what you can do with this playlist.",
                        facts = listOf(
                            SettingFact(OwnTVIcon.LIVE_TV, "Channels", "1,707"),
                            SettingFact(OwnTVIcon.CALENDAR, "Expires", "31 Dec 2026"),
                        ),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(hasText("Channels", substring = true)).assertIsDisplayed()
        rule.onNode(hasText("1,707", substring = true)).assertIsDisplayed()
        rule.onNode(hasText("Expires", substring = true)).assertIsDisplayed()
        rule.onNode(hasText("31 Dec 2026", substring = true)).assertIsDisplayed()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
