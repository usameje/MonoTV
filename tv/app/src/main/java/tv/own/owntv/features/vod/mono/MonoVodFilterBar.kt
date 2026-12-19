package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPopupHost
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingFilterRow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Compact Mono filter & sort bar sitting directly above the poster grid:
 * IMDb rating filter pills (`All · 6.0+ · 7.0+ · 7.5+ · 8.0+`) + Sort trigger pill.
 * Zero Stage controls; Up moves to the top `TabBar`, Down moves into the poster grid.
 */
@Composable
internal fun MonoVodFilterBar(
    ratingFilter: RatingFilterOption,
    sortMode: SortMode,
    fixedOrder: Boolean,
    onSelectRating: (RatingFilterOption) -> Unit,
    onOpenSortMenu: () -> Unit,
    onUpToTopBar: () -> Unit,
    onDownToGrid: () -> Unit,
    filterBarFocus: FocusRequester,
    sortFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUpToTopBar(); true }
                    Key.DirectionDown -> { onDownToGrid(); true }
                    else -> false
                }
            }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RatingFilterRow(
            selected = ratingFilter,
            onSelected = onSelectRating,
            modifier = Modifier.focusRequester(filterBarFocus),
        )
        Spacer(Modifier.weight(1f))
        if (fixedOrder) {
            MonoVodFixedSortChip(label = stringResource(R.string.content_newest_first))
        } else {
            MonoVodSortChip(
                label = monoVodSortLabel(sortMode),
                onClick = onOpenSortMenu,
                modifier = Modifier.focusRequester(sortFocus),
            )
        }
    }
}

@Composable
internal fun MonoVodSortChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier
            .background(bg, MonoThemeTokens.shapes.pill)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SORT, fg, Modifier.size(15.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
}

@Composable
internal fun MonoVodFixedSortChip(label: String) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier
            .background(colors.surface.copy(alpha = 0.72f), MonoThemeTokens.shapes.pill)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SORT, colors.onSurfaceMuted, Modifier.size(14.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Near-opaque Mono sort picker popup (replaces OwnTV Stage `VodSortMenu`). */
@Composable
internal fun MonoVodSortMenu(
    series: Boolean,
    current: SortMode,
    onPick: (SortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { firstFocus.requestFocus() } }
    val choices = listOf(
        Triple(SortMode.DATE_ADDED, R.string.settings_sort_date_added, R.string.content_sort_date_added_hint),
        Triple(SortMode.RATING, R.string.content_sort_highest_rated, R.string.content_sort_highest_rated_hint),
        Triple(SortMode.ALPHA, R.string.settings_sort_alpha, null),
        Triple(SortMode.PLAYLIST, R.string.content_sort_provider_order, R.string.content_sort_provider_order_hint),
    )
    MonoMenuPopupHost(width = 360.dp, onDismiss = onDismiss, alignment = Alignment.CenterEnd) {
        MonoMenuHeader(
            title = stringResource(if (series) R.string.content_sort_series_title else R.string.content_sort_movies_title),
            subtitle = stringResource(R.string.content_sort_applies_hint),
        )
        choices.forEach { (mode, labelRes, _) ->
            MonoMenuItem(
                text = stringResource(labelRes),
                icon = OwnTVIcon.SORT,
                checked = mode == current,
                onClick = { onPick(mode); onDismiss() },
                modifier = if (mode == current) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
}

@Composable
internal fun monoVodSortLabel(mode: SortMode): String = stringResource(
    when (mode) {
        SortMode.PLAYLIST -> R.string.content_sort_provider_order
        SortMode.ALPHA -> R.string.settings_sort_alpha
        SortMode.RATING -> R.string.content_sort_highest_rated
        SortMode.DATE_ADDED -> R.string.settings_sort_date_added
    },
)
