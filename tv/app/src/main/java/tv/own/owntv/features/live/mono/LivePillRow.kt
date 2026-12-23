package tv.own.owntv.features.live.mono

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A long query is cut here, so the category's name keeps its room. */
private val QUERY_MAX_WIDTH = 200.dp

/**
 * The one row above the cards and the guide: at the start Home, the category pill (it opens the picker, in the
 * guide it leads to the category list), Favourites and Recently watched, at the end the switch between the two views
 * and `Search`. The pill of what is on show is marked, wherever focus is.
 */
@Composable
internal fun LivePillRow(state: LivePageState, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val items by state.liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    val query by state.liveVm.searchQuery.collectAsStateWithLifecycle()
    val shown = remember(items) { LivePills.shown(items.map { it.key }) }
    val marked = if (state.atHome) LivePill.HOME else LivePills.of(selectedKey)
    SideEffect { state.pills.shown = shown }
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .onFocusChanged { state.pills.hasFocus = it.hasFocus }
            .pillKeys(state)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Pill(state, LivePill.HOME, stringResource(R.string.common_nav_home), OwnTVIcon.HOME, marked)
            // Measured after the others, so a long name gives way to them.
            CategoryPill(state, marked == LivePill.CATEGORY, searching = query.isNotBlank(), Modifier.weight(1f, fill = false).fillMaxHeight())
            if (LivePill.FAVORITES in shown) {
                Pill(state, LivePill.FAVORITES, stringResource(R.string.content_category_favorites), OwnTVIcon.FAVORITE, marked)
            }
            if (LivePill.RECENT in shown) {
                Pill(state, LivePill.RECENT, stringResource(R.string.content_category_recently_watched), OwnTVIcon.HISTORY, marked)
            }
        }
        Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            // On Home it leads to the other view than the one last used.
            val guide = state.page.view.guide
            Pill(state, LivePill.GUIDE, stringResource(if (guide) R.string.live_pill_channels else R.string.live_pill_guide), if (guide) OwnTVIcon.GRID else OwnTVIcon.EPG, marked)
            Pill(
                state, LivePill.SEARCH, query.trim().westernDigits().ifEmpty { stringResource(R.string.common_search) },
                OwnTVIcon.SEARCH, marked, Modifier.widthIn(max = QUERY_MAX_WIDTH),
            )
        }
    }
}

@Composable
private fun Pill(state: LivePageState, pill: LivePill, label: String, icon: OwnTVIcon, marked: LivePill, modifier: Modifier = Modifier) =
    MonoVodToolbarPill(
        label = label,
        icon = icon,
        onClick = { state.press(pill) },
        marked = pill == marked,
        modifier = modifier.fillMaxHeight().pillFocus(state.pills, pill),
    )

/** The category on show with its size; only `Categories` while Home, Favourites or Recently watched is on show. */
@Composable
private fun CategoryPill(state: LivePageState, marked: Boolean, searching: Boolean, modifier: Modifier) {
    val sealed by state.liveVm.selectedSealed.collectAsStateWithLifecycle()
    val count by state.liveVm.count.collectAsStateWithLifecycle()
    val category = if (marked) selectedLabel(state) else CategoryLabel(stringResource(R.string.content_category_browser_title))
    MonoVodToolbarPill(
        label = category.name.westernDigits(),
        badge = category.detail,
        icon = OwnTVIcon.LIST,
        trailingIcon = OwnTVIcon.CHEVRON_DOWN,
        // How many channels a closed category holds is the lock's business, and a search shows only some.
        count = count.takeIf { marked && !sealed && !searching && it > 0 },
        onClick = { state.press(LivePill.CATEGORY) },
        onLongClick = { if (marked) state.liveVm.railItems.value.firstOrNull { it.key == state.key }?.let(state::categoryMenu) },
        marked = marked,
        modifier = modifier.pillFocus(state.pills, LivePill.CATEGORY),
    )
}

/** Notes where [pill] stands, for the way up from the cards, and that focus is on it. */
@Composable
private fun Modifier.pillFocus(focus: LivePillFocus, pill: LivePill): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return focusRequester(focus.requester(pill))
        .onGloballyPositioned {
            val centre = it.boundsInRoot().center.x / it.findRootCoordinates().size.width.coerceAtLeast(1)
            focus.placed(pill, if (rtl) 1f - centre else centre)
        }
        .onFocusChanged { if (it.isFocused) focus.last = pill }
}

/** Up to the tabs, down into the cards or the guide, and along the row; past its ends a key does nothing. */
@Composable
private fun Modifier.pillKeys(state: LivePageState): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val action: () -> Unit = when (e.key) {
            Key.DirectionUp -> ({ state.host.onFocusBar() })
            Key.DirectionDown -> state::belowPills
            else -> {
                val way = e.key.horizontalDirection(layoutDirection) ?: return@onPreviewKeyEvent false
                ({
                    val pills = state.pills
                    LivePills.beside(pills.last, pills.shown, towardsEnd = way == HorizontalDirection.END)?.let(pills::request)
                })
            }
        }
        if (e.type == KeyEventType.KeyDown) action()
        true
    }
}
