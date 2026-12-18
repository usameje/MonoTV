package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val MAX_ROW_ITEMS = 20
internal const val SEE_ALL_FOCUS_KEY = "__see_all__"

private enum class RowContent { CARD, SEE_ALL }

/** The card that ends a long row. Give it the size of the row's artwork. */
class SeeAll(
    val label: String,
    val width: Dp,
    val height: Dp,
    val onClick: () -> Unit,
)

/**
 * A titled row of cards that comes back to the card last focused. With a [seeAll] card, only the first
 * [MAX_ROW_ITEMS] items are shown.
 *
 * [key] must be stable and unique in the row, and of a type a Bundle can hold.
 */
@Composable
fun <T> ContentRow(
    title: String,
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    seeAll: SeeAll? = null,
    listState: LazyListState = rememberLazyListState(),
    initialFocusedKey: Any? = null,
    focusedCardRequester: FocusRequester = remember { FocusRequester() },
    onItemFocused: ((Any) -> Unit)? = null,
    startPadding: Dp = MonoThemeTokens.spacing.tvSafeHorizontal,
    endPadding: Dp = MonoThemeTokens.spacing.tvSafeHorizontal,
    itemContent: @Composable (T) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val shown = if (seeAll != null) items.take(MAX_ROW_ITEMS) else items
    // The row keeps its own memory: focusRestorer() left focus on whichever card was nearest.
    var lastFocused by rememberSaveable { mutableStateOf(initialFocusedKey) }
    fun Modifier.remembered(cardKey: Any) = this
        .zIndex(if (cardKey == lastFocused) 1f else 0f)
        .then(if (cardKey == lastFocused) Modifier.focusRequester(focusedCardRequester) else Modifier)
        .onFocusChanged {
            if (it.hasFocus) {
                lastFocused = cardKey
                onItemFocused?.invoke(cardKey)
            }
        }
    Column(modifier.fillMaxWidth()) {
        MonoText(
            title,
            Modifier.padding(start = startPadding, end = endPadding),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .focusProperties {
                    // Does nothing until a card has had focus, or while that card is scrolled away.
                    onEnter = { if (lastFocused != null) runCatching { focusedCardRequester.requestFocus() } }
                }
                .focusGroup(),
            // Room around the cards for the focused one to grow into: a row clips at its edges.
            contentPadding = PaddingValues(
                start = startPadding,
                end = endPadding,
                top = spacing.md,
                // The space to the next row's title belongs to the row: pages add none.
                bottom = spacing.rowGap,
            ),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            items(shown, key = key, contentType = { RowContent.CARD }) {
                Box(Modifier.remembered(key(it))) { itemContent(it) }
            }
            if (seeAll != null) {
                item(contentType = RowContent.SEE_ALL) {
                    FocusableCard(
                        onClick = seeAll.onClick,
                        width = seeAll.width,
                        artworkHeight = seeAll.height,
                        modifier = Modifier.remembered(SEE_ALL_FOCUS_KEY),
                    ) {
                        Box(Modifier.fillMaxSize().padding(spacing.sm), contentAlignment = Alignment.Center) {
                            MonoText(
                                seeAll.label,
                                style = MonoThemeTokens.typography.cardTitle,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
