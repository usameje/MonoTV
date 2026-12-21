package tv.own.owntv.features.vod.mono

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.mono.MonoMenuGroupLabel
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.ratingFilterLabel
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val SLIDE_MS = 220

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
 * Filter & sort for Movies and Series: a panel sliding in from the end edge over a dimmed page, the
 * same family as the Hold-OK panel. An IMDb minimum and a sort order; picking either applies it and
 * closes the panel. Favorites and History have one fixed order, so their sort section is a single
 * disabled row. Back closes it.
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
    val slide = remember { Animatable(1f) }
    val spec = ownTvTween<Float>(SLIDE_MS)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(Unit) {
        slide.animateTo(0f, spec)
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    BackHandler { onDismiss() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        val colors = MonoThemeTokens.colors
        val spacing = MonoThemeTokens.spacing
        Box(
            Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                Modifier
                    .width(360.dp)
                    .fillMaxHeight()
                    .graphicsLayer { translationX = size.width * slide.value * if (rtl) -1f else 1f }
                    .background(colors.popupSurface)
                    .padding(horizontal = spacing.lg, vertical = spacing.tvSafeVertical)
                    .verticalScroll(rememberScrollState())
                    .trapAllFocusExit()
                    .focusGroup(),
            ) {
                MonoText(
                    text = stringResource(R.string.browse_filter_sort),
                    style = MonoThemeTokens.typography.heading,
                    color = colors.onBackground,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                )
                SortSection(series, sortMode, fixedOrder, focus.takeUnless { fixedOrder }, onPickSort)
                RatingSection(ratingFilter, focus.takeIf { fixedOrder }, onPickRating)
            }
        }
    }
}

@Composable
private fun SortSection(
    series: Boolean,
    current: SortMode,
    fixedOrder: Boolean,
    focus: FocusRequester?,
    onPick: (SortMode) -> Unit,
) {
    MonoMenuGroupLabel(stringResource(if (series) R.string.content_sort_series_title else R.string.content_sort_movies_title))
    if (fixedOrder) {
        MonoMenuItem(
            text = stringResource(R.string.content_newest_first),
            icon = OwnTVIcon.CALENDAR,
            enabled = false,
            checked = true,
            onClick = {},
        )
        return
    }
    SortChoices.forEach { choice ->
        MonoMenuItem(
            text = stringResource(choice.label),
            subtitle = stringResource(choice.hint),
            icon = choice.icon,
            checked = choice.mode == current,
            onClick = { onPick(choice.mode) },
            modifier = if (choice.mode == current && focus != null) Modifier.focusRequester(focus) else Modifier,
        )
    }
}

@Composable
private fun RatingSection(current: RatingFilterOption, focus: FocusRequester?, onPick: (RatingFilterOption) -> Unit) {
    MonoMenuGroupLabel(stringResource(R.string.rating_filter_imdb))
    RatingFilterOption.entries.forEach { option ->
        MonoMenuItem(
            text = ratingFilterLabel(option),
            icon = OwnTVIcon.STAR,
            checked = option == current,
            onClick = { onPick(option) },
            modifier = if (option == current && focus != null) Modifier.focusRequester(focus) else Modifier,
        )
    }
}
