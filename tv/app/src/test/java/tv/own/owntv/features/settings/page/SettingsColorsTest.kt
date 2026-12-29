package tv.own.owntv.features.settings.page

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import java.time.Duration

/** The colours page shows the theme under the focus, and only OK takes it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsColorsTest {
    @get:Rule val rule = createComposeRule()
    private val chosen = mutableListOf<MonoThemeId>()
    private var closed = 0
    private lateinit var back: OnBackPressedDispatcher

    @Before
    fun show() {
        rule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            MonoTheme(MonoFormFactor.TV, MonoThemeId.VIOLET) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard, LocalSettledPanel provides true) {
                    SettingsColors(MonoThemeId.VIOLET, onChoose = { chosen += it }, onClose = { closed++ })
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `it opens on the theme in use, and the focus alone shows another without taking it`() {
        row("Violet").assertIsFocused()
        preview(MonoThemeId.VIOLET)
        listOf("Emerald" to MonoThemeId.EMERALD, "Amber" to MonoThemeId.AMBER, "Rose" to MonoThemeId.ROSE).forEach { (name, id) ->
            row(name).performSemanticsAction(SemanticsActions.RequestFocus)
            rule.waitForIdle()
            row(name).assertIsFocused()
            preview(id)
        }
        assertEquals(emptyList<MonoThemeId>(), chosen)
        rule.runOnIdle { back.onBackPressed() }
        rule.waitForIdle()
        assertEquals(emptyList<MonoThemeId>(), chosen)
        assertEquals(1, closed)
    }

    @Test
    fun `OK takes the theme under the focus and closes`() {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        row("Amber").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf(MonoThemeId.AMBER), chosen)
        assertEquals(1, closed)
    }

    private fun row(name: String): SemanticsNodeInteraction = rule.onNode(hasText(name, substring = true) and hasClickAction())

    private fun preview(id: MonoThemeId) = rule.onNodeWithTag("colors_preview_${id.slug}").assertExists()

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
