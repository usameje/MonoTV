package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import tv.own.owntv.ui.shared.components.MonoCountBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val MAX_ROW_ITEMS = 20
internal const val SEE_ALL_FOCUS_KEY = "__see_all__"

private enum class RowContent { CARD, SEE_ALL }

/**
 * The card that ends a row whose list has more than the row shows. Give it the size of the row's artwork, and
 * [count] only when the exact size of the list it opens is known: it shows centred under the label in a `MonoCountBadge`.
 */
class SeeAll(
    val label: String,
    val width: Dp,
    val height: Dp,
    val onClick: () -> Unit,
    val count: Int? = null,
    val onLongClick: (() -> Unit)? = null,
)

/**
 * Aligns the focused card to the row's leading padding (`tvSafeHorizontal`), isolating horizontal
 * rows from any ancestor vertical `LocalBringIntoViewSpec` so cards never clip at `x = 0`.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class StartAlignedBringIntoViewSpec(
    private val startPaddingPx: Float,
    private val rtl: Boolean,
) : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float {
        val inset = startPaddingPx.coerceIn(0f, (containerSize - size).coerceAtLeast(0f))
        return if (rtl) (offset + size) - (containerSize - inset) else offset - inset
    }

    override fun equals(other: Any?): Boolean =
        other is StartAlignedBringIntoViewSpec && other.startPaddingPx == startPaddingPx && other.rtl == rtl

    override fun hashCode(): Int = 31 * startPaddingPx.hashCode() + rtl.hashCode()
}

/**
 * A titled row of cards. Up and Down enter it on its first card, scrolled to the start; focus sent back to it any
 * other way (a panel closed) returns to the card last focused. With a [seeAll] only the first [MAX_ROW_ITEMS]
 * items are shown, and its card stands after them only when [items] holds more: give the row one more than that.
 *
 * [key] must be stable and unique in the row, and of a type a Bundle can hold.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    /**
     * The card to take focus back (a [key] or [SEE_ALL_FOCUS_KEY]): the row scrolls to it, it asks for focus
     * when placed. Inside a [HeroPage] row it is that page's [RowRestore] for this row.
     */
    restoreKey: Any? = LocalRowRestore.current?.cardKey,
    onRestored: () -> Unit = LocalRowRestore.current?.onRestored ?: {},
    startPadding: Dp = MonoThemeTokens.spacing.tvSafeHorizontal,
    endPadding: Dp = MonoThemeTokens.spacing.tvSafeHorizontal,
    /** Between two cards; a row of posters has [CardSizes.homePosterGap]. */
    cardGap: Dp = MonoThemeTokens.spacing.lg,
    itemContent: @Composable (T) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val startPaddingPx = with(LocalDensity.current) { startPadding.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val bringIntoViewSpec = remember(startPaddingPx, rtl) {
        StartAlignedBringIntoViewSpec(startPaddingPx, rtl)
    }
    val shown = if (seeAll != null) items.take(MAX_ROW_ITEMS) else items
    val more = seeAll?.takeIf { items.size > shown.size }
    val firstCard = remember { FirstCardEntry(listState) }.also { it.scope = rememberCoroutineScope() }
    val firstKey = shown.firstOrNull()?.let(key) ?: SEE_ALL_FOCUS_KEY
    // The row keeps its own memory: focusRestorer() left focus on whichever card was nearest.
    var lastFocused by rememberSaveable { mutableStateOf(initialFocusedKey) }
    // The last card stands in for a See all that is gone, because its list got shorter.
    val lastKey = if (more != null) SEE_ALL_FOCUS_KEY else shown.lastOrNull()?.let(key)
    val current = if (lastFocused == SEE_ALL_FOCUS_KEY) lastKey else lastFocused
    val target = if (restoreKey == SEE_ALL_FOCUS_KEY) lastKey else restoreKey
    // See all went while it had the focus: seen here, before its card is taken away.
    val seeAllLost = remember(more == null) { more == null && firstCard.inRow && lastFocused == SEE_ALL_FOCUS_KEY }
    if (seeAllLost) {
        LaunchedEffect(Unit) {
            runCatching { listState.scrollToItem(shown.lastIndex.coerceAtLeast(0)) }
            withFrameNanos { }
            runCatching { focusedCardRequester.requestFocus() }
        }
    }
    val restoreRequester = remember { FocusRequester() }
    if (target != null) {
        LaunchedEffect(target) {
            val at = if (target == SEE_ALL_FOCUS_KEY) shown.size
            else shown.indexOfFirst { key(it) == target }.takeIf { it >= 0 }
            if (at != null) runCatching { listState.scrollToItem(at) }
        }
    }
    fun Modifier.remembered(cardKey: Any) = this
        .restoreFocusWhenPlaced(target != null && cardKey == target, restoreRequester, onRestored)
        .zIndex(if (cardKey == current) 1f else 0f)
        .then(if (cardKey == firstKey) Modifier.focusRequester(firstCard.requester) else Modifier)
        .then(if (cardKey == current) Modifier.focusRequester(focusedCardRequester) else Modifier)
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
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { firstCard.inRow = it.hasFocus }
                    .focusProperties {
                        onEnter = {
                            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) firstCard.enter()
                            // Does nothing until a card has had focus, or while that card is scrolled away.
                            else if (lastFocused != null) runCatching { focusedCardRequester.requestFocus() }
                        }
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
                horizontalArrangement = Arrangement.spacedBy(cardGap),
            ) {
                items(shown, key = key, contentType = { RowContent.CARD }) {
                    Box(Modifier.remembered(key(it))) { itemContent(it) }
                }
                if (more != null) {
                    item(contentType = RowContent.SEE_ALL) {
                        SeeAllCard(more, Modifier.remembered(SEE_ALL_FOCUS_KEY))
                    }
                }
            }
        }
    }
}

/** Up or Down into a row: its first card, wherever the row was scrolled to. */
private class FirstCardEntry(private val list: LazyListState) {
    val requester = FocusRequester()
    lateinit var scope: CoroutineScope

    /** A card of the row has focus. */
    var inRow = false

    fun enter() {
        var entering = true
        // Runs on at once: a card that was scrolled away is there again before the focus asks for it.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val there = runCatching { list.scrollToItem(0) }.isSuccess
            if (entering) return@launch
            // It had to wait for a scroll that was running, or gave way to one: only while focus is still in the row.
            if (!there) {
                list.requestScrollToItem(0)
                withFrameNanos { }
            }
            if (inRow) runCatching { requester.requestFocus() }
        }
        runCatching { requester.requestFocus() }
        entering = false
    }
}

@Composable
internal fun SeeAllCard(seeAll: SeeAll, modifier: Modifier) {
    val spacing = MonoThemeTokens.spacing
    FocusableCard(
        onClick = seeAll.onClick,
        width = seeAll.width,
        artworkHeight = seeAll.height,
        modifier = modifier,
        onLongClick = seeAll.onLongClick,
    ) {
        Column(
            Modifier.fillMaxSize().padding(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MonoText(
                seeAll.label,
                style = MonoThemeTokens.typography.cardTitle,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // The card keeps its surface when focused (focus is the border), so the badge keeps its panel look.
            seeAll.count?.let { MonoCountBadge(it, focused = false) }
        }
    }
}
