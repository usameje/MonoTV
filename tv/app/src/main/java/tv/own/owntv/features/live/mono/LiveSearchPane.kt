package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.serialize
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.StartAlignedBringIntoViewSpec
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A longer name is cut before its label badge is. */
private val CHIP_MAX_WIDTH = 320.dp

/** What a search found: the matching categories as one row of chips, then the channels as cards. */
@Composable
internal fun LiveSearchPane(state: LivePageState, modifier: Modifier) {
    val liveVm = state.liveVm
    // Checked before the first frame shows them.
    val search = remember(state) { state.page.search.also { it.check(liveVm.railItems.value) } }
    val results = search.results ?: return
    LaunchedEffect(results) { results.follow(liveVm.asks, liveVm.railItems) }
    val noPlaylist by liveVm.noPlaylist.collectAsStateWithLifecycle()
    val channels = results.pages.collectAsLazyPagingItems()
    val rows = remember(channels, state.fit) { LiveRows(LIVE_SEARCH, channels, emptyMap(), state.fit.columns) }
    val answer = results.answer
    val content = LiveContent.ofSearch(noPlaylist, answer, rows.count)
    val categories = answer?.categories.orEmpty()
    SideEffect {
        state.content = content
        state.contentKey = null
        state.chips.count = categories.size
    }
    val equal = rememberUpdatedState(answer?.channels?.equal.orEmpty())
    Column(modifier) {
        if (categories.isNotEmpty()) SearchChips(state, categories)
        CompositionLocalProvider(LocalEqualNames provides equal) {
            LiveCards(state, state.found, rows, content, Modifier.fillMaxWidth().weight(1f)) { LivePageMessage(state, content, LIVE_SEARCH) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchChips(state: LivePageState, categories: List<LiveRailItem>) {
    val focus = state.chips
    val spacing = MonoThemeTokens.spacing
    val edge = spacing.tvSafeHorizontal
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val start = with(LocalDensity.current) { edge.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(start, rtl) { StartAlignedBringIntoViewSpec(start, rtl) }) {
        LazyRow(
            state = focus.list,
            contentPadding = PaddingValues(horizontal = edge),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            modifier = Modifier.fillMaxWidth().padding(bottom = spacing.sm).overEdges(edge).chipKeys(state).focusGroup(),
        ) {
            itemsIndexed(categories, key = { _, item -> item.key.serialize() }) { index, item ->
                val label = monoCategoryLabel(item)
                MonoVodToolbarPill(
                    label = label.name.westernDigits(),
                    badge = label.detail,
                    icon = if (item.locked) OwnTVIcon.LOCK else null,
                    onClick = { state.open(item) },
                    modifier = Modifier.widthIn(max = CHIP_MAX_WIDTH).focusRequester(focus.requester(index)).onFocusChanged { if (it.isFocused) focus.at = index },
                )
            }
        }
    }
}

/** Up to the pills, down into the cards, and along the row; past its end a key does nothing. */
@Composable
private fun Modifier.chipKeys(state: LivePageState): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val focus = state.chips
        val action: () -> Unit = when (e.key) {
            Key.DirectionUp -> ({ state.toPill(state.pills.nearest(focus.share())) })
            Key.DirectionDown -> ({ if (state.content == LiveContent.CARDS) state.enterCards() })
            else -> when (e.key.horizontalDirection(layoutDirection)) {
                HorizontalDirection.START -> ({ if (!focus.step(towardsEnd = false)) state.toPill() })
                HorizontalDirection.END -> ({ focus.step(towardsEnd = true) })
                null -> return@onPreviewKeyEvent false
            }
        }
        if (e.type == KeyEventType.KeyDown) action()
        true
    }
}
