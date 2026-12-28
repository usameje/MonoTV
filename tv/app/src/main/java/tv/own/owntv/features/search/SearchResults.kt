package tv.own.owntv.features.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.features.library.CardRows
import tv.own.owntv.features.library.CardRowsState
import tv.own.owntv.features.library.ChannelCard
import tv.own.owntv.features.library.LibraryRow
import tv.own.owntv.features.library.LostRows
import tv.own.owntv.features.library.TitleCardView
import tv.own.owntv.features.library.TitleCards
import tv.own.owntv.features.library.pageRestore
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.HomePosterSkeleton
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.shared.search.gridColumnsForWidth
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val ROW_TRENDING = "trending"
private const val SKELETONS = 4

/** How a result is drawn, and what its keys do. */
@Stable
internal class ResultLook(
    val cards: TitleCards,
    val now: State<Long>,
    val onOpen: (SearchCard) -> Unit,
    val onHold: (SearchCard) -> Unit,
)

/** The page for what is typed, found and chosen now. */
@Composable
internal fun rememberSearchPage(state: ShellContentState): SearchPage {
    val vm = state.searchVm
    val typed by vm.query.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    val stage = searchStage(typed, found)
    val results = found?.takeIf { stage == SearchStage.RESULTS } ?: return when (stage) {
        SearchStage.START -> startPage(state)
        else -> remember(stage, typed) { SearchPage(stage, typed.trim()) }
    }
    val chosen by vm.kind.collectAsStateWithLifecycle()
    val onNow by state.liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val headings = SearchKind.entries.associateWith { kindHeading(it) }
    val all = stringResource(R.string.home_see_all)
    return remember(results, chosen, onNow, headings, all) {
        val counts = results.results.kindCounts()
        val kind = results.results.kindOnShow(chosen)
        val rows = counts.map { it.first }.filter { kind == null || it == kind }.map { of ->
            LibraryRow(
                key = of.name,
                title = headings.getValue(of),
                items = results.results.cardsOf(of, onNow),
                gap = cardGap(of),
                seeAll = SeeAll(all, cardWidth(of), cardHeight(of), onClick = { vm.setKind(of) }),
            )
        }
        SearchPage(stage, results.query, kind, counts, rows)
    }
}

@Composable
private fun startPage(state: ShellContentState): SearchPage {
    val recent by state.searchVm.recentSearches.collectAsStateWithLifecycle()
    val home by state.homeVm.uiState.collectAsStateWithLifecycle()
    val trending = home.trendingItems
    val title = stringResource(R.string.home_row_trending)
    // While Home still reads, what is there is not all there is.
    val known = recent.takeUnless { it?.isEmpty() == true && home.isLoading }
    return remember(known, trending, title) {
        val row = LibraryRow(ROW_TRENDING, title, trending.map { it.asResult() }.distinctBy { it.key })
        SearchPage(SearchStage.START, query = "", rows = listOf(row).filter { it.items.isNotEmpty() }, recent = known)
    }
}

/** The pills and what they lead to: rows, the grid of one kind, or a word on why there is nothing. */
@Composable
internal fun SearchResultColumn(
    page: SearchPage,
    focus: SearchFocus,
    browsing: CardRowsState,
    vm: SearchViewModel,
    look: ResultLook,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        if (page.hasPills) SearchPills(page, focus, vm)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onFocusChanged { if (it.hasFocus) focus.inResults = true }) {
            val height = maxHeight - rememberHintRoom()
            when {
                page.stage == SearchStage.LOADING -> LoadingRow()
                page.stage == SearchStage.EMPTY -> NothingFound(page.query, focus) { focus.toKeyboard(); vm.setQuery("") }
                page.rows.isEmpty() -> if (!page.hasPills && page.recent != null) NothingYet()
                page.kind != null -> KindGrid(page, page.kind, focus, browsing, look, maxWidth, Modifier.padding(bottom = maxHeight - height))
                else -> ResultRows(page, focus, browsing, look, height) { focus.target = SearchTarget(page.query, it) }
            }
        }
    }
}

@Composable
private fun SearchPills(page: SearchPage, focus: SearchFocus, vm: SearchViewModel) {
    val ways = PillWays(
        keyboard = focus.keyboard.keyboardGroupFocus,
        down = if (page.rows.isEmpty()) FocusRequester.Cancel else focus.results,
    )
    val place = Modifier.onFocusChanged { if (it.hasFocus) focus.inResults = false }
    if (page.stage == SearchStage.START) {
        RecentPills(
            page.recent.orEmpty(), focus, ways, modifier = place,
            onPick = {
                focus.toKeyboard()
                vm.setQuery(it)
                focus.target = SearchTarget(it.trim(), null)
            },
            onClear = { focus.toKeyboard(); vm.clearRecentSearches() },
        )
    } else {
        KindPills(page.counts, page.kind, focus, ways, onPick = vm::setKind, modifier = place)
    }
}

@Composable
private fun ResultRows(
    page: SearchPage,
    focus: SearchFocus,
    browsing: CardRowsState,
    look: ResultLook,
    height: Dp,
    onSeeAll: (SearchKind) -> Unit,
) = key(browsing) {
    val rows = remember(page) {
        page.rows.map { row ->
            val all = row.seeAll ?: return@map row
            row.copy(seeAll = SeeAll(all.label, all.width, all.height, onClick = { onSeeAll(SearchKind.valueOf(row.key)); all.onClick() }))
        }
    }
    // No card here changes its row.
    val moved = remember { mutableStateOf<String?>(null) }
    val restore = pageRestore(rows, SearchCard::key, focus.keyOn(page), { focus.target = null }, moved, browsing::enter)
    LostRows(browsing, rows, moving = false) { if (!browsing.enter()) focus.toKeyboard() }
    CardRows(
        state = browsing,
        rows = rows,
        keyOf = SearchCard::key,
        restore = restore,
        moving = false,
        onUp = if (page.hasPills) ({ focus.take(focus.markedPill) }) else null,
        height = height,
        modifier = Modifier.focusRequester(focus.results),
        startPadding = MonoThemeTokens.spacing.md,
        toStart = { runCatching { focus.keyboard.keyboardGroupFocus.requestFocus() } },
    ) { ResultCard(it, look) }
}

@Composable
private fun KindGrid(
    page: SearchPage,
    kind: SearchKind,
    focus: SearchFocus,
    browsing: CardRowsState,
    look: ResultLook,
    width: Dp,
    modifier: Modifier,
) = key(browsing) {
    val spacing = MonoThemeTokens.spacing
    val gap = cardGap(kind) ?: spacing.lg
    val room = width - spacing.md - spacing.tvSafeHorizontal
    SearchResultGrid(
        items = page.rows.single().items,
        shape = GridShape(gridColumnsForWidth(room.value, cardWidth(kind).value, gap.value), cardWidth(kind), gap),
        ways = GridWays(focus.keyboard.keyboardGroupFocus) { focus.take(focus.markedPill) },
        restoreKey = focus.keyOn(page),
        onRestored = { focus.target = null },
        onFocused = { browsing.focusedKey = it },
        modifier = modifier.focusRequester(focus.results),
    ) { ResultCard(it, look) }
}

@Composable
private fun ResultCard(result: SearchCard, look: ResultLook) {
    val channel = result.card as? ChannelCard
    TitleCardView(
        result.card, look.cards, look.now,
        onClick = { look.onOpen(result) },
        onHold = { look.onHold(result) },
        channelHint = if (channel == null || channel.isOn(look.now.value)) MonoHint.WATCH else MonoHint.OPEN,
    )
}

/** The search is on its way: posters in their real size, none of them to focus. */
@Composable
private fun LoadingRow() = Row(
    Modifier.padding(start = MonoThemeTokens.spacing.md, top = MonoThemeTokens.spacing.md),
    horizontalArrangement = Arrangement.spacedBy(CardSizes.homePosterGap),
) { repeat(SKELETONS) { HomePosterSkeleton() } }

@Composable
private fun NothingFound(query: String, focus: SearchFocus, onClear: () -> Unit) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    EmptyState(
        stringResource(R.string.search_nothing_found, query), stringResource(R.string.search_nothing_found_body),
        icon = OwnTVIcon.SEARCH, actionLabel = stringResource(R.string.search_clear), onAction = onClear,
        buttonModifier = Modifier.focusRequester(focus.clear).focusProperties { start = focus.keyboard.keyboardGroupFocus }, messageLines = 3,
    )
}

/** No search was made yet and nothing is trending. */
@Composable
private fun NothingYet() = Box(Modifier.fillMaxSize(), Alignment.Center) {
    EmptyState(stringResource(R.string.search_card_title), stringResource(R.string.search_card_body), icon = OwnTVIcon.SEARCH, messageLines = 4)
}

@Composable
private fun kindHeading(kind: SearchKind): String = stringResource(
    when (kind) {
        SearchKind.MOVIES -> R.string.common_nav_movies
        SearchKind.SERIES -> R.string.common_nav_series
        SearchKind.LIVE -> R.string.common_nav_live_tv
        SearchKind.TV_SHOWS -> R.string.search_programmes_on_now
    },
)

private val SearchKind.isPoster: Boolean get() = this == SearchKind.MOVIES || this == SearchKind.SERIES

private fun cardWidth(kind: SearchKind): Dp = if (kind.isPoster) CardSizes.homePosterWidth else CardSizes.liveChannelWidth

private fun cardHeight(kind: SearchKind): Dp = if (kind.isPoster) CardSizes.homePosterHeight else CardSizes.liveChannelHeight

private fun cardGap(kind: SearchKind): Dp? = CardSizes.homePosterGap.takeIf { kind.isPoster }
