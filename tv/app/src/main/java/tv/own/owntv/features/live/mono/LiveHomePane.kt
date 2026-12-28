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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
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
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.channelNamesInside
import tv.own.owntv.features.vod.mono.canBeManaged
import tv.own.owntv.features.vod.mono.categoryHint
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.components.mono.SeeAllCard
import tv.own.owntv.ui.components.mono.StartAlignedBringIntoViewSpec
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.components.mono.softRowsEnd
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val WAITING_ROWS = 2

/**
 * One height for every row, so that the page can stand on a whole one. The focused row's [title] stands [HOME_TOP]
 * under the page's top, clear of the pills, and its cards [cards] under it.
 */
internal class HomeMeasures(val title: Dp, titleGap: Dp, rowGap: Dp) {
    val row: Dp = title + titleGap + CardSizes.liveChannelHeight + rowGap
    val cards: Dp = HOME_TOP + title + titleGap

    /** The room under the last row, so that it can stand at the top too. */
    fun foot(room: Dp): Dp = (room - HOME_TOP - row).coerceAtLeast(0.dp)
}

/** With the pill row's own 8dp, a title is as far from the pills as the cards of a list are. */
internal val HOME_TOP = GRID_TOP

@Composable
internal fun rememberHomeMeasures(): HomeMeasures {
    val spacing = MonoThemeTokens.spacing
    val line = with(LocalDensity.current) { MonoThemeTokens.typography.heading.lineHeight.toDp() }
    val title = maxOf(line, ratingLineHeight())
    return remember(title, spacing) { HomeMeasures(title, spacing.md, spacing.rowGap) }
}

/** Home: a few rows of channel cards; one whose list has more channels ends with the way to all of them. */
@Composable
internal fun LiveHomePane(state: LivePageState, modifier: Modifier) {
    val liveVm = state.liveVm
    // Closed before the first frame shows them.
    val home = remember(state) { state.page.home.also { it.close(liveVm.railItems.value, liveVm.sealedCategories.value) } }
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
            LiveContent.CARDS -> HomeRows(state, rows.orEmpty(), measures, maxHeight)
            LiveContent.LOADING -> HomeSkeleton(state.fit.cardWidth.dp, measures)
            else -> LivePageMessage(state, content, LiveKey.Favorites)
        }
    }
}

@Composable
private fun HomeRows(state: LivePageState, rows: List<LiveHomeRow>, measures: HomeMeasures, room: Dp) {
    val focus = state.home
    val edge = MonoThemeTokens.spacing.tvSafeHorizontal
    val names by state.liveVm.railItems.collectAsStateWithLifecycle()
    val paging = rememberChPaging()
    HomeRowList(
        focus.list, measures, room,
        Modifier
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

/** The rows in a page [room] tall: whichever has the focus stands at the same height, its title whole over its cards. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeRowList(list: LazyListState, measures: HomeMeasures, room: Dp, modifier: Modifier = Modifier, rows: LazyListScope.() -> Unit) {
    val above = with(LocalDensity.current) { measures.cards.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(above) { RowAtTopSpec(above) }) {
        LazyColumn(modifier.fillMaxSize(), list, PaddingValues(top = HOME_TOP, bottom = measures.foot(room)), content = rows)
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
    val title = if (row.key == LiveKey.Favorites) CategoryLabel(stringResource(R.string.home_row_favorite_channels))
    else item?.let { monoCategoryLabel(it) } ?: CategoryLabel("")
    Column(Modifier.fillMaxWidth().height(measures.row)) {
        MonoCategoryName(
            title,
            MonoThemeTokens.typography.heading,
            MonoThemeTokens.colors.onBackground,
            Modifier.height(measures.title).padding(horizontal = edge).semantics { heading() },
        )
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides remember(start, rtl) { StartAlignedBringIntoViewSpec(start, rtl) },
            LocalEqualNames provides equal,
            LocalChannelNames provides channelNamesInside(title),
        ) {
            LazyRow(
                state = cards.state,
                contentPadding = PaddingValues(start = edge, end = edge, top = spacing.md, bottom = spacing.rowGap),
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                itemsIndexed(row.channels, key = { _, channel -> channel.id }, contentType = { _, _ -> HomeCard.CHANNEL }) { index, channel ->
                    LiveChannelCard(state.slot, channel, index, width, cards)
                }
                if (row.more) {
                    item(key = SEE_ALL_CARD, contentType = HomeCard.SEE_ALL) {
                        val at = row.channels.size
                        SeeAllCard(
                            SeeAll(
                                stringResource(R.string.home_see_all), width, CardSizes.liveChannelHeight,
                                onClick = { state.openList(row.key) }, onLongClick = { state.rowMenu(row.key) },
                            ),
                            Modifier.keyHint(categoryHint(item?.canBeManaged == true)).focusRequester(cards.requester(at)).onFocusChanged { if (it.isFocused) cards.seeAllFocused(at) },
                        )
                    }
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
    LazyColumn(userScrollEnabled = false, contentPadding = PaddingValues(top = HOME_TOP), modifier = Modifier.fillMaxSize()) {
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

/** The focused row stands at the top of the page with its title: its cards [above] under the page's top. */
@OptIn(ExperimentalFoundationApi::class)
private class RowAtTopSpec(private val above: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - above
}

/** As wide as the page: the rows run on to its edges, and their own padding keeps the first card inside. */
internal fun Modifier.overEdges(edge: Dp): Modifier = layout { measurable, constraints ->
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
                if (e.type == KeyEventType.KeyDown) state.home.channel()?.let(state::menu) ?: state.page.home.memory.list?.let(state::rowMenu)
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
