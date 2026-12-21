package tv.own.owntv.features.vod.mono

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.MonoRatingRing
import tv.own.owntv.ui.shared.components.formatRatingThreshold

/** One row of the sort section: its own icon, its label and the line that says what it does. */
internal class SortChoice(
    val mode: SortMode,
    @StringRes val label: Int,
    @StringRes val hint: Int,
    val icon: OwnTVIcon,
)

/** Newest first, best rated, A to Z, then the playlist's own order; every row has its own mark and hint. */
internal val SortChoices = listOf(
    SortChoice(SortMode.DATE_ADDED, R.string.settings_sort_date_added, R.string.content_sort_date_added_hint, OwnTVIcon.CALENDAR),
    SortChoice(SortMode.RATING, R.string.content_sort_highest_rated, R.string.content_sort_highest_rated_hint, OwnTVIcon.STAR),
    SortChoice(SortMode.ALPHA, R.string.settings_sort_alpha, R.string.browse_sort_alpha_hint, OwnTVIcon.SORT_AZ),
    SortChoice(SortMode.PLAYLIST, R.string.content_sort_provider_order, R.string.content_sort_provider_order_hint, OwnTVIcon.SORT_PROVIDER),
)

/**
 * Filter & sort for Movies and Series, in the shared side panel: a sort section (every row with its own
 * icon and hint) and a minimum IMDb rating section (the badge's score ring leads each row; the check marks the choice). Picking a row applies it and
 * closes the panel. Favorites and History have one fixed order, so their sort section is a single disabled
 * row. Back closes it.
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
    MonoSidePanelSection(
        text = stringResource(if (series) R.string.content_sort_series_title else R.string.content_sort_movies_title),
        icon = { tint -> OwnTVIcon(OwnTVIcon.SORT, tint, Modifier.size(18.dp)) },
    )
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
            subtitle = stringResource(choice.hint),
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
    MonoSidePanelSection(
        text = stringResource(R.string.rating_filter_minimum_title),
        hint = stringResource(R.string.rating_filter_minimum_hint),
        icon = { tint -> OwnTVIcon(OwnTVIcon.STAR, tint, Modifier.size(18.dp)) },
    )
    RatingFilterOption.entries.forEach { option ->
        // The score ring of the rating badge in the icon column: the threshold's own colour, empty for "All ratings".
        val score = option.minimumRatingX10?.let { it / 10.0 }
        MonoSidePanelItem(
            text = ratingFilterPanelLabel(option),
            checked = option == current,
            onClick = { onPick(option) },
            leadingContent = { tint, focused -> MonoRatingRing(score, tint, colored = !focused) },
            modifier = if (option == current && focus != null) Modifier.focusRequester(focus) else Modifier,
        )
    }
}

/** The row label: "All ratings", or "7.0 and up" (never a bare "7.0+"). */
@Composable
private fun ratingFilterPanelLabel(option: RatingFilterOption): String =
    option.minimumRatingX10?.let { stringResource(R.string.rating_filter_and_up, formatRatingThreshold(it)) }
        ?: stringResource(R.string.rating_filter_all_ratings)
