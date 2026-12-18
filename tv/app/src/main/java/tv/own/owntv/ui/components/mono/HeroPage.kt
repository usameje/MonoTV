package tv.own.owntv.ui.components.mono

import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
    internal var card by mutableStateOf<HeroContent?>(null)

    /** The hero's Play button and the bar's chosen tab. */
    val play = FocusRequester()
    val selectedTab = FocusRequester()
    internal val firstRow = FocusRequester()

    /** Call when a card takes focus. */
    fun onCardFocused(content: HeroContent) {
        card = content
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
    private val rowSpec: BringIntoViewSpec,
    private val onUpWhenNoPlay: (() -> Unit)? = null,
) {
    private var first = true

    /**
     * A titled row of the page, alone on screen when it has focus. Pass [visible] false for a row with
     * nothing in it: it takes no place, so the next one comes first.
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
                    // Up from the first row goes to Play, not to whatever is nearest.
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
            // A page each, so that no part of another row shows.
            Box(Modifier.fillParentMaxSize().then(here).then(WholeInViewElement)) {
                CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec, content = content)
            }
        }
    }
}

/** Scrolls the list so that what asked starts at its top. */
@OptIn(ExperimentalFoundationApi::class)
private val PinToTop = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset
}

/**
 * A home page with two modes, over one full-screen [hero]. With focus in the top bar or on the hero's
 * buttons it is featured, with the bar over it. With focus in a row the bar and buttons fade and the hero
 * describes the focused card. One row shows at a time, at the same place in both modes; Down and Up bring
 * the next and the previous one. Back from a row goes to the chosen tab.
 *
 * [topBar] must use [HeroPageState.selectedTab] and send Down to [HeroPageState.play].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HeroPage(
    state: HeroPageState,
    topBar: @Composable () -> Unit,
    hero: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onBackFromRows: (() -> Unit)? = null,
    rows: HeroRows.() -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val rowSpec = LocalBringIntoViewSpec.current
    LaunchedEffect(listState) {
        snapshotFlow { state.browsing }.drop(1).collect { if (!it) listState.animateScrollToItem(0) }
    }
    BrowseBack(state, onBackFromRows)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val heights = rememberHeroLayout(maxHeight)
        val rowTop = heights.rowTop.dp
        CompositionLocalProvider(LocalHeroLayout provides heights) { hero(Modifier.fillMaxSize()) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides PinToTop) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(top = rowTop)
                    .fillMaxWidth()
                    .height(maxHeight - rowTop)
                    .graphicsLayer { alpha = if (heights.rowHiddenWhenFeatured && !state.browsing) 0f else 1f }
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
                HeroRows(this, state, rowSpec, onBackFromRows).rows()
            }
        }
        // The bar brings its own shade, which leaves with it.
        BrowseFade(state) {
            val barBottom = spacing.tvSafeVertical + spacing.sm * 2 +
                with(LocalDensity.current) { MonoThemeTokens.typography.label.lineHeight.toDp() }
            val end = barBottom + spacing.xxl * 2
            Box(
                Modifier.fillMaxWidth().height(end).drawWithCache {
                    val shade = Brush.verticalGradient(
                        0f to colors.background.copy(alpha = 0.92f),
                        barBottom / end to colors.background.copy(alpha = HeroScrim.TOP),
                        (barBottom + spacing.xl) / end to colors.background.copy(alpha = 0.45f),
                        1f to colors.background.copy(alpha = 0f),
                    )
                    onDrawBehind { drawRect(shade) }
                },
            )
            Box(Modifier.padding(top = spacing.tvSafeVertical)) { topBar() }
        }
    }
}

@Composable
private fun BrowseBack(state: HeroPageState, onBackFromRows: (() -> Unit)?) {
    BackHandler(state.browsing) {
        if (onBackFromRows != null) onBackFromRows() else runCatching { state.selectedTab.requestFocus() }
    }
}

/**
 * A scrolling page brings the focused item into view, which leaves its row's title wherever it was. This
 * asks for the whole row instead.
 */
private class WholeInViewNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        bringIntoView()
    }
}

private object WholeInViewElement : ModifierNodeElement<WholeInViewNode>() {
    override fun create() = WholeInViewNode()

    override fun update(node: WholeInViewNode) = Unit

    override fun hashCode() = javaClass.hashCode()

    override fun equals(other: Any?) = other === this
}
