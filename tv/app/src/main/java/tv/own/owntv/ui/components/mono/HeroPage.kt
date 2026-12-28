package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val CHROME_FADE_MS = 200

/**
 * What the parts of a [HeroPage] share. Rows only write to it, so a panel change recomposes no row.
 */
@Stable
class HeroPageState {
    /** A row has focus. */
    internal var browsing by mutableStateOf(false)
    /** A hero button has focus: the expanded state. */
    internal var buttonsFocused by mutableStateOf(false)
    internal var card by mutableStateOf<HeroContent?>(null)

    /** The hero's Play and Details buttons and the bar's chosen tab. */
    val play = FocusRequester()
    val details = FocusRequester()
    val selectedTab = FocusRequester()
    internal val firstRow = FocusRequester()

    /** The Play button is composed and placed: a focus restore can ask for it. */
    internal var playPlaced by mutableStateOf(false)

    /** Call when a card takes focus. */
    fun onCardFocused(content: HeroContent) {
        card = content
    }

    /** Which featured state the hero draws: expanded over its buttons, idle otherwise. */
    val mode: HeroMode
        get() = when {
            browsing -> HeroMode.Browse
            buttonsFocused -> HeroMode.Expanded
            else -> HeroMode.Compact
        }
}

/** Fades [content] out while a row has focus. It stays in place and can still be focused from code. */
@Composable
internal fun BrowseFade(state: HeroPageState, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (state.browsing) 0f else 1f, ownTvTween(CHROME_FADE_MS))
    Box(modifier.graphicsLayer { this.alpha = alpha }) { content() }
}

class HeroRows internal constructor(
    private val list: LazyListScope,
    private val state: HeroPageState,
    private val onUpWhenNoPlay: (() -> Unit)? = null,
    private val restore: RowRestore? = null,
) {
    private var first = true

    /**
     * A titled row of the page. In browse mode it takes the whole area, alone on screen; in the
     * featured modes it takes its own height, so the rows stack and the next one peeks. Pass
     * [visible] false for a row with nothing in it: it takes no place, so the next one comes first.
     */
    @OptIn(ExperimentalFoundationApi::class)
    fun row(key: Any, visible: Boolean = true, content: @Composable () -> Unit) {
        if (!visible) return
        val top = first
        first = false
        list.item(key = key) {
            val here = if (!top) {
                Modifier
            } else {
                Modifier
                    .focusRequester(state.firstRow)
                    // Up from the first row goes to the hero's buttons, not to whatever is nearest.
                    .onPreviewKeyEvent {
                        if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
                        if (it.type == KeyEventType.KeyDown) {
                            val focusedPlay = runCatching { state.play.requestFocus() }.getOrDefault(false)
                            if (!focusedPlay) {
                                onUpWhenNoPlay?.invoke() ?: runCatching { state.selectedTab.requestFocus() }
                            }
                        }
                        true
                    }
                    .focusGroup()
            }
            // Natural height in every state so the focused row and the next row show together.
            Box(Modifier.then(here).then(WholeInViewElement)) {
                CompositionLocalProvider(LocalRowRestore provides restore?.takeIf { it.rowKey == key }) { content() }
            }
        }
    }
}

/** Scrolls the list so that what asked starts at its top. */
@OptIn(ExperimentalFoundationApi::class)
internal val PinToTop = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset
}

/**
 * A home page with two featured states over one full-screen [hero]. Idle, with the top bar focused,
 * it is compact: title, metadata and the Play button, with the row beneath it and part of the next
 * peeking under it. Expanded, with the hero's buttons focused, it is taller: the synopsis and both
 * buttons, the row peeking at the bottom. With focus in a row the bar and buttons fade and the hero
 * describes the focused card; one row shows at a time, at the same place in both featured states.
 * The states switch discretely. Back from a row goes to the chosen tab.
 *
 * The shell lies its own bar over the page and gives no [topBar], which must use [HeroPageState.selectedTab] and send Down to the hero.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HeroPage(
    state: HeroPageState,
    hero: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    onBackFromRows: (() -> Unit)? = null,
    /**
     * The first row's key. In the featured states the row area must always sit at its first row —
     * a row arriving above the others (Continue watching loading in) must not be left above the
     * viewport, so the area resets to item 0 whenever this key changes or focus leaves a row.
     */
    rowAreaKey: Any? = null,
    /**
     * Focus going back to a card of a row (Back from Details or the player). While it is pending, the row
     * area sits at that row instead of its first one: the page is composed afresh on the way back, and
     * the reset to the first row would leave the row, and so the card, never composed.
     */
    restore: RowRestore? = null,
    /** A menu or panel is open over the page: the hint bar is away. */
    hintHidden: Boolean = false,
    rows: HeroRows.() -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val mode by rememberUpdatedState(state.mode)
    val hints = remember { MonoHintState() }
    LaunchedEffect(listState, state.browsing, rowAreaKey, restore?.rowIndex) {
        val restoreRow = restore?.rowIndex
        if (restoreRow != null) {
            // A row still loading (-1) is waited for; RestoreGiveUp ends the wait.
            if (restoreRow >= 0) runCatching { listState.scrollToItem(restoreRow) }
            return@LaunchedEffect
        }
        if (state.browsing) return@LaunchedEffect
        // Featured states: the row area sits at its first row, so a row arriving first (Continue
        // watching, loaded after the New rows) can never sit above the viewport.
        listState.scrollToItem(0)
    }
    val giveUp by rememberUpdatedState(restore?.onGiveUp)
    RestoreGiveUp(pending = restore != null) { giveUp?.invoke() }
    BrowseBack(state, onBackFromRows)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val heights = rememberHeroLayout(maxHeight)
        val rowTop by animateDpAsState(heights.rowTop(mode).dp, ownTvTween(CHROME_FADE_MS))
        CompositionLocalProvider(LocalHeroLayout provides heights, LocalHeroMode provides mode) {
            hero(Modifier.fillMaxSize())
        }
        // Only cards have hints, so only browse mode gives up the bar's strip.
        val hintRoom = if (mode == HeroMode.Browse) rememberHintRoom() else 0.dp
        // Room for the last row to stand at the top like any other, however low it is.
        val browseBottomPad = if (mode == HeroMode.Browse) (maxHeight - rowTop - hintRoom).coerceAtLeast(spacing.xl) else 0.dp
        CompositionLocalProvider(LocalBringIntoViewSpec provides PinToTop, LocalMonoHint provides hints) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = browseBottomPad),
                modifier = Modifier
                    .padding(top = rowTop)
                    .fillMaxWidth()
                    .height(maxHeight - rowTop - hintRoom)
                    // The featured states go on to the screen's end: only over the hint bar's strip is there an edge.
                    .softRowsEnd({ listState.layoutInfo }, colors.background, maxHeight - heights.rowTopBrowse.dp - hintRoom) { state.browsing }
                    .onFocusChanged { state.browsing = it.hasFocus }
                    .focusProperties {
                        // Focus leaves the rows only when sent: not to the faded bar or buttons.
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Left ||
                                requestedFocusDirection == FocusDirection.Right ||
                                requestedFocusDirection == FocusDirection.Up ||
                                requestedFocusDirection == FocusDirection.Down
                            ) {
                                cancelFocusChange()
                            }
                        }
                    }
                    .focusGroup(),
            ) {
                val rows = HeroRows(this, state, onBackFromRows, restore)
                rows.rows()
            }
        }
        // The transparent top bar sits over the full-bleed hero backdrop + subtle top scrim.
        BrowseFade(state) {
            Box(Modifier.padding(top = spacing.tvSafeVertical)) { topBar() }
        }
        MonoHintBar(hints.hint.takeUnless { hintHidden }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
}

@Composable
private fun BrowseBack(state: HeroPageState, onBackFromRows: (() -> Unit)?) {
    BackHandler(state.browsing) {
        if (onBackFromRows != null) onBackFromRows() else runCatching { state.selectedTab.requestFocus() }
    }
}

/**
 * A scrolling list brings the focused item into view, which leaves its row's title wherever it was.
 * This asks for the whole row instead.
 */
internal class WholeInViewNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        bringIntoView()
    }
}

internal object WholeInViewElement : ModifierNodeElement<WholeInViewNode>() {
    override fun create() = WholeInViewNode()

    override fun update(node: WholeInViewNode) = Unit

    override fun hashCode() = javaClass.hashCode()

    override fun equals(other: Any?) = other === this
}
