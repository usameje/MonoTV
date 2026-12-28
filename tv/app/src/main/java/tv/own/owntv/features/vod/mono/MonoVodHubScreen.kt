package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.home.CardPicture
import tv.own.owntv.core.home.chooseCardPicture
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.shell.mono.BarAwayEffect
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.FirstScreenGate
import tv.own.owntv.ui.components.mono.FirstScreenGateMemory
import tv.own.owntv.ui.components.mono.FirstScreenGatePage
import tv.own.owntv.ui.components.mono.LocalFirstScreenGate
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.components.mono.HeroRows
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.HeroSkeleton
import tv.own.owntv.ui.components.mono.LandscapeCard
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.RowRestore
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.features.home.ContinueCard
import tv.own.owntv.features.home.ContinueRowFocus
import tv.own.owntv.ui.components.mono.keyHint

internal const val HUB_ROW_CONTINUE = "hub_continue"
internal const val HUB_ROW_MY_LIST = "hub_my_list"
internal const val HUB_ROW_TOP_RATED = "hub_top_rated"
internal const val HUB_ROW_RECENT = "hub_recent"
internal const val HUB_ROW_CATEGORIES = "hub_categories"

/** What Level 1 shows. */
internal class MonoHubUi<T : Any>(
    val allLabelRes: Int,
    val allCount: Int,
    val heroSlides: List<T>,
    val heroTrailerKeys: List<String?>,
    val trailerAllowed: Boolean,
    val continueItems: List<T>,
    val favoriteItems: List<T>,
    val topRatedItems: List<T>,
    val recentItems: List<T>,
    /** The rows of TMDB's lists, always all of them; one without titles does not show. */
    val tmdbRows: List<MonoTmdbRow<T>>,
    val railItems: List<LiveRailItem>,
    val categoryCounts: Map<Long, Int>,
    /** What each Continue watching card plays, by its title's id. */
    val continueCards: Map<Long, ContinueCard>,
    val hasAnyModal: Boolean,
    val restoreRowKey: String?,
    val restoreCardKey: Any?,
)

/** What Level 1 can ask for. */
internal class MonoHubActions<T>(
    /** The hero text of one title: costly, so only for the titles the hero shows. */
    val heroContent: @Composable (T) -> HeroContent,
    val onItemFocused: (T) -> Unit,
    val onPlayHero: (T) -> Unit,
    val onOpenDetails: (T, String, Any) -> Unit,
    /** OK on a Continue watching card. */
    val onContinue: (T) -> Unit,
    val onLongPressItem: (T) -> Unit,
    val onLongPressContinue: (T) -> Unit,
    val onOpenCategoryPicker: (String, Any) -> Unit,
    val onOpenGrid: (LiveKey, String, Any) -> Unit,
    val onLongPressCategory: (LiveRailItem) -> Unit,
    val onConsumedReturnTarget: () -> Unit,
)

/** Focus targets and scroll positions of the rows. */
private class HubFocus {
    /** The hero slide on show; kept here so it outlives the hero leaving the page in browse mode. */
    var activeSlide by mutableIntStateOf(0)
    private val rows = HashMap<String, ContinueRowFocus>()
    private val requesters = HashMap<String, FocusRequester>()
    private val listStates = HashMap<String, LazyListState>()
    fun row(key: String): ContinueRowFocus = rows.getOrPut(key) { ContinueRowFocus(toNeighbour = true) }
    fun requester(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }
    fun listState(key: String): LazyListState = listStates.getOrPut(key) { LazyListState() }
}

/** What every poster row needs. */
private class HubRowContext<T : Any>(
    val ui: MonoHubUi<T>,
    val cards: MonoCardTraits<T>,
    val actions: MonoHubActions<T>,
    val heroState: HeroPageState,
    val focus: HubFocus,
)

/**
 * Level 1 — Prime Browse Hub for Movies & Series inside `MonoShell`.
 * Reuses `For You`'s exact 2-state `HeroPage` + `HeroCarousel` + `HeroTrailer` + `2:3` portrait rows,
 * and a horizontal Categories strip, the only way from here to a category.
 */
@Composable
internal fun <T : Any> MonoVodHubScreen(
    monoBrowse: MonoBrowseHost,
    ui: MonoHubUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoHubActions<T>,
    gateMemory: FirstScreenGateMemory,
    contentReady: Boolean,
    dataReady: Boolean,
    gatePage: FirstScreenGatePage,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val heroState = monoBrowse.heroState
    val focus = remember { HubFocus() }
    val context = HubRowContext(ui, cards, actions, heroState, focus)
    val visibleRowKeys = hubRowKeys(ui)
    focus.row(HUB_ROW_CONTINUE).OnRowGone(ui.continueItems.isEmpty()) { context.toEntry() }
    focus.row(HUB_ROW_MY_LIST).OnRowGone(ui.favoriteItems.isEmpty()) { context.toEntry() }
    ui.tmdbRows.forEach { tmdb ->
        key(tmdb.key) { focus.row(tmdb.key).OnRowGone(tmdb.items.isEmpty()) { context.toEntry() } }
    }
    focus.row(HUB_ROW_TOP_RATED).OnRowGone(ui.topRatedItems.isEmpty()) { context.toEntry() }
    focus.row(HUB_ROW_RECENT).OnRowGone(ui.recentItems.isEmpty()) { context.toEntry() }

    BarAwayEffect(monoBrowse.barFade) { heroState.browsing }
    FirstScreenGate(
        contentReady = contentReady,
        dataReady = dataReady,
        memory = gateMemory,
        scopeKey = HubScope.of(monoBrowse.activeProfileId, monoBrowse.activePlaylistId),
        pageKey = gatePage,
        skeleton = { HeroSkeleton() },
        modifier = modifier,
    ) {
        HubEntryHook(context, onEntryHook)
        HeroPage(
            state = heroState,
            listState = listState,
            rowAreaKey = visibleRowKeys.firstOrNull(),
            restore = hubRowRestore(context, visibleRowKeys),
            onBackFromRows = monoBrowse.onFocusBar,
            hintHidden = ui.hasAnyModal,
            hero = { heroMod -> HubHero(context, heroMod) },
            modifier = Modifier,
        ) {
            continueRow(context)
            myListRow(context)
            row(HUB_ROW_CATEGORIES, visible = true) { CategoriesRow(context) }
            tmdbRows(context)
            highlightRows(context)
        }
    }
}

internal fun <T : Any> hubRowKeys(ui: MonoHubUi<T>): List<String> = buildList {
    if (ui.continueItems.isNotEmpty()) add(HUB_ROW_CONTINUE)
    if (ui.favoriteItems.isNotEmpty()) add(HUB_ROW_MY_LIST)
    add(HUB_ROW_CATEGORIES)
    ui.tmdbRows.forEach { if (it.items.isNotEmpty()) add(it.key) }
    if (ui.topRatedItems.isNotEmpty()) add(HUB_ROW_TOP_RATED)
    if (ui.recentItems.isNotEmpty()) add(HUB_ROW_RECENT)
}

/** The tab-bar entry hook: the hero's Play, or the first row when there is no hero. */
@Composable
private fun <T : Any> HubEntryHook(context: HubRowContext<T>, onEntryHook: (((() -> Boolean)?) -> Unit)?) {
    val gate = LocalFirstScreenGate.current
    val hasHero = context.ui.heroSlides.isNotEmpty()
    DisposableEffect(onEntryHook, hasHero, gate) {
        onEntryHook?.invoke {
            if (gate?.isCovered == true) false else context.toEntry(FocusDirection.Down)
        }
        onDispose { onEntryHook?.invoke(null) }
    }
}

/** [direction] is Down for the key on the tabs; a row of cards then takes its first one. */
private fun <T : Any> HubRowContext<T>.toEntry(direction: FocusDirection = FocusDirection.Enter): Boolean = runCatching {
    val cardsFirst = ui.continueItems.isNotEmpty() || ui.favoriteItems.isNotEmpty()
    when {
        ui.heroSlides.isNotEmpty() -> heroState.play.requestFocus()
        // The category chips find their place themselves.
        else -> heroState.firstRow.requestFocus(if (cardsFirst) direction else FocusDirection.Enter)
    }
}.getOrDefault(false)

/**
 * Focus back on the card (or category chip) left for Details or the player: `HeroPage` scrolls its row
 * in, the card takes focus when placed. If it never shows, focus goes to the page's entry.
 */
private fun <T : Any> hubRowRestore(context: HubRowContext<T>, visibleRowKeys: List<String>): RowRestore? {
    val rowKey = context.ui.restoreRowKey ?: return null
    val cardKey = context.ui.restoreCardKey ?: return null
    return RowRestore(
        rowKey = rowKey,
        rowIndex = visibleRowKeys.indexOf(rowKey),
        cardKey = cardKey,
        onRestored = context.actions.onConsumedReturnTarget,
        onGiveUp = {
            context.toEntry()
            context.actions.onConsumedReturnTarget()
        },
    )
}

@Composable
private fun <T : Any> HubHero(context: HubRowContext<T>, modifier: Modifier) {
    val ui = context.ui
    val actions = context.actions
    val built = VodPerf.hubBuild({ ui.heroSlides.size }) { ui.heroSlides.map { actions.heroContent(it) } }
    val slideContents = remember(built) { built }
    HeroCarousel(
        slides = slideContents,
        state = context.heroState,
        playLabel = stringResource(R.string.hero_watch_now),
        onPlay = { ui.heroSlides.getOrNull(context.focus.activeSlide)?.let(actions.onPlayHero) },
        detailsLabel = stringResource(R.string.details_more_details),
        onDetails = {
            ui.heroSlides.getOrNull(context.focus.activeSlide)?.let { item ->
                actions.onOpenDetails(item, "hero", context.cards.id(item))
            }
        },
        onSlideChanged = { index ->
            context.focus.activeSlide = index
            ui.heroSlides.getOrNull(index)?.let(actions.onItemFocused)
        },
        trailerKeys = ui.heroTrailerKeys,
        trailerAllowed = ui.trailerAllowed,
        modifier = modifier,
    )
}

private fun <T : Any> HeroRows.continueRow(context: HubRowContext<T>) {
    row(HUB_ROW_CONTINUE, visible = context.ui.continueItems.isNotEmpty()) { ContinueRow(context) }
}

@Composable
private fun <T : Any> ContinueRow(context: HubRowContext<T>) {
    val ui = context.ui
    val listState = context.focus.listState(HUB_ROW_CONTINUE)
    val rowFocus = context.focus.row(HUB_ROW_CONTINUE)
    val (restoreKey, onRestored) = rowFocus.track(ui.continueItems.map { context.cards.id(it) }, listState)
    ContentRow(
        title = stringResource(R.string.search_continue),
        items = ui.continueItems,
        key = { context.cards.id(it) },
        modifier = rowFocus.rowModifier,
        initialFocusedKey = ui.restoreCardKey.takeIf { ui.restoreRowKey == HUB_ROW_CONTINUE },
        focusedCardRequester = context.focus.requester(HUB_ROW_CONTINUE),
        listState = listState,
        onItemFocused = rowFocus::onCardFocused,
        restoreKey = restoreKey,
        onRestored = onRestored,
    ) { item -> ContinueWatchingCard(context, item) }
}

/** 16:9: TMDB's backdrop, else the provider's, else the poster beside the title. */
@Composable
private fun <T : Any> ContinueWatchingCard(context: HubRowContext<T>, item: T) {
    val cards = context.cards
    val tmdbBackdrop by remember(cards, item) { derivedStateOf { cards.art(item)?.backdropUrl } }
    val poster by remember(cards, item) { derivedStateOf { cards.poster(item) } }
    val picture = chooseCardPicture(tmdbBackdrop, cards.providerBackdrop(item), poster)
    val card = context.ui.continueCards[cards.id(item)]
    var focused by remember { mutableStateOf(false) }
    MonoArtworkRequest(cards, item, needed = tmdbBackdrop == null)
    if (focused) KeepHeroCurrent(context, item)
    if (focused) LaunchedEffect(Unit) { VodPerf.focused(HUB_ROW_CONTINUE, context.ui.continueItems.indexOf(item), cards.id(item)) }
    LandscapeCard(
        title = cards.title(item),
        image = (picture as? CardPicture.Wide)?.url,
        poster = poster,
        progress = card?.progress,
        episodeCode = card?.episodeCode,
        onClick = { context.actions.onContinue(item) },
        onLongClick = { context.actions.onLongPressContinue(item) },
        // Without anything to resume, OK opens the show's page.
        modifier = Modifier.keyHint(if (card != null) MonoHint.PLAY else MonoHint.DETAILS).hubCardFocus(context, item, context.actions.onLongPressContinue) { focused = it },
    )
}

/** The hero's panel follows the focused card, and its facts and artwork that arrive after it took focus. */
@Composable
private fun <T : Any> KeepHeroCurrent(context: HubRowContext<T>, item: T) {
    val content = context.actions.heroContent(item)
    LaunchedEffect(content) { context.heroState.onCardFocused(content) }
}

/** What focus and the Menu key do on any hub card. */
private fun <T : Any> Modifier.hubCardFocus(
    context: HubRowContext<T>,
    item: T,
    onMenu: (T) -> Unit = context.actions.onLongPressItem,
    onFocus: (Boolean) -> Unit,
): Modifier = onFocusChanged {
    onFocus(it.isFocused)
    if (it.isFocused) context.actions.onItemFocused(item)
}.onPreviewKeyEvent { e ->
    val menu = e.type == KeyEventType.KeyDown && e.key == Key.Menu
    if (menu) onMenu(item)
    menu
}

private fun <T : Any> HeroRows.myListRow(context: HubRowContext<T>) {
    val ui = context.ui
    row(HUB_ROW_MY_LIST, visible = ui.favoriteItems.isNotEmpty()) {
        MonoVodPosterRow(
            context = context,
            title = stringResource(R.string.browse_row_my_list),
            rowKey = HUB_ROW_MY_LIST,
            items = ui.favoriteItems,
            seeAll = seeAll(context, stringResource(R.string.home_see_all), LiveKey.Favorites, HUB_ROW_MY_LIST),
        )
    }
}

/** No "See all": the row is all the playlists hold of the list, up to its limit. */
private fun <T : Any> HeroRows.tmdbRows(context: HubRowContext<T>) {
    context.ui.tmdbRows.forEach { tmdb ->
        row(tmdb.key, visible = tmdb.items.isNotEmpty()) {
            MonoVodPosterRow(context = context, title = stringResource(tmdb.titleRes), rowKey = tmdb.key, items = tmdb.items, seeAll = null)
        }
    }
}

private fun <T : Any> HeroRows.highlightRows(context: HubRowContext<T>) {
    val ui = context.ui
    row(HUB_ROW_TOP_RATED, visible = ui.topRatedItems.isNotEmpty()) {
        MonoVodPosterRow(
            context = context,
            title = stringResource(R.string.browse_row_top_rated),
            rowKey = HUB_ROW_TOP_RATED,
            items = ui.topRatedItems,
            seeAll = seeAll(context, stringResource(R.string.home_see_all), LiveKey.All, HUB_ROW_TOP_RATED),
        )
    }
    row(HUB_ROW_RECENT, visible = ui.recentItems.isNotEmpty()) {
        MonoVodPosterRow(
            context = context,
            title = stringResource(R.string.settings_sort_date_added),
            rowKey = HUB_ROW_RECENT,
            items = ui.recentItems,
            // Recently added opens All by date added: the All count is that list's size.
            seeAll = seeAll(context, stringResource(R.string.home_see_all), LiveKey.All, HUB_ROW_RECENT, ui.allCount),
        )
    }
}

/** [count] is the size of the grid it opens, when known exactly; zero or null shows the label alone. */
private fun <T : Any> seeAll(
    context: HubRowContext<T>,
    label: String,
    key: LiveKey,
    rowKey: String,
    count: Int? = null,
) = SeeAll(
    label = label,
    width = CardSizes.homePosterWidth,
    height = CardSizes.homePosterHeight,
    onClick = { context.actions.onOpenGrid(key, rowKey, "__see_all__") },
    count = count?.takeIf { it > 0 },
)

@Composable
private fun <T : Any> CategoriesRow(context: HubRowContext<T>) {
    val ui = context.ui
    MonoVodCategoriesStrip(
        ui = MonoCategoriesUi(
            railItems = ui.railItems,
            allLabelRes = ui.allLabelRes,
            allCount = ui.allCount,
            categoryCounts = ui.categoryCounts,
        ),
        focus = context.focus.row(HUB_ROW_CATEGORIES),
        onOpenAllCategories = { context.actions.onOpenCategoryPicker(HUB_ROW_CATEGORIES, CARD_ALL_CATEGORIES) },
        onOpenCategory = { key, cardKey -> context.actions.onOpenGrid(key, HUB_ROW_CATEGORIES, cardKey) },
        onLongPressCategory = context.actions.onLongPressCategory,
    )
}

@Composable
private fun <T : Any> MonoVodPosterRow(
    context: HubRowContext<T>,
    title: String,
    rowKey: String,
    items: List<T>,
    seeAll: SeeAll?,
) {
    val cards = context.cards
    val listState = context.focus.listState(rowKey)
    val rowFocus = context.focus.row(rowKey)
    val (restoreKey, onRestored) = rowFocus.track(items.take(MonoBrowseMetrics.RowPreviewLimit).map { cards.id(it) }, listState)
    ContentRow(
        title = title,
        items = items,
        key = { cards.id(it) },
        modifier = rowFocus.rowModifier,
        seeAll = seeAll,
        focusedCardRequester = context.focus.requester(rowKey),
        listState = listState,
        onItemFocused = rowFocus::onCardFocused,
        restoreKey = restoreKey,
        onRestored = onRestored,
        initialFocusedKey = context.ui.restoreCardKey.takeIf { context.ui.restoreRowKey == rowKey },
        cardGap = CardSizes.homePosterGap,
    ) { item -> HubCard(context, rowKey, item) }
}

@Composable
private fun <T : Any> HubCard(context: HubRowContext<T>, rowKey: String, item: T) {
    val cards = context.cards
    var focused by remember { mutableStateOf(false) }
    if (focused) KeepHeroCurrent(context, item)
    if (focused) LaunchedEffect(Unit) { VodPerf.focused(rowKey, context.focus.listState(rowKey).firstVisibleItemIndex, cards.id(item)) }
    MonoVodPosterCard(
        cards = cards,
        item = item,
        onClick = { context.actions.onOpenDetails(item, rowKey, cards.id(item)) },
        onLongClick = { context.actions.onLongPressItem(item) },
        modifier = Modifier.hubCardFocus(context, item) { focused = it },
    )
}
