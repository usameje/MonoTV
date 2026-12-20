package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.components.mono.HeroRows
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.PosterSkeleton
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val HUB_ROW_CONTINUE = "hub_continue"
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
        ui.continueItems.isNotEmpty(), ui.topRatedItems.isNotEmpty(), ui.recentItems.isNotEmpty(), providerFolders,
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
        highlightRows(context)
        row(HUB_ROW_CATEGORIES, visible = true) { CategoriesRow(context) }
        categoryRows(context, providerFolders)
    }
}

private fun <T : Any> hubRowKeys(ui: MonoHubUi<T>, providerFolders: List<LiveRailItem>): List<String> = buildList {
    if (ui.continueItems.isNotEmpty()) add(HUB_ROW_CONTINUE)
    if (ui.topRatedItems.isNotEmpty()) add(HUB_ROW_TOP_RATED)
    if (ui.recentItems.isNotEmpty()) add(HUB_ROW_RECENT)
    add(HUB_ROW_CATEGORIES)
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
    val restoreRowKey = context.ui.restoreRowKey
    LaunchedEffect(restoreRowKey, visibleRowKeys) {
        val targetRow = restoreRowKey ?: return@LaunchedEffect
        val idx = visibleRowKeys.indexOf(targetRow)
        if (idx < 0) return@LaunchedEffect
        // Returning from Level 2: the row's remembered card (set via initialFocusedKey) is re-focused;
        // requestFocus brings it into view. Retry while the row composes.
        runCatching { listState.scrollToItem(idx) }
        repeat(16) {
            withFrameNanos { }
            if (runCatching { context.focus.requester(targetRow).requestFocus() }.getOrDefault(false)) {
                context.actions.onConsumedReturnTarget()
                return@LaunchedEffect
            }
            delay(40)
        }
        context.actions.onConsumedReturnTarget()
    }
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

private fun <T : Any> HeroRows.highlightRows(context: HubRowContext<T>) {
    val ui = context.ui
    row(HUB_ROW_CONTINUE, visible = ui.continueItems.isNotEmpty()) {
        MonoVodPosterRow(
            context = context,
            title = stringResource(R.string.search_continue),
            rowKey = HUB_ROW_CONTINUE,
            items = ui.continueItems,
            seeAll = null,
            progress = { ui.continueProgress[context.cards.id(it)] },
        )
    }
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
        railItems = ui.railItems,
        allLabelRes = ui.allLabelRes,
        allCount = ui.allCount,
        categoryCounts = ui.categoryCounts,
        rowRequester = context.focus.requester(HUB_ROW_CATEGORIES),
        returnCardKey = if (ui.restoreRowKey == HUB_ROW_CATEGORIES) ui.restoreCardKey else null,
        onOpenAllCategories = { context.actions.onOpenCategoryPicker(HUB_ROW_CATEGORIES, "all_categories") },
        onOpenCategory = { key, cardKey -> context.actions.onOpenGrid(key, HUB_ROW_CATEGORIES, cardKey) },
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
    progress: (T) -> Float? = { null },
) {
    val cards = context.cards
    val ui = context.ui
    ContentRow(
        title = title,
        items = items,
        key = { cards.id(it) },
        seeAll = seeAll,
        // Only these rows remember which card to return to.
        initialFocusedKey = ui.restoreCardKey.takeIf { rowKey == HUB_ROW_CONTINUE && ui.restoreRowKey == rowKey },
        focusedCardRequester = context.focus.requester(rowKey),
        listState = context.focus.listState(rowKey),
    ) { item ->
        HubCard(context, rowKey, item, progress(item)?.coerceIn(0f, 1f))
    }
}

@Composable
private fun <T : Any> HubCard(context: HubRowContext<T>, rowKey: String, item: T, progress: Float?) {
    val cards = context.cards
    val actions = context.actions
    val (rating, ratingSource) = cards.rating(item)
    Box {
        PosterCard(
            title = cards.title(item),
            image = cards.poster(item),
            year = cards.year(item),
            rating = rating,
            ratingSource = ratingSource,
            showCaption = false,
            width = CardSizes.homePosterWidth,
            height = CardSizes.homePosterHeight,
            onClick = { actions.onOpenDetails(item, rowKey, cards.id(item)) },
            onLongClick = { actions.onLongPressItem(item) },
            modifier = Modifier
                .onFocusChanged {
                    if (it.isFocused) {
                        context.heroState.onCardFocused(actions.toHeroContent(item))
                        actions.onItemFocused(item)
                    }
                }
                .onPreviewKeyEvent { e ->
                    val menu = e.type == KeyEventType.KeyDown && e.key == Key.Menu
                    if (menu) actions.onLongPressItem(item)
                    menu
                },
        )
        if (progress != null && progress > 0.02f && progress < 0.96f) {
            ResumeBar(progress, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun ResumeBar(progress: Float, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .height(3.dp)
            .background(MonoThemeTokens.colors.background.copy(alpha = 0.65f), MonoThemeTokens.shapes.pill),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress)
                .height(3.dp)
                .background(MonoThemeTokens.colors.accent, MonoThemeTokens.shapes.pill),
        )
    }
}

@Composable
private fun MonoVodCategoriesStrip(
    railItems: List<LiveRailItem>,
    allLabelRes: Int,
    allCount: Int,
    categoryCounts: Map<Long, Int>,
    rowRequester: FocusRequester,
    returnCardKey: Any?,
    onOpenAllCategories: () -> Unit,
    onOpenCategory: (LiveKey, Any) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val quickItems = remember(railItems) {
        val special = railItems.filter { it.key == LiveKey.All || it.key == LiveKey.Favorites || it.key == LiveKey.History }
        val topFolders = railItems.filter { it.key is LiveKey.Folder && !it.sealed }.take(12)
        special + topFolders
    }
    Column(Modifier.fillMaxWidth()) {
        MonoText(
            text = stringResource(R.string.content_category_browser_title),
            style = MonoThemeTokens.typography.heading,
            color = MonoThemeTokens.colors.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
        )
        Spacer(Modifier.height(spacing.md))
        LazyRow(
            contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            item(key = "all_categories", contentType = "mono_cat_tile") {
                CategoryQuickTile(
                    label = stringResource(R.string.browse_all_categories),
                    icon = OwnTVIcon.LIST,
                    count = null,
                    onClick = onOpenAllCategories,
                    modifier = if (returnCardKey == null || returnCardKey == "all_categories") Modifier.focusRequester(rowRequester) else Modifier,
                )
            }
            items(quickItems, key = { it.key.toString() }, contentType = { "mono_cat_tile" }) { item ->
                val cardKey = item.key.toString()
                val count = when (val k = item.key) {
                    LiveKey.All -> allCount.takeIf { it > 0 }
                    is LiveKey.Folder -> categoryCounts[k.id]?.takeIf { it > 0 }
                    else -> null
                }
                CategoryQuickTile(
                    label = monoVodCategoryLabel(item, allLabelRes),
                    icon = item.icon,
                    count = count,
                    onClick = { onOpenCategory(item.key, cardKey) },
                    modifier = if (returnCardKey == cardKey) Modifier.focusRequester(rowRequester) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun CategoryQuickTile(
    label: String,
    icon: OwnTVIcon?,
    count: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .height(44.dp)
            .background(bg, MonoThemeTokens.shapes.pill)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, fg, Modifier.size(16.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button.copy(
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (count != null) {
            MonoText(
                text = count.toString().westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MonoVodSkeletonRow(title: String) {
    val spacing = MonoThemeTokens.spacing
    Column(Modifier.fillMaxWidth()) {
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.heading,
            color = MonoThemeTokens.colors.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
        )
        Spacer(Modifier.height(spacing.md))
        Row(
            Modifier.padding(horizontal = spacing.tvSafeHorizontal),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            repeat(6) { PosterSkeleton() }
        }
    }
}
