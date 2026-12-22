package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.vod.mono.GridFit
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.softGridEdges
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** With the pill row's own 8dp, 12dp under the pills stay free of cards that are scrolled up. */
private val CLEAR_UNDER_PILLS = 4.dp

/** Where keys lead out of the grid: up from its first row, with the column, and to the start from the first card of a row. */
internal class LiveGridExits(val above: (column: Int) -> Unit, val start: () -> Unit)

/** The channels of a list as cards, the playlist's dividers as section titles across the grid. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveChannelGrid(
    rows: LiveRows,
    slot: LiveCardSlot,
    fit: GridFit,
    paging: MonoChPaging,
    exits: LiveGridExits,
    modifier: Modifier = Modifier,
) {
    val focus = slot.focus
    val gap = MonoThemeTokens.spacing.lg
    val layoutDirection = LocalLayoutDirection.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(fit.columns),
            state = focus.grid,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            // Room for the focused card to grow under the pills.
            contentPadding = PaddingValues(top = 8.dp, bottom = MonoThemeTokens.spacing.xl),
            modifier = modifier
                // `latest` is read so that a step without scrolling redraws the edges too.
                .softGridEdges(focus.grid, MonoThemeTokens.colors.background, clearTop = CLEAR_UNDER_PILLS) {
                    focus.index.takeIf { focus.latest != null && focus.inGrid }
                }
                .onFocusChanged { focus.inGrid = it.hasFocus }
                .chNavPaging(
                    enabled = paging.enabled,
                    upSkip = paging.upSkip * fit.columns,
                    downSkip = paging.downSkip * fit.columns,
                    isFocused = { focus.inGrid },
                    lastIndex = { rows.count - 1 },
                    currentTargetIndex = { focus.index },
                    onJumpToIndex = { focus.jump(rows.steps, it) },
                )
                .gridKeys(rows, slot, layoutDirection, exits),
        ) {
            val steps = rows.steps
            items(
                count = rows.count,
                key = rows.channels.itemKey { it.id },
                span = { GridItemSpan(if (steps.isHeading(it)) maxLineSpan else 1) },
                contentType = rows.channels.itemContentType { if (it.id in rows.headings) "live_heading" else "live_card" },
            ) { index ->
                val channel = rows.channels[index]
                val heading = channel?.let { rows.headings[it.id] }
                when {
                    channel == null -> LiveCardSkeleton(fit.cardWidth.dp)
                    heading != null -> MonoLiveHeadingRow(heading.title)
                    else -> LiveChannelCard(slot, channel, index, fit.cardWidth.dp)
                }
            }
        }
    }
}

/** The list is being read: cards in their real size, none of them to focus. */
@Composable
internal fun LiveGridSkeleton(fit: GridFit, modifier: Modifier = Modifier) {
    val gap = MonoThemeTokens.spacing.lg
    LazyVerticalGrid(
        columns = GridCells.Fixed(fit.columns),
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        contentPadding = PaddingValues(top = 8.dp),
        modifier = modifier.fillMaxSize(),
    ) { items(fit.columns * 3) { LiveCardSkeleton(fit.cardWidth.dp) } }
}

/** The arrows by [LiveGridSteps], not by the focus search: a heading or a short row never swallows one. */
private fun Modifier.gridKeys(rows: LiveRows, slot: LiveCardSlot, layoutDirection: LayoutDirection, exits: LiveGridExits): Modifier =
    onPreviewKeyEvent { e ->
        val move = when (e.key) {
            Key.DirectionUp -> GridMove.UP
            Key.DirectionDown -> GridMove.DOWN
            Key.Menu -> {
                if (e.type == KeyEventType.KeyDown) rows.at(slot.focus.index)?.let(slot.onMenu)
                return@onPreviewKeyEvent true
            }
            else -> when (e.key.horizontalDirection(layoutDirection)) {
                HorizontalDirection.START -> GridMove.START
                HorizontalDirection.END -> GridMove.END
                null -> return@onPreviewKeyEvent false
            }
        }
        if (e.type == KeyEventType.KeyDown) slot.focus.move(rows.steps, move, exits)
        true
    }

/** What is on now, for the cards on screen: one read when scrolling stops and one each minute. */
@Composable
internal fun LiveNowInfoEffect(liveVm: LiveViewModel, rows: LiveRows, slot: LiveCardSlot) {
    LaunchedEffect(liveVm, rows, slot) {
        readNowInfo(
            visible = snapshotFlow { slot.focus.grid.layoutInfo.visibleItemsInfo.map { it.index } }
                .map { shown -> shown.mapNotNull(rows::at).filter { it.id !in rows.headings } },
            minute = snapshotFlow { slot.now.value },
            ensure = liveVm::ensureNowPlaying,
            refresh = liveVm::refreshNowPlaying,
        )
    }
}
