package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.mono.MonoCategoryName
import tv.own.owntv.player.requestWhenReady
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import kotlin.math.abs

/** One entry of a [MonoSideList]: a channel or a category. Only the focused one shows [line], [progress] and [timeLeft]. */
internal data class SideListRow(
    val name: CategoryLabel,
    /** A channel: its logo, or the TV icon in its place. */
    val channel: Boolean = false,
    val logoUrl: String? = null,
    val icon: OwnTVIcon? = null,
    val line: String? = null,
    val progress: Float? = null,
    val timeLeft: String? = null,
    val playing: Boolean = false,
    val favourite: Boolean = false,
    val locked: Boolean = false,
    /** How many entries a category has. */
    val count: Int? = null,
    /** The one on show in a list that stays open: a soft fill under it while the focus is elsewhere. */
    val chosen: Boolean = false,
    /** The value in use in a list of choices: a check at its end. */
    val checked: Boolean = false,
)

/** The remote's page keys inside a list, as set in Settings. */
internal data class SideListPaging(val enabled: Boolean, val upSkip: Int, val downSkip: Int)

/**
 * The one list that lies on the video itself, without a box: a large title, and rows that fade with their distance
 * from the focus. The focused row grows into a card and stays at one height of the screen while the list moves
 * under it; one focused index alone decides the size, the fading and the scrolling.
 *
 * [keys] are the entries' stable ids and [row] fills in the ones on screen. It opens on [entryIndex]. A new set of
 * entries needs a new composition (`key`). [onVisible] names the rows on screen when [tick] changes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoSideList(
    title: CategoryLabel,
    subtitle: String?,
    keys: List<Any>,
    entryIndex: Int,
    row: @Composable (Int) -> SideListRow,
    onClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    paging: SideListPaging = SideListPaging(enabled = false, upSkip = 0, downSkip = 0),
    tick: Long = 0L,
    onFocusRow: (Int) -> Unit = {},
    onVisible: (List<Int>) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var focusedIndex by remember { mutableIntStateOf(entryIndex) }
    var targetIndex by remember { mutableIntStateOf(entryIndex) }
    var hasFocus by remember { mutableStateOf(false) }
    val target = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        val height = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        listState.scrollToItem(entryIndex, -(height * FOCUS_LINE).toInt())
        target.requestWhenReady()
    }
    val firstTick = remember { tick }
    LaunchedEffect(tick) {
        if (tick != firstTick) onVisible(listState.layoutInfo.visibleItemsInfo.map { it.index })
    }

    Column(modifier) {
        SideListHeader(title, subtitle)
        CompositionLocalProvider(LocalBringIntoViewSpec provides FocusLine) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onFocusChanged { hasFocus = it.hasFocus }
                    .stayInside(first = { focusedIndex == 0 }, last = { focusedIndex == keys.lastIndex })
                    .chNavPaging(
                        enabled = paging.enabled,
                        upSkip = paging.upSkip,
                        downSkip = paging.downSkip,
                        isFocused = { hasFocus },
                        lastIndex = { keys.lastIndex },
                        currentTargetIndex = { focusedIndex },
                        onJumpToIndex = { index ->
                            targetIndex = index
                            scope.jumpLazyListTo(listState, index) { target.requestFocus() }
                        },
                    ),
            ) {
                items(keys.size, key = { keys[it] }) { index ->
                    MonoSideListRow(
                        row = row(index),
                        focused = index == focusedIndex,
                        modifier = Modifier
                            .graphicsLayer { alpha = sideListAlpha(abs(index - focusedIndex)) }
                            .then(if (index == targetIndex) Modifier.focusRequester(target) else Modifier)
                            .onFocusChanged {
                                if (it.isFocused) {
                                    focusedIndex = index
                                    onFocusRow(index)
                                }
                            }
                            .clickable(remember { MutableInteractionSource() }, indication = null) { onClick(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SideListHeader(title: CategoryLabel, subtitle: String?) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Column(Modifier.fillMaxWidth().padding(start = ROW_INSET, end = ROW_INSET, bottom = 10.dp)) {
        MonoCategoryName(
            label = title,
            style = typography.title.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
            color = colors.onBackground,
        )
        if (subtitle != null) {
            MonoText(
                text = subtitle,
                style = typography.meta.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** How strongly a row shows, [distance] rows from the focused one. */
internal fun sideListAlpha(distance: Int): Float = when (distance) {
    0 -> 1f
    1 -> 0.75f
    2 -> 0.5f
    else -> 0.25f
}

/** Up on the first row and Down on the last do nothing: there is nothing beside the list to go to. */
private fun Modifier.stayInside(first: () -> Boolean, last: () -> Boolean): Modifier = onPreviewKeyEvent { e ->
    e.type == KeyEventType.KeyDown && ((e.key == Key.DirectionUp && first()) || (e.key == Key.DirectionDown && last()))
}

/** Keeps the top of the focused row on one line of the list, wherever the list can still move. */
@OptIn(ExperimentalFoundationApi::class)
private object FocusLine : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - containerSize * FOCUS_LINE
}

/** How far down the list the focused row stands. */
private const val FOCUS_LINE = 0.34f
internal val ROW_INSET = 14.dp
