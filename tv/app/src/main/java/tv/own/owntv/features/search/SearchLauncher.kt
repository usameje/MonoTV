package tv.own.owntv.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchIntent
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.ChannelSkeleton
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.PosterSkeleton
import tv.own.owntv.ui.components.mono.RowSkeleton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val EMPTY_ICON_SIZE = 48.dp
private val CHIP_ICON_SIZE = 16.dp

internal fun LazyListScope.emitSearchLauncher(
    recent: List<String>,
    jumpFocus: FocusRequester,
    horizontalPadding: Dp,
    onIntent: (SearchIntent) -> Unit,
    onRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    item(key = "launcher-jump", contentType = SearchListContentType.LAUNCHER_JUMP) {
        JumpToSection(jumpFocus, horizontalPadding, onIntent)
    }
    if (recent.isNotEmpty()) {
        item(key = "launcher-recent", contentType = SearchListContentType.LAUNCHER_RECENT) {
            RecentSearchesSection(recent, horizontalPadding, onRecent, onClearRecent)
        }
    } else {
        item(key = "launcher-hint", contentType = SearchListContentType.LAUNCHER_HINT) {
            SearchLauncherHint(horizontalPadding)
        }
    }
}

internal fun LazyListScope.emitSearchSkeletons() {
    item(key = "skeleton-channels", contentType = SearchListContentType.SKELETON) {
        RowSkeleton(count = 5) { ChannelSkeleton() }
    }
    item(key = "skeleton-movies", contentType = SearchListContentType.SKELETON) {
        RowSkeleton(count = 6) { PosterSkeleton() }
    }
}

internal fun LazyListScope.emitSearchEmpty(
    title: String,
    horizontalPadding: Dp,
    onClear: () -> Unit,
) {
    item(key = "search-empty", contentType = SearchListContentType.EMPTY) {
        SearchEmptyResults(title, horizontalPadding, onClear)
    }
}

@Composable
internal fun searchIntentLabel(intent: SearchIntent): String = stringResource(
    when (intent) {
        SearchIntent.CONTINUE -> R.string.search_continue
        SearchIntent.UNWATCHED -> R.string.search_unwatched
        SearchIntent.CHANNELS -> R.string.search_channels
    },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JumpToSection(
    jumpFocus: FocusRequester,
    horizontalPadding: Dp,
    onIntent: (SearchIntent) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        MonoText(
            text = stringResource(R.string.search_jump_to),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            modifier = Modifier.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            SearchIntent.entries.forEachIndexed { index, intent ->
                PillButton(
                    text = searchIntentLabel(intent),
                    onClick = { onIntent(intent) },
                    modifier = if (index == 0) Modifier.focusRequester(jumpFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun RecentSearchesSection(
    recent: List<String>,
    horizontalPadding: Dp,
    onRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        MonoText(
            text = stringResource(R.string.search_recent),
            modifier = Modifier.padding(horizontal = horizontalPadding),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth().focusGroup(),
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            items(recent, key = { it }, contentType = { SearchListContentType.LAUNCHER_RECENT }) { term ->
                RecentSearchChip(term = term, onClick = { onRecent(term) })
            }
            item(key = "clear-recent", contentType = SearchListContentType.LAUNCHER_RECENT) {
                PillButton(text = stringResource(R.string.search_clear_recent), onClick = onClearRecent)
            }
        }
    }
}

@Composable
private fun RecentSearchChip(term: String, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.background else colors.onBackground
    Row(
        modifier = Modifier
            .background(if (focused) colors.onBackground else colors.surfaceVariant, MonoThemeTokens.shapes.pill)
            .clickable(interaction, null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.HISTORY, fg, Modifier.size(CHIP_ICON_SIZE))
        MonoText(
            text = term,
            style = MonoThemeTokens.typography.button,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchLauncherHint(horizontalPadding: Dp) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .background(colors.surface, MonoThemeTokens.shapes.card)
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        MonoText(
            text = stringResource(R.string.search_card_title),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MonoText(
            text = stringResource(R.string.search_card_body),
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchEmptyResults(
    title: String,
    horizontalPadding: Dp,
    onClear: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, colors.onSurfaceMuted, Modifier.size(EMPTY_ICON_SIZE))
        Spacer(Modifier.height(spacing.md))
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.heading,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xs))
        MonoText(
            text = stringResource(R.string.search_nothing_found_body),
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.lg))
        PillButton(text = stringResource(R.string.search_clear), onClick = onClear, primary = true)
    }
}
