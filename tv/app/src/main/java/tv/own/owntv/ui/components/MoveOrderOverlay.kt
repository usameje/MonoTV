package tv.own.owntv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelRow

/**
 * The list one item is moved in: ▲ ▼ carry it, OK puts it down and saves, Back leaves the order as it was.
 * It also goes a page with the paging keys (CH± by default) and to the first or last place on a long press of
 * them. [itemNames] is the caller's order, which [onMove] changes; [icon] is what the rows are.
 */
@Composable
fun MoveOrderOverlay(
    title: String,
    itemNames: List<String>,
    activeIndex: Int,
    onMove: (from: Int, to: Int) -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
    icon: OwnTVIcon = OwnTVIcon.MOVE,
    /** Where the row at a place can be carried to; everywhere by default. */
    reach: (Int) -> IntRange = { itemNames.indices },
) {
    // The carried item's place in itemNames.
    var place by remember { mutableIntStateOf(activeIndex.coerceIn(0, itemNames.lastIndex.coerceAtLeast(0))) }
    var focusTick by remember { mutableIntStateOf(0) }
    val rowFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    // Brings the row on screen (a page jump can land far off it), then focuses it.
    LaunchedEffect(focusTick) {
        withFrameNanos { }
        if (!listState.showsWhole(place)) listState.scrollToItem((place - ROWS_ABOVE).coerceAtLeast(0))
        withFrameNanos { }
        runCatching { rowFocus.requestFocus() }
    }
    fun carryTo(target: Int) {
        if (itemNames.isEmpty()) return
        val to = target.coerceIn(reach(place))
        if (to != place) { onMove(place, to); place = to }
        focusTick++
    }
    MonoSidePanelHost(
        title = title,
        onBack = onCancel,
        icon = OwnTVIcon.MOVE,
        line = stringResource(R.string.window_move_line),
        scrollable = false,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f, fill = false)
                .carryKeys(lastIndex = { itemNames.lastIndex }, place = { place }, carryTo = ::carryTo),
            verticalArrangement = Arrangement.spacedBy(MonoSidePanelDefaults.RowGap),
        ) {
            itemsIndexed(itemNames) { index, name ->
                val carried = index == place
                MonoSidePanelRow(
                    text = name,
                    onClick = onCommit,
                    modifier = if (carried) Modifier.focusRequester(rowFocus) else Modifier,
                    leading = { tint, _ -> OwnTVIcon(icon, tint, Modifier.size(18.dp)) },
                    trailing = if (carried) { tint -> CarryArrows(tint) } else null,
                )
            }
        }
    }
}

private fun LazyListState.showsWhole(index: Int): Boolean {
    val info = layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return row.offset >= info.viewportStartOffset && row.offset + row.size <= info.viewportEndOffset
}

/** ▲ ▼ go one place, the paging keys as many as the settings say. */
@Composable
private fun Modifier.carryKeys(lastIndex: () -> Int, place: () -> Int, carryTo: (Int) -> Unit): Modifier {
    val settingsVm: SettingsViewModel = koinViewModel()
    val enabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val upSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val downSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    return chNavPaging(
        enabled = enabled,
        upSkip = upSkip,
        downSkip = downSkip,
        isFocused = { true },
        lastIndex = lastIndex,
        currentTargetIndex = place,
        onJumpToIndex = carryTo,
    ).onPreviewKeyEvent { e ->
        val step = when (e.key) {
            Key.DirectionUp -> -1
            Key.DirectionDown -> 1
            else -> return@onPreviewKeyEvent false
        }
        if (e.type == KeyEventType.KeyDown) carryTo(place() + step)
        true
    }
}

/** Rows kept above the carried one when the list has to jump to it. */
private const val ROWS_ABOVE = 2

/** Shows which way the row can go. */
@Composable
private fun CarryArrows(tint: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OwnTVIcon(OwnTVIcon.CHEVRON_UP, tint, Modifier.size(16.dp))
        OwnTVIcon(OwnTVIcon.CHEVRON_DOWN, tint, Modifier.size(16.dp))
    }
}
