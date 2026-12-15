package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val MAX_ROW_ITEMS = 20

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
    itemContent: @Composable (T) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val shown = if (seeAll != null) items.take(MAX_ROW_ITEMS) else items
    Column(modifier.fillMaxWidth()) {
        MonoText(
            title,
            Modifier.fillMaxWidth().padding(horizontal = spacing.tvSafeHorizontal),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth().focusRestorer().focusGroup(),
            // Room around the cards for the focused one to grow into: a row clips at its edges.
            contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal, vertical = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            items(shown, key = key, contentType = { RowContent.CARD }) { itemContent(it) }
            if (seeAll != null) {
                item(contentType = RowContent.SEE_ALL) {
                    FocusableCard(onClick = seeAll.onClick, width = seeAll.width, artworkHeight = seeAll.height) {
                        Box(Modifier.fillMaxSize().padding(spacing.sm), contentAlignment = Alignment.Center) {
                            MonoText(
                                seeAll.label,
                                Modifier.fillMaxWidth(),
                                style = MonoThemeTokens.typography.label,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
