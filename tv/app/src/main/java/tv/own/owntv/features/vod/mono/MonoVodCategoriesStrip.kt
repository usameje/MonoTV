package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.restoreFocusWhenPlaced
import tv.own.owntv.ui.components.mono.HomePosterSkeleton
import tv.own.owntv.ui.shared.components.MonoCountBadge
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val CARD_ALL_CATEGORIES = "all_categories"

/** What the strip shows. */
internal class MonoCategoriesUi(
    val railItems: List<LiveRailItem>,
    val allLabelRes: Int,
    val allCount: Int,
    val categoryCounts: Map<Long, Int>,
    val returnCardKey: Any?,
)

/** The strip's chips after `All categories`: All, then the first provider categories. Favorites live in My List, History in Library. */
internal fun quickCategories(railItems: List<LiveRailItem>): List<LiveRailItem> =
    railItems.filter { it.key == LiveKey.All } +
        railItems.filter { it.key is LiveKey.Folder && !it.sealed }.take(12)

/**
 * Scrolls a focused chip only as far as it takes to show it with [insetPx] of room: nothing while it is
 * already inside, the least that clears the end edge, and back to the start inset (never beyond it).
 * Positions are physical, so it holds in right-to-left too. Unlike ContentRow's start-aligned spec it
 * does not drag each focused chip to the start edge, so the first chip stays on the page's start edge.
 */
@OptIn(ExperimentalFoundationApi::class)
private class MinimalScrollBringIntoViewSpec(private val insetPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val inset = insetPx.coerceIn(0f, ((containerSize - size) / 2f).coerceAtLeast(0f))
        val toStart = offset - inset
        val toEnd = (offset + size) - (containerSize - inset)
        return when {
            toStart < 0f -> toStart
            toEnd > 0f -> minOf(toEnd, toStart)
            else -> 0f
        }
    }

    override fun equals(other: Any?): Boolean = other is MinimalScrollBringIntoViewSpec && other.insetPx == insetPx
    override fun hashCode(): Int = insetPx.hashCode()
}

/** The quick-access chips: `All categories`, then All and the first provider categories.
 * The space to the next row's title belongs to this row, as in ContentRow. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoVodCategoriesStrip(
    ui: MonoCategoriesUi,
    onOpenAllCategories: () -> Unit,
    onOpenCategory: (LiveKey, Any) -> Unit,
    onRestored: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val quickItems = remember(ui.railItems) { quickCategories(ui.railItems) }
    val insetPx = with(LocalDensity.current) { spacing.tvSafeHorizontal.toPx() }
    val bringIntoViewSpec = remember(insetPx) { MinimalScrollBringIntoViewSpec(insetPx) }
    // The chip focus returns to (null: nothing pending): the row scrolls to it, it asks for focus when placed.
    val target = ui.returnCardKey
    val listState = rememberLazyListState()
    val restoreRequester = remember { FocusRequester() }
    fun returning(cardKey: Any) = Modifier.restoreFocusWhenPlaced(target != null && target == cardKey, restoreRequester, onRestored)
    if (target != null) {
        LaunchedEffect(target, quickItems) {
            val at = if (target == CARD_ALL_CATEGORIES) 0 else quickItems.indexOfFirst { it.key.toString() == target }.takeIf { it >= 0 }?.plus(1)
            if (at != null) runCatching { listState.scrollToItem(at) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = spacing.rowGap)) {
        MonoText(
            text = stringResource(R.string.content_category_browser_title),
            style = MonoThemeTokens.typography.heading,
            color = MonoThemeTokens.colors.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
        )
        Spacer(Modifier.height(spacing.md))
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                item(key = CARD_ALL_CATEGORIES, contentType = "mono_cat_tile") {
                    CategoryQuickTile(
                        label = stringResource(R.string.browse_all_categories),
                        icon = OwnTVIcon.LIST,
                        count = null,
                        onClick = onOpenAllCategories,
                        modifier = returning(CARD_ALL_CATEGORIES).onFocusChanged { if (it.isFocused) VodPerf.tileFocused(CARD_ALL_CATEGORIES) },
                    )
                }
                items(quickItems, key = { it.key.toString() }, contentType = { "mono_cat_tile" }) { item ->
                    val cardKey = item.key.toString()
                    val count = when (val k = item.key) {
                        LiveKey.All -> ui.allCount.takeIf { it > 0 }
                        is LiveKey.Folder -> ui.categoryCounts[k.id]?.takeIf { it > 0 }
                        else -> null
                    }
                    val category = monoVodCategory(item, ui.allLabelRes)
                    CategoryQuickTile(
                        label = category.name,
                        badge = category.detail,
                        icon = item.icon,
                        count = count,
                        onClick = { onOpenCategory(item.key, cardKey) },
                        modifier = returning(cardKey).onFocusChanged { if (it.isFocused) VodPerf.tileFocused(VodPerf.tileKey(item.key)) },
                    )
                }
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
    badge: String? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier
            .height(44.dp)
            .background(bg, MonoThemeTokens.shapes.medium)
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
            ).control(),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (badge != null) MonoTechBadge(badge, onFocusFill = focused)
        if (count != null) {
            MonoCountBadge(count, focused)
        }
    }
}

@Composable
internal fun MonoVodSkeletonRow(title: String) {
    val spacing = MonoThemeTokens.spacing
    Column(Modifier.fillMaxWidth().padding(bottom = spacing.rowGap)) {
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.heading,
            color = MonoThemeTokens.colors.onBackground,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
        )
        Spacer(Modifier.height(spacing.md))
        // As ContentRow lays out the hub's home posters; more than fit run off the end.
        Row(
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .padding(start = spacing.tvSafeHorizontal),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            repeat(10) { HomePosterSkeleton() }
        }
    }
}
