package tv.own.owntv.features.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.features.library.MOVES
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.search.formatSearchCount
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val RECENT_MAX_WIDTH = 240.dp

/** Where the direction keys lead from the pills. */
internal class PillWays(val keyboard: FocusRequester, val down: FocusRequester)

/** "All" and the kinds that were found, each with its count; the one on show is marked. */
@Composable
internal fun KindPills(
    counts: List<Pair<SearchKind, Int>>,
    onShow: SearchKind?,
    focus: SearchFocus,
    ways: PillWays,
    onPick: (SearchKind?) -> Unit,
    modifier: Modifier = Modifier,
) = PillRow(focus, ways, modifier) {
    val marked = Modifier.focusRequester(focus.markedPill)
    MonoVodToolbarPill(
        label = stringResource(R.string.search_filter_all),
        icon = null,
        onClick = { onPick(null) },
        modifier = Modifier.focusProperties { start = ways.keyboard }.then(if (onShow == null) marked else Modifier),
        marked = onShow == null,
    )
    counts.forEach { (kind, count) ->
        MonoVodToolbarPill(
            label = stringResource(R.string.search_filter_with_count, kindLabel(kind), formatSearchCount(count)),
            icon = null,
            onClick = { onPick(kind) },
            modifier = if (kind == onShow) marked else Modifier,
            marked = kind == onShow,
        )
    }
}

/** What was searched for before, and a way to forget it. */
@Composable
internal fun RecentPills(
    recent: List<String>,
    focus: SearchFocus,
    ways: PillWays,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) = PillRow(focus, ways, modifier) {
    recent.forEachIndexed { index, text ->
        MonoVodToolbarPill(
            label = text,
            icon = OwnTVIcon.HISTORY,
            onClick = { onPick(text) },
            modifier = Modifier
                .widthIn(max = RECENT_MAX_WIDTH)
                .then(if (index == 0) Modifier.focusRequester(focus.markedPill).focusProperties { start = ways.keyboard } else Modifier),
        )
    }
    MonoVodToolbarPill(label = stringResource(R.string.search_clear_recent), icon = null, onClick = onClear)
}

/** Every pill is there from the start, so the marked one can take the focus that comes in. */
@Composable
private fun PillRow(focus: SearchFocus, ways: PillWays, modifier: Modifier, pills: @Composable () -> Unit) {
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier
            .fillMaxWidth()
            .focusRequester(focus.pills)
            .focusProperties {
                onEnter = { if (requestedFocusDirection in MOVES) runCatching { focus.markedPill.requestFocus() } }
            }
            .focusGroup()
            .horizontalScroll(rememberScrollState())
            .focusProperties { down = ways.down }
            .padding(start = spacing.md, end = spacing.tvSafeHorizontal),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) { pills() }
}

@Composable
private fun kindLabel(kind: SearchKind): String = stringResource(
    when (kind) {
        SearchKind.MOVIES -> R.string.common_nav_movies
        SearchKind.SERIES -> R.string.common_nav_series
        SearchKind.LIVE -> R.string.common_nav_live_tv
        SearchKind.TV_SHOWS -> R.string.search_filter_on_now
    },
)
