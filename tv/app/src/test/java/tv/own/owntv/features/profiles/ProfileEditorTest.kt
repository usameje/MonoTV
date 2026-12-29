package tv.own.owntv.features.profiles

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ProfileEditorTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `save is disabled for a blank name and the form has no system text field`() {
        show {
            ProfileEditorDialog(
                initial = null,
                onConfirm = { _, _, _, _, _, _ -> },
                onDismiss = {},
            )
        }

        rule.onNode(hasText("Save", substring = true) and hasClickAction()).assertIsNotEnabled()
        val textFields = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetText),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        assertTrue(textFields.isEmpty())
    }

    @Test
    fun `save is disabled when the name is already taken`() {
        show {
            ProfileEditorDialog(
                initial = ProfileEntity(id = 1, name = "Alex", avatarColor = 0),
                onConfirm = { _, _, _, _, _, _ -> },
                onDismiss = {},
                takenNames = setOf("alex"),
            )
        }

        rule.onNode(hasText("This name is already taken", substring = true)).assertExists()
        rule.onNode(hasText("Save", substring = true) and hasClickAction()).assertIsNotEnabled()
    }

    /** The lock's contract: null keeps the stored PIN. */
    @Test
    fun `saving without touching the PIN keeps the stored one`() {
        val saved = mutableListOf<String?>()
        show {
            ProfileEditorDialog(
                initial = ProfileEntity(id = 1, name = "Alex", avatarColor = 0, pinHash = "stored"),
                onConfirm = { _, _, _, pin, _, _ -> saved += pin },
                onDismiss = {},
            )
        }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Save", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf<String?>(null), saved)
    }

    /** Cancel must leave the stored picture alone, so a chosen avatar only asks for its removal on Save. */
    @Test
    fun `an avatar takes the place of the own picture only on save`() {
        val dropped = mutableListOf<Boolean>()
        var cleared = 0
        show {
            ProfileEditorDialog(
                initial = ProfileEntity(id = 1, name = "Alex", avatarColor = 0, avatarPath = "/none/own.png"),
                onConfirm = { _, _, _, _, _, drop -> dropped += drop },
                onDismiss = {},
                customPath = "/none/own.png",
                onClearPicture = { cleared++ },
            )
        }
        press(hasText("Avatar", substring = true))
        press(hasContentDescription("Choose your avatar 4"))
        assertEquals(0, cleared)
        assertEquals(emptyList<Boolean>(), dropped)
        press(hasText("Save", substring = true))
        assertEquals(0, cleared)
        assertEquals(listOf(true), dropped)
    }

    private fun press(what: SemanticsMatcher) {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(what and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) { content() }
            }
        }
        rule.waitForIdle()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
