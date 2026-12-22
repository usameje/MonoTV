package tv.own.owntv.features.live.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.components.MonoCountBadge
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The category list with what the view model says about it. */
@Composable
internal fun LiveListColumn(state: LivePageState, modifier: Modifier) {
    val items by state.liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    val query by state.liveVm.searchQuery.collectAsStateWithLifecycle()
    val ordered = remember(items) { liveListOrder(items) }
    LiveCategoryList(ordered, selectedKey, query, state.list, rememberChPaging(), state.listActions, modifier)
}

/** The chosen list's name. */
@Composable
private fun selectedLabel(state: LivePageState): CategoryLabel {
    val items by state.liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    return items.firstOrNull { it.key == selectedKey }?.let { monoCategoryLabel(it) } ?: CategoryLabel(stringResource(R.string.content_category_all_channels))
}

/** The list's name and size, and the way to the timetable. */
@Composable
internal fun LiveContentHeader(state: LivePageState) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val sealed by state.liveVm.selectedSealed.collectAsStateWithLifecycle()
    val count by state.liveVm.count.collectAsStateWithLifecycle()
    val query by state.liveVm.searchQuery.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().padding(bottom = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            MonoCategoryName(
                label = selectedLabel(state),
                style = MonoThemeTokens.typography.heading,
                color = colors.onBackground,
                detailColor = colors.onSurfaceMuted,
                modifier = Modifier.weight(1f, fill = false),
            )
            // How many channels a closed category holds is the lock's business, and a search shows only some.
            if (!sealed && count > 0 && query.isBlank()) MonoCountBadge(count, focused = false)
        }
        PillButton(
            text = stringResource(R.string.content_epg_title),
            onClick = state::openGuide,
            translucent = true,
            leadingIcon = { OwnTVIcon(OwnTVIcon.EPG, it, Modifier.size(15.dp)) },
            modifier = Modifier.focusRequester(state.guideButton).guideButtonKeys(state),
        )
    }
}

@Composable
private fun Modifier.guideButtonKeys(state: LivePageState): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val action: () -> Unit = when (e.key) {
            Key.DirectionUp -> fun() { state.buttons.request() }
            Key.DirectionDown -> state::enterCards
            else -> when (e.key.horizontalDirection(layoutDirection)) {
                HorizontalDirection.START -> state::toList
                HorizontalDirection.END -> ({})
                null -> return@onPreviewKeyEvent false
            }
        }
        if (e.type == KeyEventType.KeyDown) action()
        true
    }
}

/** The cards of the chosen list, or what stands in their place. */
@Composable
internal fun LiveContentArea(state: LivePageState, modifier: Modifier) {
    val liveVm = state.liveVm
    val selectedKey by liveVm.selectedKey.collectAsStateWithLifecycle()
    val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
    val noPlaylist by liveVm.noPlaylist.collectAsStateWithLifecycle()
    val query by liveVm.searchQuery.collectAsStateWithLifecycle()
    val rows = rememberLiveRows(liveVm, selectedKey, state.fit.columns)
    val content = LiveContent.of(noPlaylist, sealed, rows.count, rows.loading, query.isNotBlank())
    SideEffect {
        state.port.rows = rows
        state.content = content
    }
    ListChangeEffect(state, rows)
    LiveNowInfoEffect(liveVm, rows, state.slot)
    Box(modifier) {
        when (content) {
            LiveContent.CARDS -> LiveChannelGrid(rows, state.slot, state.fit, rememberChPaging(), state.exits, Modifier.fillMaxSize())
            LiveContent.LOADING -> LiveGridSkeleton(state.fit)
            else -> LiveStateMessage(
                content = content,
                category = monoCategoryText(selectedLabel(state)),
                query = query,
                button = state.stateButton,
                exits = state.exits,
                onEnterPin = state::enterPin,
                onSearch = { state.overlay.filterDialogOpen = true },
                onAddPlaylist = { state.host.onAddPlaylist() },
            )
        }
    }
}

/** Another list starts at its own place, and the card focus is on is remembered for the way back. */
@Composable
private fun ListChangeEffect(state: LivePageState, rows: LiveRows) {
    var shown by remember(state) { mutableStateOf(rows.key) }
    LaunchedEffect(rows.key) {
        if (rows.key == shown) return@LaunchedEffect
        shown = rows.key
        state.listChanged(rows.key)
        runCatching { state.cards.grid.scrollToItem(state.page.memory.at(rows.key)?.index ?: 0) }
    }
    LaunchedEffect(rows, state) {
        snapshotFlow { state.cards.latest }.collect { focus ->
            if (focus != null && rows.at(state.cards.index)?.id == focus.channel.id) {
                state.page.memory.note(rows.key, focus.channel.id, state.cards.index)
            }
        }
    }
    LaunchedEffect(rows.key, rows.count > 0) { if (rows.count > 0) LivePerf.rowsShown(rows.key, rows.count) }
}
