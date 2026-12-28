package tv.own.owntv.features.shell.mono

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.features.library.LibraryTools
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Library's pages as pills under the top bar, and at the far end the one tool of the page on show. Down goes into
 * the page ([onDown]), Up to the bar ([onUp]); coming up from the page lands on the open page's pill ([chosenPill]).
 */
@Composable
internal fun LibraryPills(
    pages: List<LibraryPage>,
    open: LibraryPage?,
    tools: LibraryTools,
    focus: MonoFocus,
    chosenPill: FocusRequester,
    onOpen: (LibraryPage) -> Unit,
    onDown: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.tvSafeHorizontal)
            .onFocusChanged {
                focus.pills = it.hasFocus
                if (it.hasFocus) {
                    focus.held = true
                    focus.onPills = true
                }
            }
            .onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionDown && e.key != Key.DirectionUp) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    if (e.key == Key.DirectionDown) onDown() else onUp()
                }
                true
            }
            .focusProperties { onEnter = { runCatching { chosenPill.requestFocus() } } }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            pages.forEach { page ->
                val chosen = page == open
                MonoVodToolbarPill(
                    label = stringResource(page.label),
                    icon = page.icon,
                    onClick = { if (!chosen) onOpen(page) },
                    marked = chosen,
                    modifier = if (chosen) Modifier.focusRequester(chosenPill) else Modifier,
                )
            }
        }
        tools.tool?.let { tool ->
            tool.note?.let {
                MonoText(it, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1)
            }
            MonoVodToolbarPill(label = tool.label, icon = tool.icon, onClick = tool.onClick)
        }
    }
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
