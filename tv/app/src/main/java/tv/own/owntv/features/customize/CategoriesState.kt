package tv.own.owntv.features.customize

import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import tv.own.owntv.R
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.library.LibraryListState
import tv.own.owntv.ui.components.OwnTVIcon

/** The places of the page's menu: a section's categories, or everything that is hidden. */
internal enum class CategoriesPlace(@StringRes val title: Int, val icon: OwnTVIcon, val type: MediaType?) {
    LIVE(R.string.settings_live_tv, OwnTVIcon.LIVE_TV, MediaType.LIVE),
    MOVIES(R.string.settings_movies, OwnTVIcon.MOVIES, MediaType.MOVIE),
    SERIES(R.string.settings_series, OwnTVIcon.SERIES, MediaType.SERIES),
    HIDDEN(R.string.settings_customize_hidden, OwnTVIcon.EYE_OFF, null),
}

/** What is open over the page. Those of one category hold its key. */
internal sealed interface CategoriesPanel {
    data class Actions(val key: String) : CategoriesPanel
    data class Rename(val key: String) : CategoriesPanel
    data class Delete(val key: String) : CategoriesPanel

    /** What to do with the categories from the first chosen one to [last]. */
    data class Several(val last: String) : CategoriesPanel
    data object Create : CategoriesPanel
    data object Order : CategoriesPanel
    data object FromProvider : CategoriesPanel
    data object More : CategoriesPanel
    data object Restore : CategoriesPanel
    data class CheckPin(val next: PinEdit) : CategoriesPanel
    data class EditPin(val edit: PinEdit) : CategoriesPanel
}

internal enum class PinEdit { SET, CHANGE, REMOVE }

/** Where the user is on the page. */
@Stable
internal class CategoriesState(place: CategoriesPlace) {
    var place by mutableStateOf(place)
        private set

    /** The line with the focus, or the one it left last. */
    var row by mutableStateOf<String?>(null)
    var panel by mutableStateOf<CategoriesPanel?>(null)
        private set

    /** The line the focus is on its way to, "" for the first one; null when it is where it should be. */
    var restore by mutableStateOf<String?>("")
    var list by mutableStateOf(LibraryListState())
        private set
    var inRows by mutableStateOf(false)
    val menu = FocusRequester()

    /** Moves the focus into the lines; set by the list. */
    var entry: (() -> Boolean)? = null

    fun show(next: CategoriesPlace) {
        if (next == place) return
        place = next
        row = null
        list = LibraryListState()
    }

    /** [show], and the focus goes from the menu into the lines. */
    fun enter(next: CategoriesPlace) {
        show(next)
        restore = row.orEmpty()
    }

    fun open(next: CategoriesPanel) { panel = next }

    /** Back on the page, on the line that opened the panel. */
    fun close() {
        panel = null
        restore = row.orEmpty()
    }

    fun enterPage(): Boolean {
        if (restore != null || panel != null) return true
        if (inRows && entry?.invoke() == true) return true
        return runCatching { menu.requestFocus() }.getOrDefault(false)
    }
}
