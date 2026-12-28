package tv.own.owntv.features.shell.mono

import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.R
import tv.own.owntv.features.library.LibraryTool
import tv.own.owntv.features.library.LibraryTools
import tv.own.owntv.features.library.rememberLibraryPillsTop
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.components.mono.TabBarWeather
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Library's pills as drawn under the top bar: every one has its name, and nothing touches the bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LibraryPillsTest {
    @get:Rule val rule = createComposeRule()

    /** In a language with longer names the pills scroll, so they need not all [fit] beside the page's own one. */
    private fun check(language: String, fit: Boolean = false) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val locale = Locale.forLanguageTag(language)
        val context = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(locale) })
        val direction = if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
        val tools = LibraryTools().apply {
            put(this, LibraryTool(context.getString(R.string.settings_clear_history), OwnTVIcon.TRASH, note = null) {})
        }
        val focus = MonoFocus()
        val chosenPill = FocusRequester()
        rule.setContent {
            CompositionLocalProvider(
                LocalContext provides context, LocalConfiguration provides context.resources.configuration,
                LocalResources provides context.resources, LocalLayoutDirection provides direction,
            ) {
                MonoTheme(MonoFormFactor.TV) {
                    Box(Modifier.fillMaxSize()) {
                        TabBar(
                            tabs = listOf("Library"), selected = 0, onSelect = {}, searchLabel = "Search", onSearch = {},
                            profileLabel = "Profile", onProfile = {}, clock = { "2:42 PM" },
                            modifier = Modifier.padding(top = MonoThemeTokens.spacing.tvSafeVertical).testTag("bar"),
                            weather = { TabBarWeather(OwnTVIcon.SUN, "10°", "10° North") },
                        )
                        LibraryPills(
                            LibraryPage.entries, LibraryPage.HISTORY, tools, focus, chosenPill, {}, {}, {},
                            Modifier.padding(top = rememberLibraryPillsTop()).testTag("pills"),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        fun place(text: String): Rect = rule.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode().let {
            Rect(it.positionInRoot, it.size.toSize())
        }
        val names = listOf(
            R.string.browse_row_my_list, R.string.content_category_history, R.string.common_nav_downloads,
            R.string.recording_title, R.string.files_title,
        ).map(context::getString)
        val places = names.map(::place)
        val clear = place(context.getString(R.string.settings_clear_history))
        places.forEachIndexed { at, it -> assertTrue("${names[at]} is readable: $it", it.width >= 20 * 2) }
        if (fit) assertTrue("all of them before the last pill", places.none { if (direction == LayoutDirection.Rtl) it.left < clear.right else it.right > clear.left })
        fun part(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val gap = part("pills").top - part("bar").bottom
        assertTrue("room under the bar: $gap", gap >= 16 * 2)
    }

    @Test fun english() = check("en", fit = true)
    @Test fun arabic() = check("ar", fit = true)
    @Test fun german() = check("de")
    @Test fun french() = check("fr")
    @Test fun malayalam() = check("ml")
}
