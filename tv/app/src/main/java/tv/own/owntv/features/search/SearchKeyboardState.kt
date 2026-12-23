package tv.own.owntv.features.search

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts

/** The focus targets of one search keyboard and the text field over it. */
@Stable
internal class SearchKeyboardFocus {
    val fieldFocus = FocusRequester()
    val topRowKeyFocus = FocusRequester()
    val firstKeyFocus = FocusRequester()
    val switchLangFocus = FocusRequester()
    val keyboardGroupFocus = FocusRequester()
    var lastKeyboardFocus: FocusRequester = firstKeyFocus
}

/** A layout picked by hand, and the app language it was picked in. */
internal data class PickedLayout(val layout: SearchKeyboardLayout, val language: String)

/** The last pick wins while the app language stays; a new app language brings its own layout. */
internal fun keyboardLayoutFor(picked: PickedLayout?, language: String): SearchKeyboardLayout =
    picked?.takeIf { it.language == language }?.layout ?: SearchKeyboardLayouts.defaultForLanguage(language)

/** Reads back what was stored; a layout this version does not know counts as no pick. */
internal fun pickedLayoutOf(layout: String?, language: String?): PickedLayout? {
    val known = SearchKeyboardLayout.entries.firstOrNull { it.name == layout } ?: return null
    return language?.let { PickedLayout(known, it) }
}

/** The one layout memory of the Search page and every search window. */
@Stable
internal class SearchLayoutStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var picked by mutableStateOf(pickedLayoutOf(prefs.getString(LAYOUT, null), prefs.getString(LANGUAGE, null)))

    fun layoutFor(language: String): SearchKeyboardLayout = keyboardLayoutFor(picked, language)

    fun pick(layout: SearchKeyboardLayout, language: String) {
        picked = PickedLayout(layout, language)
        prefs.edit().putString(LAYOUT, layout.name).putString(LANGUAGE, language).apply()
    }

    private companion object {
        const val PREFS = "mono_search_keyboard"
        const val LAYOUT = "layout"
        const val LANGUAGE = "language"
    }
}

/** The layout a keyboard shows and its language picker; [Picker] draws the picker while it is open. */
@Stable
internal class SearchLayoutChoice(private val store: SearchLayoutStore, private val language: String) {
    val layout: SearchKeyboardLayout get() = store.layoutFor(language)
    private var picking by mutableStateOf(false)

    fun openPicker() { picking = true }

    /** Focus goes back to the language key. */
    @Composable
    fun Picker(focus: SearchKeyboardFocus) {
        val scope = rememberCoroutineScope()
        if (!picking) return
        val close: () -> Unit = {
            picking = false
            scope.launch { withFrameNanos { }; runCatching { focus.switchLangFocus.requestFocus() } }
        }
        SearchKeyboardLayoutPickerPopup(layout, { store.pick(it, language); close() }, close)
    }
}

@Composable
internal fun rememberSearchLayoutChoice(): SearchLayoutChoice {
    val store = koinInject<SearchLayoutStore>()
    val language = LocalConfiguration.current.locales[0].language
    return remember(store, language) { SearchLayoutChoice(store, language) }
}
