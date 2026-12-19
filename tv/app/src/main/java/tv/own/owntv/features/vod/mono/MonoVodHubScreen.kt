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
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.PosterSkeleton
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val HUB_ROW_CONTINUE = "hub_continue"
internal const val HUB_ROW_TOP_RATED = "hub_top_rated"
internal const val HUB_ROW_RECENT = "hub_recent"
internal const val HUB_ROW_CATEGORIES = "hub_categories"
internal fun hubCategoryRowKey(categoryId: Long): String = "hub_cat_$categoryId"

/**
 * Level 1 — Prime Browse Hub for Movies & Series inside `MonoShell`.
 * Reuses `For You`'s exact 2-state `HeroPage` + `HeroCarousel` + `HeroTrailer` + `2:3` portrait rows,
 * with viewport-lazy provider category rows and a horizontal Categories quick-access strip.
 */
@Composable
internal fun <T : Any> MonoVodHubScreen(
    monoBrowse: MonoBrowseHost,
    allLabelRes: Int,
    allCount: Int,
    heroSlides: List<Pair<T, HeroContent>>,
    heroTrailerKeys: List<String?>,
    trailerAllowed: Boolean,
    continueItems: List<T>,
    topRatedItems: List<T>,
    recentItems: List<T>,
    railItems: List<LiveRailItem>,
    categoryCounts: Map<Long, Int>,
    categoryPreviews: Map<Long, List<T>>,
    continueProgress: Map<Long, Float>,
    restoreRowKey: String?,
    restoreCardKey: Any?,
    onConsumedReturnTarget: (String, Any) -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    itemId: (T) -> Long,
    itemTitle: (T) -> String,
    itemPoster: (T) -> String?,
    itemYear: (T) -> String?,
    itemRating: (T) -> Pair<Double?, RatingSource>,
    toHeroContent: (T) -> HeroContent,
    onItemFocused: (T) -> Unit,
    onPlayHero: (T) -> Unit,
    onOpenDetails: (T, String, Any) -> Unit,
    onLongPressItem: (T) -> Unit,
    onRequestCategoryPreview: (Long) -> Unit,
    onOpenCategoryPicker: (String, Any) -> Unit,
    onOpenGrid: (LiveKey, SortMode?, String, Any) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val heroState = monoBrowse.heroState
    val rowRequesters = remember { HashMap<String, FocusRequester>() }
    fun rowRequester(key: String): FocusRequester = rowRequesters.getOrPut(key) { FocusRequester() }
    val rowListStates = remember { HashMap<String, LazyListState>() }
    fun rowListState(key: String): LazyListState = rowListStates.getOrPut(key) { LazyListState() }
    var activeSlideIdx by remember { mutableIntStateOf(0) }

    val providerFolders = remember(railItems) {
        railItems.filter { it.key is LiveKey.Folder && !it.sealed }
    }
    val visibleRowKeys = remember(continueItems.isNotEmpty(), topRatedItems.isNotEmpty(), recentItems.isNotEmpty(), providerFolders) {
        buildList {
            if (continueItems.isNotEmpty()) add(HUB_ROW_CONTINUE)
            if (topRatedItems.isNotEmpty()) add(HUB_ROW_TOP_RATED)
            if (recentItems.isNotEmpty()) add(HUB_ROW_RECENT)
            add(HUB_ROW_CATEGORIES)
            providerFolders.forEach { add(hubCategoryRowKey((it.key as LiveKey.Folder).id)) }
        }
    }

    DisposableEffect(onEntryHook, heroSlides.isNotEmpty()) {
        onEntryHook?.invoke {
            if (heroSlides.isNotEmpty()) {
                runCatching { heroState.play.requestFocus() }.getOrDefault(false)
            } else {
                runCatching { heroState.firstRow.requestFocus() }.getOrDefault(false)
            }
        }
        onDispose { onEntryHook?.invoke(null) }
    }

    LaunchedEffect(restoreRowKey, visibleRowKeys) {
        val targetRow = restoreRowKey ?: return@LaunchedEffect
        val idx = visibleRowKeys.indexOf(targetRow)
        if (idx < 0) return@LaunchedEffect
        // Returning from Level 2: the row's remembered card (set via initialFocusedKey) is re-focused;
        // requestFocus brings it into view. Retry while the row composes.
        runCatching { listState.scrollToItem(idx) }
        repeat(16) {
            withFrameNanos { }
            if (runCatching { rowRequester(targetRow).requestFocus() }.getOrDefault(false)) {
                onConsumedReturnTarget(targetRow, restoreCardKey ?: "__row_head__")
                return@LaunchedEffect
            }
            delay(40)
        }
        onConsumedReturnTarget(targetRow, restoreCardKey ?: "__row_head__")
    }

    val slideContents = remember(heroSlides) { heroSlides.map { it.second } }
    val firstRowKey = visibleRowKeys.firstOrNull()

    HeroPage(
        state = heroState,
        topBar = monoBrowse.topBar,
        listState = listState,
        rowAreaKey = firstRowKey,
        onBackFromRows = monoBrowse.onFocusBar,
        hero = { heroMod ->
            HeroCarousel(
                slides = slideContents,
                state = heroState,
                playLabel = stringResource(R.string.hero_watch_now),
                onPlay = { heroSlides.getOrNull(activeSlideIdx)?.first?.let(onPlayHero) },
                detailsLabel = stringResource(R.string.details_more_details),
                onDetails = {
                    heroSlides.getOrNull(activeSlideIdx)?.first?.let { item ->
                        onOpenDetails(item, "hero", itemId(item))
                    }
                },
                onSlideChanged = { idx ->
                    activeSlideIdx = idx
                    heroSlides.getOrNull(idx)?.first?.let(onItemFocused)
                },
                trailerKeys = heroTrailerKeys,
                trailerAllowed = trailerAllowed,
                modifier = heroMod,
            )
        },
        modifier = modifier,
    ) {
        row(HUB_ROW_CONTINUE, visible = continueItems.isNotEmpty()) {
            MonoVodPosterRow(
                title = stringResource(R.string.search_continue),
                rowKey = HUB_ROW_CONTINUE,
                items = continueItems,
                seeAll = null,
                initialFocusedKey = if (restoreRowKey == HUB_ROW_CONTINUE) restoreCardKey else null,
                focusedCardRequester = rowRequester(HUB_ROW_CONTINUE),
                itemId = itemId,
                itemTitle = itemTitle,
                itemPoster = itemPoster,
                itemYear = itemYear,
                itemRating = itemRating,
                itemProgress = { continueProgress[itemId(it)] },
                onFocused = { item ->
                    heroState.onCardFocused(toHeroContent(item))
                    onItemFocused(item)
                },
                onClick = { item -> onOpenDetails(item, HUB_ROW_CONTINUE, itemId(item)) },
                onLongClick = onLongPressItem,
                listState = rowListState(HUB_ROW_CONTINUE),
            )
        }
        row(HUB_ROW_TOP_RATED, visible = topRatedItems.isNotEmpty()) {
            MonoVodPosterRow(
                title = stringResource(R.string.browse_row_top_rated),
                rowKey = HUB_ROW_TOP_RATED,
                items = topRatedItems,
                seeAll = SeeAll(
                    label = stringResource(R.string.home_see_all),
                    width = CardSizes.homePosterWidth,
                    height = CardSizes.homePosterHeight,
                    onClick = { onOpenGrid(LiveKey.All, SortMode.RATING, HUB_ROW_TOP_RATED, "__see_all__") },
                ),
                initialFocusedKey = null,
                focusedCardRequester = rowRequester(HUB_ROW_TOP_RATED),
                itemId = itemId,
                itemTitle = itemTitle,
                itemPoster = itemPoster,
                itemYear = itemYear,
                itemRating = itemRating,
                itemProgress = { null },
                onFocused = { item ->
                    heroState.onCardFocused(toHeroContent(item))
                    onItemFocused(item)
                },
                onClick = { item -> onOpenDetails(item, HUB_ROW_TOP_RATED, itemId(item)) },
                onLongClick = onLongPressItem,
                listState = rowListState(HUB_ROW_TOP_RATED),
            )
        }
        row(HUB_ROW_RECENT, visible = recentItems.isNotEmpty()) {
            MonoVodPosterRow(
                title = stringResource(R.string.settings_sort_date_added),
                rowKey = HUB_ROW_RECENT,
                items = recentItems,
                seeAll = SeeAll(
                    label = stringResource(R.string.home_see_all),
                    width = CardSizes.homePosterWidth,
                    height = CardSizes.homePosterHeight,
                    onClick = { onOpenGrid(LiveKey.All, SortMode.DATE_ADDED, HUB_ROW_RECENT, "__see_all__") },
                ),
                initialFocusedKey = null,
                focusedCardRequester = rowRequester(HUB_ROW_RECENT),
                itemId = itemId,
                itemTitle = itemTitle,
                itemPoster = itemPoster,
                itemYear = itemYear,
                itemRating = itemRating,
                itemProgress = { null },
                onFocused = { item ->
                    heroState.onCardFocused(toHeroContent(item))
                    onItemFocused(item)
                },
                onClick = { item -> onOpenDetails(item, HUB_ROW_RECENT, itemId(item)) },
                onLongClick = onLongPressItem,
                listState = rowListState(HUB_ROW_RECENT),
            )
        }
        row(HUB_ROW_CATEGORIES, visible = true) {
            MonoVodCategoriesStrip(
                railItems = railItems,
                allLabelRes = allLabelRes,
                allCount = allCount,
                categoryCounts = categoryCounts,
                rowRequester = rowRequester(HUB_ROW_CATEGORIES),
                returnCardKey = if (restoreRowKey == HUB_ROW_CATEGORIES) restoreCardKey else null,
                onOpenAllCategories = { onOpenCategoryPicker(HUB_ROW_CATEGORIES, "all_categories") },
                onOpenCategory = { key, cardKey -> onOpenGrid(key, null, HUB_ROW_CATEGORIES, cardKey) },
            )
        }
        providerFolders.forEach { folderItem ->
            val folderId = (folderItem.key as LiveKey.Folder).id
            val rKey = hubCategoryRowKey(folderId)
            row(rKey, visible = true) {
                LaunchedEffect(folderId) { onRequestCategoryPreview(folderId) }
                val label = monoVodCategoryLabel(folderItem, allLabelRes)
                val catCount = categoryCounts[folderId]
                val preview = categoryPreviews[folderId]
                if (preview == null) {
                    MonoVodSkeletonRow(title = label)
                } else if (preview.isNotEmpty()) {
                    val seeAllLabel = if (catCount != null && catCount > 0) {
                        stringResource(R.string.browse_see_all_count, catCount.toString().westernDigits())
                    } else {
                        stringResource(R.string.home_see_all)
                    }
                    MonoVodPosterRow(
                        title = label,
                        rowKey = rKey,
                        items = preview,
                        seeAll = SeeAll(
                            label = seeAllLabel,
                            width = CardSizes.homePosterWidth,
                            height = CardSizes.homePosterHeight,
                            onClick = { onOpenGrid(folderItem.key, null, rKey, "__see_all__") },
                        ),
                        initialFocusedKey = null,
                        focusedCardRequester = rowRequester(rKey),
                        itemId = itemId,
                        itemTitle = itemTitle,
                        itemPoster = itemPoster,
                        itemYear = itemYear,
                        itemRating = itemRating,
                        itemProgress = { null },
                        onFocused = { item ->
                            heroState.onCardFocused(toHeroContent(item))
                            onItemFocused(item)
                        },
                        onClick = { item -> onOpenDetails(item, rKey, itemId(item)) },
                        onLongClick = onLongPressItem,
                        listState = rowListState(rKey),
                    )
                }
            }
        }
    }
}

@Composable
private fun <T : Any> MonoVodPosterRow(
    title: String,
    rowKey: String,
    items: List<T>,
    seeAll: SeeAll?,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    itemId: (T) -> Long,
    itemTitle: (T) -> String,
    itemPoster: (T) -> String?,
    itemYear: (T) -> String?,
    itemRating: (T) -> Pair<Double?, RatingSource>,
    itemProgress: (T) -> Float?,
    onFocused: (T) -> Unit,
    onClick: (T) -> Unit,
    onLongClick: (T) -> Unit,
    listState: LazyListState,
) {
    ContentRow(
        title = title,
        items = items,
        key = { itemId(it) },
        seeAll = seeAll,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        listState = listState,
    ) { item ->
        val (rating, ratingSource) = itemRating(item)
        val progress = itemProgress(item)?.coerceIn(0f, 1f)
        Box {
            PosterCard(
                title = itemTitle(item),
                image = itemPoster(item),
                year = itemYear(item),
                rating = rating,
                ratingSource = ratingSource,
                showCaption = false,
                width = CardSizes.homePosterWidth,
                height = CardSizes.homePosterHeight,
                onClick = { onClick(item) },
                onLongClick = { onLongClick(item) },
                modifier = Modifier
                    .onFocusChanged { if (it.isFocused) onFocused(item) }
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.Menu) { onLongClick(item); true } else false
                    },
            )
            if (progress != null && progress > 0.02f && progress < 0.96f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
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
        }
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
