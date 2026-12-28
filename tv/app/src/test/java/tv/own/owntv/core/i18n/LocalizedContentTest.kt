package tv.own.owntv.core.i18n

import android.app.Application
import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.theme.LocalAnimationLevel

/** Arabic and English back and forth: the same activity, the same page state, the same focus. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-w1185dp-h667dp-xhdpi", application = Application::class)
class LocalizedContentTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val locale = Locale.getDefault()
    private lateinit var store: LocaleStore
    private val row = FocusRequester()
    private var pages = 0
    private lateinit var input: InputModeManager
    private var direction = LayoutDirection.Ltr

    @Before fun start() {
        val prefs = app.getSharedPreferences("language_in_place", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        store = LocaleStore.overPreferences(prefs, app)
        runBlocking { store.set("en-GB") }
    }

    @After fun end() = Locale.setDefault(locale)

    @Test fun arabicAndEnglishChangeInPlace() = changesInPlace(AnimationLevel.FULL)

    @Test fun withoutAnimationsToo() = changesInPlace(AnimationLevel.OFF)

    private fun changesInPlace(level: AnimationLevel) {
        val first = rule.activity
        show(level)
        listOf("ar" to LayoutDirection.Rtl, "en-GB" to LayoutDirection.Ltr, "ar" to LayoutDirection.Rtl).forEach { (tag, wanted) ->
            choose(tag)
            assertSame("the activity must live on", first, rule.activity)
            assertEquals("the page must keep its state", 1, pages)
            assertEquals(wanted, direction)
            assertEquals(if (wanted == LayoutDirection.Rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR, first.window.decorView.layoutDirection)
            rule.onNodeWithTag("text", useUnmergedTree = true).assertTextEquals(text(tag))
            rule.onNodeWithTag("row").assertIsFocused()
        }
    }

    @Test fun activityResourcesFollowTheLanguage() {
        val activity = rule.activity
        val language = ActivityLanguage(activity.baseContext, store)
        val own = activity.resources
        assertSame(own, language.resources(own))
        runBlocking { store.set("ar") }
        val arabic = language.resources(own)
        assertEquals(text("ar"), arabic.getString(R.string.settings_language))
        assertSame("made once per language", arabic, language.resources(own))
        runBlocking { store.set("en-GB") }
        assertSame(own, language.resources(own))
    }

    private fun show(level: AnimationLevel) {
        rule.setContent {
            input = LocalInputModeManager.current
            CompositionLocalProvider(LocalAnimationLevel provides level) {
                LocalizedContent(store) {
                    remember { pages++ }
                    direction = LocalLayoutDirection.current
                    Column {
                        Box(Modifier.size(100.dp).clickable {})
                        Box(Modifier.testTag("row").focusRequester(row).size(100.dp).clickable {}) {
                            BasicText(stringResource(R.string.settings_language), Modifier.testTag("text"))
                        }
                    }
                }
            }
        }
        rule.runOnIdle { input.requestInputMode(InputMode.Keyboard); row.requestFocus() }
    }

    private fun choose(tag: String) {
        rule.runOnIdle { runBlocking { store.set(tag) } }
        rule.waitForIdle()
    }

    private fun text(tag: String) = AppLocale.wrap(app, tag).getString(R.string.settings_language)
}
