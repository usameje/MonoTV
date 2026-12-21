package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.components.mono.HeroRows
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.LandscapeCard
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.shared.format.westernDigits

internal const val HUB_ROW_CONTINUE = "hub_continue"
internal const val HUB_ROW_MY_LIST = "hub_my_list"
internal const val HUB_ROW_TOP_RATED = "hub_top_rated"
internal const val HUB_ROW_RECENT = "hub_recent"
internal const val HUB_ROW_CATEGORIES = "hub_categories"
internal fun hubCategoryRowKey(categoryId: Long): String = "hub_cat_$categoryId"

/** What Level 1 shows. */
internal class MonoHubUi<T : Any>(
    val allLabelRes: Int,
    val allCount: Int,
    val heroSlides: List<Pair<T, HeroContent>>,
    val heroTrailerKeys: List<String?>,
    val trailerAllowed: Boolean,
    val continueItems: List<T>,
    val favoriteItems: List<T>,
    val topRatedItems: List<T>,
    val recentItems: List<T>,
    val railItems: List<LiveRailItem>,
    val categoryCounts: Map<Long, Int>,
    val categoryPreviews: Map<Long, List<T>>,
    val continueProgress: Map<Long, Float>,
    val restoreRowKey: String?,
    val restoreCardKey: Any?,
)

/** What Level 1 can ask for. */
internal class MonoHubActions<T>(
    val toHeroContent: (T) -> HeroContent,
    val onItemFocused: (T) -> Unit,
    val onPlayHero: (T) -> Unit,
    val onOpenDetails: (T, String, Any) -> Unit,
    val onLongPressItem: (T) -> Unit,
    val onRequestCategoryPreview: (Long) -> Unit,
    val onOpenCategoryPicker: (String, Any) -> Unit,
    val onOpenGrid: (LiveKey, String, Any) -> Unit,
    val onConsumedReturnTarget: () -> Unit,
)

/** Focus targets and scroll positions of the rows. */
private class HubFocus {
    /** The hero slide on show; kept here so it outlives the hero leaving the page in browse mode. */
    var activeSlide by mutableIntStateOf(0)
    private val requesters = HashMap<String, FocusRequester>()
    private val listStates = HashMap<String, LazyListState>()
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
 * with viewport-lazy provider category rows and a horizontal Categories quick-access strip.
 */
@Composable
internal fun <T : Any> MonoVodHubScreen(
    monoBrowse: MonoBrowseHost,
    ui: MonoHubUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoHubActions<T>,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val heroState = monoBrowse.heroState
    val focus = remember { HubFocus() }
    val context = HubRowContext(ui, cards, actions, heroState, focus)
    val providerFolders = remember(ui.railItems) {
        ui.railItems.filter { it.key is LiveKey.Folder && !it.sealed }
    }
    val visibleRowKeys = remember(
        ui.continueItems.isNotEmpty(), ui.favoriteItems.isNotEmpty(), ui.topRatedItems.isNotEmpty(), ui.recentItems.isNotEmpty(), providerFolders,
    ) {
        hubRowKeys(ui, providerFolders)
    }
    HubFocusEffects(context, visibleRowKeys, listState, onEntryHook)

    HeroPage(
        state = heroState,
        topBar = monoBrowse.topBar,
        listState = listState,
        rowAreaKey = visibleRowKeys.firstOrNull(),
        onBackFromRows = monoBrowse.onFocusBar,
        hero = { heroMod -> HubHero(context, heroMod) },
        modifier = modifier,
    ) {
        continueRow(context)
        myListRow(context)
        row(HUB_ROW_CATEGORIES, visible = true) { CategoriesRow(context) }
        highlightRows(context)
        categoryRows(context, providerFolders)
    }
}

internal fun <T : Any> hubRowKeys(ui: MonoHubUi<T>, providerFolders: List<LiveRailItem>): List<String> = buildList {
    if (ui.continueItems.isNotEmpty()) add(HUB_ROW_CONTINUE)
    if (ui.favoriteItems.isNotEmpty()) add(HUB_ROW_MY_LIST)
    add(HUB_ROW_CATEGORIES)
    if (ui.topRatedItems.isNotEmpty()) add(HUB_ROW_TOP_RATED)
    if (ui.recentItems.isNotEmpty()) add(HUB_ROW_RECENT)
    providerFolders.forEach { add(hubCategoryRowKey((it.key as LiveKey.Folder).id)) }
}

/** The tab-bar entry hook, and focus back on the row that was left. */
@Composable
private fun <T : Any> HubFocusEffects(
    context: HubRowContext<T>,
    visibleRowKeys: List<String>,
    listState: LazyListState,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
) {
    val hasHero = context.ui.heroSlides.isNotEmpty()
    DisposableEffect(onEntryHook, hasHero) {
        onEntryHook?.invoke {
            val heroState = context.heroState
            runCatching { if (hasHero) heroState.play.requestFocus() else heroState.firstRow.requestFocus() }
                .getOrDefault(false)
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    // Focus back on the row left: scroll its row into the page once; the card (or chip) itself takes focus
    // when it is placed (see restoreFocusWhenPlaced). If it never shows, one timer hands focus to the entry.
    val restoreRowKey = context.ui.restoreRowKey
    val toEntry = {
        runCatching { if (hasHero) context.heroState.play.requestFocus() else context.heroState.firstRow.requestFocus() }
        context.actions.onConsumedReturnTarget()
    }
    LaunchedEffect(restoreRowKey, visibleRowKeys) {
        val targetRow = restoreRowKey ?: return@LaunchedEffect
        val idx = visibleRowKeys.indexOf(targetRow)
        // A row that is not there yet (still loading) is waited for; the timer below ends the wait.
        if (idx >= 0) runCatching { listState.scrollToItem(idx) }
    }
    RestoreGiveUp(pending = restoreRowKey != null, onGiveUp = toEntry)
}

@Composable
private fun <T : Any> HubHero(context: HubRowContext<T>, modifier: Modifier) {
    val ui = context.ui
    val actions = context.actions
    val slideContents = remember(ui.heroSlides) { ui.heroSlides.map { it.second } }
    HeroCarousel(
        slides = slideContents,
        state = context.heroState,
        playLabel = stringResource(R.string.hero_watch_now),
        onPlay = { ui.heroSlides.getOrNull(context.focus.activeSlide)?.first?.let(actions.onPlayHero) },
        detailsLabel = stringResource(R.string.details_more_details),
        onDetails = {
            ui.heroSlides.getOrNull(context.focus.activeSlide)?.first?.let { item ->
                actions.onOpenDetails(item, "hero", context.cards.id(item))
            }
        },
        onSlideChanged = { index ->
            context.focus.activeSlide = index
            ui.heroSlides.getOrNull(index)?.first?.let(actions.onItemFocused)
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
    ContentRow(
        title = stringResource(R.string.search_continue),
        items = ui.continueItems,
        key = { context.cards.id(it) },
        initialFocusedKey = ui.restoreCardKey.takeIf { ui.restoreRowKey == HUB_ROW_CONTINUE },
        focusedCardRequester = context.focus.requester(HUB_ROW_CONTINUE),
        listState = context.focus.listState(HUB_ROW_CONTINUE),
        restoreKey = ui.restoreCardKey.takeIf { ui.restoreRowKey == HUB_ROW_CONTINUE },
        onRestored = context.actions.onConsumedReturnTarget,
    ) { item -> ContinueCard(context, item) }
}

/** 16:9: TMDB's backdrop, else the provider's, else the poster beside the title. */
@Composable
private fun <T : Any> ContinueCard(context: HubRowContext<T>, item: T) {
    val cards = context.cards
    val tmdbBackdrop = cards.art(item)?.backdropUrl
    val picture = chooseCardPicture(tmdbBackdrop, cards.providerBackdrop(item), cards.poster(item))
    var focused by remember { mutableStateOf(false) }
    MonoArtworkRequest(cards, item, needed = tmdbBackdrop == null)
    if (focused) KeepHeroCurrent(context, item)
    Box {
        LandscapeCard(
            title = cards.title(item),
            image = (picture as? CardPicture.Wide)?.url,
            poster = cards.poster(item),
            progress = context.ui.continueProgress[cards.id(item)],
            onClick = { context.actions.onOpenDetails(item, HUB_ROW_CONTINUE, cards.id(item)) },
            onLongClick = { context.actions.onLongPressItem(item) },
            modifier = Modifier.hubCardFocus(context, item) { focused = it },
        )
        MonoHoldHint(focused, cards.claimHint, Modifier.align(Alignment.TopCenter))
    }
}

/** The focused card's facts and artwork can arrive after it took focus: the hero follows. */
@Composable
private fun <T : Any> KeepHeroCurrent(context: HubRowContext<T>, item: T) {
    val content = context.actions.toHeroContent(item)
    LaunchedEffect(content) { context.heroState.onCardFocused(content) }
}

/** What focus and the Menu key do on any hub card. */
private fun <T : Any> Modifier.hubCardFocus(
    context: HubRowContext<T>,
    item: T,
    onFocus: (Boolean) -> Unit,
): Modifier = onFocusChanged {
    onFocus(it.isFocused)
    if (it.isFocused) {
        context.heroState.onCardFocused(context.actions.toHeroContent(item))
        context.actions.onItemFocused(item)
    }
}.onPreviewKeyEvent { e ->
    val menu = e.type == KeyEventType.KeyDown && e.key == Key.Menu
    if (menu) context.actions.onLongPressItem(item)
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
            seeAll = seeAll(context, stringResource(R.string.home_see_all), LiveKey.All, HUB_ROW_RECENT),
        )
    }
}

private fun <T : Any> seeAll(context: HubRowContext<T>, label: String, key: LiveKey, rowKey: String) = SeeAll(
    label = label,
    width = CardSizes.homePosterWidth,
    height = CardSizes.homePosterHeight,
    onClick = { context.actions.onOpenGrid(key, rowKey, "__see_all__") },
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
            returnCardKey = ui.restoreCardKey.takeIf { ui.restoreRowKey == HUB_ROW_CATEGORIES },
        ),
        onOpenAllCategories = { context.actions.onOpenCategoryPicker(HUB_ROW_CATEGORIES, CARD_ALL_CATEGORIES) },
        onOpenCategory = { key, cardKey -> context.actions.onOpenGrid(key, HUB_ROW_CATEGORIES, cardKey) },
        onRestored = context.actions.onConsumedReturnTarget,
    )
}

private fun <T : Any> HeroRows.categoryRows(context: HubRowContext<T>, folders: List<LiveRailItem>) {
    folders.forEach { folder ->
        val folderId = (folder.key as LiveKey.Folder).id
        row(hubCategoryRowKey(folderId), visible = true) { CategoryPreviewRow(context, folder, folderId) }
    }
}

@Composable
private fun <T : Any> CategoryPreviewRow(context: HubRowContext<T>, folder: LiveRailItem, folderId: Long) {
    val rowKey = hubCategoryRowKey(folderId)
    LaunchedEffect(folderId) { context.actions.onRequestCategoryPreview(folderId) }
    val label = monoVodCategoryLabel(folder, context.ui.allLabelRes)
    val count = context.ui.categoryCounts[folderId]
    val preview = context.ui.categoryPreviews[folderId]
    if (preview == null) {
        MonoVodSkeletonRow(title = label)
    } else if (preview.isNotEmpty()) {
        val seeAllLabel = if (count != null && count > 0) {
            stringResource(R.string.browse_see_all_count, count.toString().westernDigits())
        } else {
            stringResource(R.string.home_see_all)
        }
        MonoVodPosterRow(
            context = context,
            title = label,
            rowKey = rowKey,
            items = preview,
            seeAll = seeAll(context, seeAllLabel, folder.key, rowKey),
        )
    }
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
    ContentRow(
        title = title,
        items = items,
        key = { cards.id(it) },
        seeAll = seeAll,
        focusedCardRequester = context.focus.requester(rowKey),
        listState = context.focus.listState(rowKey),
        initialFocusedKey = context.ui.restoreCardKey.takeIf { context.ui.restoreRowKey == rowKey },
        restoreKey = context.ui.restoreCardKey.takeIf { context.ui.restoreRowKey == rowKey },
        onRestored = context.actions.onConsumedReturnTarget,
    ) { item -> HubCard(context, rowKey, item) }
}

@Composable
private fun <T : Any> HubCard(context: HubRowContext<T>, rowKey: String, item: T) {
    val cards = context.cards
    val (rating, ratingSource) = cards.rating(item)
    val poster = cards.poster(item)
    var focused by remember { mutableStateOf(false) }
    MonoArtworkRequest(cards, item, needed = poster == null)
    if (focused) KeepHeroCurrent(context, item)
    Box {
        PosterCard(
            title = cards.title(item),
            image = poster,
            fallbackImage = cards.posterFallback(item),
            onImageError = { cards.requestArtwork(item) },
            year = cards.year(item),
            rating = rating,
            ratingSource = ratingSource,
            showCaption = false,
            width = CardSizes.homePosterWidth,
            height = CardSizes.homePosterHeight,
            onClick = { context.actions.onOpenDetails(item, rowKey, cards.id(item)) },
            onLongClick = { context.actions.onLongPressItem(item) },
            modifier = Modifier.hubCardFocus(context, item) { focused = it },
        )
        MonoHoldHint(focused, cards.claimHint, Modifier.align(Alignment.TopCenter))
    }
}
