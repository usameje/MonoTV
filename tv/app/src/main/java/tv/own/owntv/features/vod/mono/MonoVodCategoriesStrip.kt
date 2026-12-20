package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PosterSkeleton
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val CARD_ALL_CATEGORIES = "all_categories"
internal const val CARD_FILTER_SORT = "filter_sort"

/** What the strip shows. */
internal class MonoCategoriesUi(
    val railItems: List<LiveRailItem>,
    val allLabelRes: Int,
    val allCount: Int,
    val categoryCounts: Map<Long, Int>,
    val returnCardKey: Any?,
)

private fun quickCategories(railItems: List<LiveRailItem>): List<LiveRailItem> =
    railItems.filter { it.key == LiveKey.All || it.key == LiveKey.Favorites || it.key == LiveKey.History } +
        railItems.filter { it.key is LiveKey.Folder && !it.sealed }.take(12)

/** The quick-access chips: `All categories`, `Filter & sort`, then All, Favorites, History and folders. */
@Composable
internal fun MonoVodCategoriesStrip(
    ui: MonoCategoriesUi,
    rowRequester: FocusRequester,
    onOpenAllCategories: () -> Unit,
    onOpenFilterSort: () -> Unit,
    onOpenCategory: (LiveKey, Any) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val quickItems = remember(ui.railItems) { quickCategories(ui.railItems) }
    fun returning(cardKey: Any) =
        if ((ui.returnCardKey ?: CARD_ALL_CATEGORIES) == cardKey) Modifier.focusRequester(rowRequester) else Modifier
    // The space to the next row's title belongs to the row, as in ContentRow.
    Column(Modifier.fillMaxWidth().padding(bottom = spacing.rowGap)) {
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
            item(key = CARD_ALL_CATEGORIES, contentType = "mono_cat_tile") {
                CategoryQuickTile(
                    label = stringResource(R.string.browse_all_categories),
                    icon = OwnTVIcon.LIST,
                    count = null,
                    onClick = onOpenAllCategories,
                    modifier = returning(CARD_ALL_CATEGORIES),
                )
            }
            item(key = CARD_FILTER_SORT, contentType = "mono_cat_tile") {
                CategoryQuickTile(
                    label = stringResource(R.string.browse_filter_sort),
                    icon = OwnTVIcon.SORT,
                    count = null,
                    onClick = onOpenFilterSort,
                    modifier = returning(CARD_FILTER_SORT),
                )
            }
            items(quickItems, key = { it.key.toString() }, contentType = { "mono_cat_tile" }) { item ->
                val cardKey = item.key.toString()
                val count = when (val k = item.key) {
                    LiveKey.All -> ui.allCount.takeIf { it > 0 }
                    is LiveKey.Folder -> ui.categoryCounts[k.id]?.takeIf { it > 0 }
                    else -> null
                }
                CategoryQuickTile(
                    label = monoVodCategoryLabel(item, ui.allLabelRes),
                    icon = item.icon,
                    count = count,
                    onClick = { onOpenCategory(item.key, cardKey) },
                    modifier = returning(cardKey),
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
        Row(
            Modifier.padding(horizontal = spacing.tvSafeHorizontal),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            repeat(6) { PosterSkeleton() }
        }
    }
}
