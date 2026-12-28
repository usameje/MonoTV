package tv.own.owntv.features.shell.mono

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.features.library.rememberLibraryTop
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.SideMenu
import tv.own.owntv.ui.components.mono.SideMenuItem
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Library's pages as a [SideMenu] in the middle of the screen's height. It stays where it is whatever the page beside it holds. */
@Composable
internal fun LibraryMenu(
    pages: List<LibraryPage>,
    open: LibraryPage?,
    focus: MonoFocus,
    openRow: FocusRequester,
    onOpen: (LibraryPage) -> Unit,
    onInto: (LibraryPage) -> Unit,
    /** The user moves on along the menu. */
    onStep: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SideMenu(
        items = pages.map { SideMenuItem(it, stringResource(it.label), it.icon) },
        open = open,
        openRow = openRow,
        onOpen = onOpen,
        onInto = onInto,
        onUp = onUp,
        modifier = modifier
            .padding(start = MonoThemeTokens.spacing.tvSafeHorizontal)
            // The same room above and below is the middle of the screen, and a tall menu still ends under the bar.
            .fillMaxHeight()
            .padding(vertical = rememberLibraryTop())
            .wrapContentHeight(Alignment.CenterVertically)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionUp || e.key == Key.DirectionDown)) onStep()
                false
            }
            .onFocusChanged {
                focus.menu = it.hasFocus
                if (it.hasFocus) {
                    focus.held = true
                    focus.onMenu = true
                }
            },
    )
}

/** A Library page's name. */
private val LibraryPage.label: Int
    get() = when (this) {
        LibraryPage.FAVOURITES -> R.string.browse_row_my_list
        LibraryPage.HISTORY -> R.string.content_category_history
        LibraryPage.DOWNLOADS -> R.string.common_nav_downloads
        LibraryPage.RECORDINGS -> R.string.recording_title
        LibraryPage.FILES -> R.string.files_title
    }

private val LibraryPage.icon: OwnTVIcon
    get() = when (this) {
        LibraryPage.FAVOURITES -> OwnTVIcon.FAVORITE
        LibraryPage.HISTORY -> OwnTVIcon.HISTORY
        LibraryPage.DOWNLOADS -> OwnTVIcon.DOWNLOADS
        LibraryPage.RECORDINGS -> OwnTVIcon.RECORDINGS
        LibraryPage.FILES -> OwnTVIcon.FOLDER
    }
