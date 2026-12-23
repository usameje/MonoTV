package tv.own.owntv.features.vod.mono

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.formatRatingThreshold
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** One row of the sort section: its own icon and its label. */
internal class SortChoice(val mode: SortMode, @StringRes val label: Int, val icon: OwnTVIcon)

/** Newest first, best rated, A to Z, then the playlist's own order. */
internal val SortChoices = listOf(
    SortChoice(SortMode.DATE_ADDED, R.string.content_newest_first, OwnTVIcon.CALENDAR),
    SortChoice(SortMode.RATING, R.string.content_sort_highest_rated, OwnTVIcon.STAR),
    SortChoice(SortMode.ALPHA, R.string.settings_sort_alpha, OwnTVIcon.SORT_AZ),
    SortChoice(SortMode.PLAYLIST, R.string.content_sort_provider_order, OwnTVIcon.SORT_PROVIDER),
)

/**
 * Filter & sort for Movies and Series, in the shared side panel: one low row per order, and the minimum IMDb
 * ratings side by side in a single row. Picking one applies it and closes the panel. Favorites and History have
 * one fixed order, so their sort section is a single disabled row. Back closes it.
 */
@Composable
internal fun MonoFilterSortPanel(
    series: Boolean,
    sortMode: SortMode,
    ratingFilter: RatingFilterOption,
    fixedOrder: Boolean,
    onPickSort: (SortMode) -> Unit,
    onPickRating: (RatingFilterOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val topFocus = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.browse_filter_sort),
        onBack = onDismiss,
        initialFocus = focus,
        topFocus = topFocus.takeUnless { fixedOrder },
    ) {
        SortSection(series, sortMode, fixedOrder, focus.takeUnless { fixedOrder }, topFocus, onPickSort)
        RatingSection(ratingFilter, focus.takeIf { fixedOrder }, onPickRating)
    }
}

@Composable
private fun SortSection(
    series: Boolean,
    current: SortMode,
    fixedOrder: Boolean,
    focus: FocusRequester?,
    topFocus: FocusRequester,
    onPick: (SortMode) -> Unit,
) {
    MonoSidePanelSection(stringResource(if (series) R.string.content_sort_series_title else R.string.content_sort_movies_title))
    if (fixedOrder) {
        MonoSidePanelItem(
            text = stringResource(R.string.content_newest_first),
            icon = OwnTVIcon.CALENDAR,
            enabled = false,
            checked = true,
            onClick = {},
        )
        return
    }
    SortChoices.forEach { choice ->
        MonoSidePanelItem(
            text = stringResource(choice.label),
            icon = choice.icon,
            checked = choice.mode == current,
            onClick = { onPick(choice.mode) },
            modifier = when {
                choice.mode == current && focus != null -> Modifier.focusRequester(focus)
                choice === SortChoices.first() -> Modifier.focusRequester(topFocus)
                else -> Modifier
            },
        )
    }
}

@Composable
private fun RatingSection(current: RatingFilterOption, focus: FocusRequester?, onPick: (RatingFilterOption) -> Unit) {
    MonoSidePanelSection(stringResource(R.string.rating_filter_minimum_title))
    val own = remember { FocusRequester() }
    val chosen = focus ?: own
    Row(
        // Down from the orders lands on the chosen rating, not on the one that happens to stand below.
        Modifier.fillMaxWidth().focusProperties { onEnter = { runCatching { chosen.requestFocus() } } }.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
    ) {
        RatingFilterOption.entries.forEach { option ->
            RatingChoice(
                option,
                lit = option == current,
                onClick = { onPick(option) },
                // "All ratings" takes the room its words need, the numbers share the rest.
                modifier = (if (option.minimumRatingX10 == null) Modifier.widthIn(max = ALL_MAX_WIDTH) else Modifier.weight(1f))
                    .then(if (option == current) Modifier.focusRequester(chosen) else Modifier),
            )
        }
    }
}

/** One rating in a panel row's shape and colours; the chosen one is lit, as in the category lists. */
@Composable
private fun RatingChoice(option: RatingFilterOption, lit: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val score = option.minimumRatingX10?.let { formatRatingThreshold(it).westernDigits() }
    val spoken = score?.let { stringResource(R.string.rating_filter_and_up, it) } ?: stringResource(R.string.rating_filter_all_ratings)
    Box(
        modifier
            .height(MonoSidePanelDefaults.CompactRowHeight)
            .background(if (focused) colors.focusFill else if (lit) colors.buttonFill else Color.Transparent, MonoThemeTokens.shapes.medium)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { selected = lit; contentDescription = spoken }
            .then(if (score == null) Modifier.padding(start = MonoSidePanelDefaults.TextInset, end = MonoThemeTokens.spacing.sm) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = if (score == null) spoken else "$score+",
            style = MonoThemeTokens.typography.label.copy(fontWeight = if (focused || lit) FontWeight.SemiBold else FontWeight.Medium).control(),
            color = if (focused) colors.onFocus else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = if (score == null) TextDirection.Content else TextDirection.Ltr,
        )
    }
}

private val ALL_MAX_WIDTH = 172.dp
