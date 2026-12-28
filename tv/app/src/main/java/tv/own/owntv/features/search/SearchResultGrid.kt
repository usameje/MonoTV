package tv.own.owntv.features.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.features.library.MOVES
import tv.own.owntv.features.library.onUpKey
import tv.own.owntv.features.vod.mono.placeAfterChange
import tv.own.owntv.ui.components.mono.StartAlignedBringIntoViewSpec
import tv.own.owntv.ui.components.mono.restoreFocusWhenPlaced
import tv.own.owntv.ui.components.mono.softGridEdges
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The size of the grid's cards and the space between them. */
internal class GridShape(val columns: Int, val cardWidth: Dp, val gap: Dp)

/** Ways out of the grid: from its first column, and up from its first line. */
internal class GridWays(val toStart: FocusRequester, val onUp: () -> Unit)

/** The card with focus last, and its place while it is there. */
@Stable
private class GridPlace {
    val grid = LazyGridState()
    val requester = FocusRequester()
    var key by mutableStateOf<String?>(null)
    var index = 0
    var inGrid = false

    /** The card that takes the focus of one that went away. */
    var successor by mutableStateOf<String?>(null)
}

/**
 * Every result of one kind. Focus comes in on the card it left, or on the first; [restoreKey] is the card to take it
 * now ("" for the first), and a card that goes away hands it to the one that takes its place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchResultGrid(
    items: List<SearchCard>,
    shape: GridShape,
    ways: GridWays,
    restoreKey: String?,
    onRestored: () -> Unit,
    onFocused: (String) -> Unit,
    modifier: Modifier = Modifier,
    card: @Composable (SearchCard) -> Unit,
) {
    val place = remember { GridPlace() }
    val spacing = MonoThemeTokens.spacing
    // Seen while composing, before the card takes the focus with it.
    remember(items) {
        val at = place.key.takeIf { place.inGrid }?.let { key -> items.map { it.key }.placeAfterChange(key, place.index) }
        items.getOrNull(at ?: -1)?.key?.takeIf { it != place.key }.also { place.successor = it }
    }
    val wanted = restoreKey ?: place.successor
    val target = wanted?.let { key -> items.firstOrNull { it.key == key } ?: items.first() }?.key
    LaunchedEffect(target) {
        val at = items.indexOfFirst { it.key == target }
        if (at >= 0) runCatching { place.grid.scrollToItem(at) }
    }
    val before = if (LocalLayoutDirection.current == LayoutDirection.Rtl) FocusDirection.Right else FocusDirection.Left
    val top = with(LocalDensity.current) { spacing.md.toPx() }
    val restorer = remember { FocusRequester() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(top) { StartAlignedBringIntoViewSpec(top, rtl = false) }) {
        LazyVerticalGrid(
            columns = GridCells.FixedSize(shape.cardWidth),
            state = place.grid,
            horizontalArrangement = Arrangement.spacedBy(shape.gap, Alignment.Start),
            verticalArrangement = Arrangement.spacedBy(shape.gap),
            contentPadding = PaddingValues(start = spacing.md, end = spacing.tvSafeHorizontal, top = spacing.md, bottom = spacing.md),
            modifier = modifier
                .fillMaxSize()
                .softGridEdges(place.grid, MonoThemeTokens.colors.background, clearTop = spacing.md) { place.index.takeIf { place.inGrid } }
                .onFocusChanged { place.inGrid = it.hasFocus }
                .focusProperties {
                    onEnter = { if (requestedFocusDirection in MOVES) runCatching { place.requester.requestFocus() } }
                    onExit = { if (requestedFocusDirection in MOVES && requestedFocusDirection != before) cancelFocusChange() }
                }
                .focusGroup(),
        ) {
            val marked = items.indexOfFirst { it.key == place.key }.coerceAtLeast(0)
            itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                Box(
                    Modifier
                        .restoreFocusWhenPlaced(item.key == target, restorer) { if (restoreKey != null) onRestored() else place.successor = null }
                        .then(if (index == marked) Modifier.focusRequester(place.requester) else Modifier)
                        .then(if (index < shape.columns) Modifier.onUpKey(ways.onUp) else Modifier)
                        .then(if (index % shape.columns == 0) Modifier.focusProperties { start = ways.toStart } else Modifier)
                        .onFocusChanged {
                            if (it.hasFocus) {
                                place.key = item.key
                                place.index = index
                                onFocused(item.key)
                            }
                        },
                ) { card(item) }
            }
        }
    }
}
