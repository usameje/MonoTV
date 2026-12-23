package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveHomeRow
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.serialize
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.components.mono.SeeAllCard
import tv.own.owntv.ui.components.mono.StartAlignedBringIntoViewSpec
import tv.own.owntv.ui.components.mono.softRowsEnd
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val WAITING_ROWS = 2

/** One height for every row, so that the page can stand on a whole one. */
private class HomeMeasures(val title: Dp, val row: Dp)

@Composable
private fun rememberHomeMeasures(): HomeMeasures {
    val spacing = MonoThemeTokens.spacing
    val line = with(LocalDensity.current) { MonoThemeTokens.typography.heading.lineHeight.toDp() }
    val title = maxOf(line, ratingLineHeight())
    return remember(title, spacing) { HomeMeasures(title, title + spacing.md + CardSizes.liveChannelHeight + spacing.rowGap) }
}

/** Home: a few rows of channel cards, each ending with the way to its whole list. */
@Composable
internal fun LiveHomePane(state: LivePageState, modifier: Modifier) {
    val liveVm = state.liveVm
    val home = state.page.home
    // Before the first frame shows them.
    remember(state) { home.close(liveVm.railItems.value, liveVm.sealedCategories.value) }
    val rows = home.rows
    val noPlaylist by liveVm.noPlaylist.collectAsStateWithLifecycle()
    val content = LiveContent.ofHome(noPlaylist, rows?.size)
    SideEffect {
        state.content = content
        state.contentKey = null
    }
    LaunchedEffect(state) { home.follow(liveVm.asks, liveVm.railItems) }
    HomeRowsChangeEffect(state, rows.orEmpty())
    HomeNowInfoEffect(state)
    BoxWithConstraints(modifier) {
        val measures = rememberHomeMeasures()
        when (content) {
            LiveContent.CARDS -> HomeRows(state, rows.orEmpty(), measures, foot = (maxHeight - measures.row).coerceAtLeast(0.dp))
            LiveContent.LOADING -> HomeSkeleton(state.fit.cardWidth.dp, measures)
            else -> LivePageMessage(state, content, LiveKey.Favorites, query = "")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRows(state: LivePageState, rows: List<LiveHomeRow>, measures: HomeMeasures, foot: Dp) {
    val focus = state.home
    val edge = MonoThemeTokens.spacing.tvSafeHorizontal
    val names by state.liveVm.railItems.collectAsStateWithLifecycle()
    val paging = rememberChPaging()
    val above = with(LocalDensity.current) { (measures.title + MonoThemeTokens.spacing.md).toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(above) { RowAtTopSpec(above) }) {
        LazyColumn(
            state = focus.list,
            contentPadding = PaddingValues(bottom = foot),
            modifier = Modifier
                .fillMaxSize()
                .overEdges(edge)
                .softRowsEnd({ focus.list.layoutInfo }, MonoThemeTokens.colors.background) { true }
                .onFocusChanged { focus.inRows = it.hasFocus }
                .chNavPaging(
                    enabled = paging.enabled,
                    upSkip = 1,
                    downSkip = 1,
                    isFocused = { focus.inRows },
                    lastIndex = { state.page.home.rows.orEmpty().lastIndex },
                    currentTargetIndex = focus::rowAt,
                    onJumpToIndex = focus::toRow,
                )
                .homeKeys(state)
                .focusGroup(),
        ) {
            items(rows, key = { it.key.serialize() }) { row ->
                HomeRow(state, row, names.firstOrNull { it.key == row.key }, measures, edge)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRow(state: LivePageState, row: LiveHomeRow, item: LiveRailItem?, measures: HomeMeasures, edge: Dp) {
    val spacing = MonoThemeTokens.spacing
    val cards = state.home.row(row)
    val width = state.fit.cardWidth.dp
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val start = with(LocalDensity.current) { edge.toPx() }
    val equal = remember(row.equal) { mutableStateOf(row.equal) }
    Column(Modifier.fillMaxWidth().height(measures.row)) {
        MonoCategoryName(
            item?.let { monoCategoryLabel(it) } ?: CategoryLabel(""),
            MonoThemeTokens.typography.heading,
            MonoThemeTokens.colors.onBackground,
            Modifier.height(measures.title).padding(horizontal = edge).semantics { heading() },
        )
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides remember(start, rtl) { StartAlignedBringIntoViewSpec(start, rtl) },
            LocalEqualNames provides equal,
        ) {
            LazyRow(
                state = cards.state,
                contentPadding = PaddingValues(start = edge, end = edge, top = spacing.md, bottom = spacing.rowGap),
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                itemsIndexed(row.channels, key = { _, channel -> channel.id }, contentType = { _, _ -> HomeCard.CHANNEL }) { index, channel ->
                    LiveChannelCard(state.slot, channel, index, width, cards)
                }
                item(key = SEE_ALL_CARD, contentType = HomeCard.SEE_ALL) {
                    val at = row.channels.size
                    SeeAllCard(
                        SeeAll(stringResource(R.string.home_see_all), width, CardSizes.liveChannelHeight, onClick = { state.openList(row.key) }),
                        Modifier.focusRequester(cards.requester(at)).onFocusChanged { if (it.isFocused) cards.seeAllFocused(at) },
                    )
                }
            }
        }
    }
}

private enum class HomeCard { CHANNEL, SEE_ALL }

/** The rows are being read: their real sizes, nothing to focus. */
@Composable
private fun HomeSkeleton(width: Dp, measures: HomeMeasures) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    LazyColumn(userScrollEnabled = false, modifier = Modifier.fillMaxSize()) {
        items(WAITING_ROWS) {
            Column(Modifier.height(measures.row)) {
                Box(Modifier.height(measures.title), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.size(width, 14.dp).background(colors.surface, MonoThemeTokens.shapes.small))
                }
                LazyRow(
                    userScrollEnabled = false,
                    contentPadding = PaddingValues(top = spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(spacing.lg),
                ) { items(LIVE_HOME_WAITING) { LiveCardSkeleton(width) } }
            }
        }
    }
}

private const val LIVE_HOME_WAITING = 6

/** The focused row stands at the top of the page with its title, [above] high, over the cards. */
@OptIn(ExperimentalFoundationApi::class)
private class RowAtTopSpec(private val above: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - above
}

/** As wide as the page: the rows run on to its edges, and their own padding keeps the first card inside. */
private fun Modifier.overEdges(edge: Dp): Modifier = layout { measurable, constraints ->
    val more = edge.roundToPx()
    val width = constraints.maxWidth + more * 2
    val placed = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placed.height) { placed.place(-more, 0) }
}

/** The arrows by [LiveHomeMemory.step], and Menu for the channel under the focus. */
@Composable
private fun Modifier.homeKeys(state: LivePageState): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        val move = when (e.key) {
            Key.DirectionUp -> GridMove.UP
            Key.DirectionDown -> GridMove.DOWN
            Key.Menu -> {
                if (e.type == KeyEventType.KeyDown) state.home.channel()?.let(state::menu)
                return@onPreviewKeyEvent true
            }
            else -> when (e.key.horizontalDirection(layoutDirection)) {
                HorizontalDirection.START -> GridMove.START
                HorizontalDirection.END -> GridMove.END
                null -> return@onPreviewKeyEvent false
            }
        }
        if (e.type == KeyEventType.KeyDown) state.home.move(move, state.homeExits)
        true
    }
}
