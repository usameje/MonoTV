package tv.own.owntv.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchIntent
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ChannelSkeleton
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val EMPTY_ICON_SIZE = 44.dp
private val CHIP_ICON_SIZE = 16.dp

internal fun LazyListScope.emitSearchLauncher(
    recent: List<String>,
    launcherEntryFocus: FocusRequester,
    jumpFocus: FocusRequester,
    keyboardReturnFocus: FocusRequester,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onIntent: (SearchIntent) -> Unit,
    onRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
) {
    if (recent.isNotEmpty()) {
        item(key = "launcher-recent", contentType = SearchListContentType.LAUNCHER_RECENT) {
            RecentSearchesSection(
                recent = recent,
                entryFocus = launcherEntryFocus,
                keyboardReturnFocus = keyboardReturnFocus,
                uiIsRtl = uiIsRtl,
                startPadding = startPadding,
                endPadding = endPadding,
                onRecent = onRecent,
                onClearRecent = onClearRecent,
            )
        }
        item(key = "launcher-jump", contentType = SearchListContentType.LAUNCHER_JUMP) {
            JumpToSection(
                jumpFocus = jumpFocus,
                entryFocus = null,
                keyboardReturnFocus = keyboardReturnFocus,
                uiIsRtl = uiIsRtl,
                startPadding = startPadding,
                endPadding = endPadding,
                onIntent = onIntent,
            )
        }
    } else {
        item(key = "launcher-jump", contentType = SearchListContentType.LAUNCHER_JUMP) {
            JumpToSection(
                jumpFocus = jumpFocus,
                entryFocus = launcherEntryFocus,
                keyboardReturnFocus = keyboardReturnFocus,
                uiIsRtl = uiIsRtl,
                startPadding = startPadding,
                endPadding = endPadding,
                onIntent = onIntent,
            )
        }
        item(key = "launcher-hint", contentType = SearchListContentType.LAUNCHER_HINT) {
            SearchLauncherHint(startPadding, endPadding)
        }
    }
}

internal fun LazyListScope.emitSearchSkeletons(startPadding: Dp, endPadding: Dp) {
    item(key = "skeleton-series", contentType = SearchListContentType.SKELETON) {
        SearchRowSkeleton(count = 4, startPadding = startPadding, endPadding = endPadding) {
            SearchPosterSkeleton()
        }
    }
    item(key = "skeleton-channels", contentType = SearchListContentType.SKELETON) {
        SearchRowSkeleton(count = 3, startPadding = startPadding, endPadding = endPadding) {
            ChannelSkeleton()
        }
    }
}

internal fun LazyListScope.emitSearchEmpty(
    title: String,
    emptyClearFocus: FocusRequester,
    keyboardReturnFocus: FocusRequester,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onClear: () -> Unit,
) {
    item(key = "search-empty", contentType = SearchListContentType.EMPTY) {
        SearchEmptyResults(title, emptyClearFocus, keyboardReturnFocus, uiIsRtl, startPadding, endPadding, onClear)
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
    entryFocus: FocusRequester?,
    keyboardReturnFocus: FocusRequester,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onIntent: (SearchIntent) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = startPadding, end = endPadding),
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
                val pillModifier = if (index == 0) {
                    Modifier
                        .focusRequester(jumpFocus)
                        .then(if (entryFocus != null) Modifier.focusRequester(entryFocus) else Modifier)
                        .focusProperties {
                            if (uiIsRtl) right = keyboardReturnFocus else left = keyboardReturnFocus
                        }
                } else {
                    Modifier
                }
                PillButton(
                    text = searchIntentLabel(intent),
                    onClick = { onIntent(intent) },
                    modifier = pillModifier,
                )
            }
        }
    }
}

@Composable
private fun RecentSearchesSection(
    recent: List<String>,
    entryFocus: FocusRequester,
    keyboardReturnFocus: FocusRequester,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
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
            modifier = Modifier.padding(start = startPadding, end = endPadding),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth().focusGroup(),
            contentPadding = PaddingValues(start = startPadding, end = endPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            itemsIndexed(
                items = recent,
                key = { _, term -> term },
                contentType = { _, _ -> SearchListContentType.LAUNCHER_RECENT },
            ) { index, term ->
                val chipMod = if (index == 0) {
                    Modifier
                        .focusRequester(entryFocus)
                        .focusProperties {
                            if (uiIsRtl) right = keyboardReturnFocus else left = keyboardReturnFocus
                        }
                } else {
                    Modifier
                }
                RecentSearchChip(term = term, onClick = { onRecent(term) }, modifier = chipMod)
            }
            item(key = "clear-recent", contentType = SearchListContentType.LAUNCHER_RECENT) {
                PillButton(text = stringResource(R.string.search_clear_recent), onClick = onClearRecent)
            }
        }
    }
}

@Composable
private fun RecentSearchChip(
    term: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier = modifier
            .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.medium)
            .clickable(interaction, null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.HISTORY, fg, Modifier.size(CHIP_ICON_SIZE))
        MonoText(
            text = term,
            style = MonoThemeTokens.typography.button.control(),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchLauncherHint(startPadding: Dp, endPadding: Dp) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding, end = endPadding)
            .background(colors.surface, MonoThemeTokens.shapes.medium)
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
    emptyClearFocus: FocusRequester,
    keyboardReturnFocus: FocusRequester,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onClear: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPadding, end = endPadding, top = spacing.lg, bottom = spacing.lg),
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
        PillButton(
            text = stringResource(R.string.search_clear),
            onClick = onClear,
            primary = true,
            modifier = Modifier
                .focusRequester(emptyClearFocus)
                .focusProperties {
                    if (uiIsRtl) right = keyboardReturnFocus else left = keyboardReturnFocus
                },
        )
    }
}

@Composable
private fun SearchRowSkeleton(
    count: Int,
    startPadding: Dp,
    endPadding: Dp,
    card: @Composable () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val titleHeight = with(LocalDensity.current) { MonoThemeTokens.typography.heading.lineHeight.toDp() }
    Column(Modifier.fillMaxWidth().padding(bottom = spacing.rowGap)) {
        Box(
            Modifier.padding(start = startPadding, end = endPadding).height(titleHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.size(CardSizes.homePosterWidth, spacing.lg).background(colors.surfaceVariant, MonoThemeTokens.shapes.small))
        }
        Row(
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .padding(start = startPadding, end = endPadding, top = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            repeat(count) { card() }
        }
    }
}

@Composable
private fun SearchPosterSkeleton() {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    Column(Modifier.width(CardSizes.homePosterWidth)) {
        Box(
            Modifier
                .size(CardSizes.homePosterWidth, CardSizes.homePosterHeight)
                .background(colors.surfaceVariant, shapes.medium),
        )
        Spacer(Modifier.height(spacing.md))
        Box(Modifier.fillMaxWidth(0.8f).height(spacing.md).background(colors.surfaceVariant, shapes.circle))
        Spacer(Modifier.height(spacing.xs))
        Box(Modifier.fillMaxWidth(0.5f).height(spacing.md).background(colors.surfaceVariant, shapes.circle))
    }
}
