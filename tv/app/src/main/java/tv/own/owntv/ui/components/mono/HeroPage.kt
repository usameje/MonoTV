package tv.own.owntv.ui.components.mono

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.layout.layout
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
) {
    private var first = true

    /** A titled row of the page. Its title and cards come to the same place when it takes focus. */
    @OptIn(ExperimentalFoundationApi::class)
    fun row(key: Any, content: @Composable () -> Unit) {
        val top = first
        first = false
        list.item(key = key) {
            // Up from the first row goes to Play, not to whatever is nearest.
            val up = if (!top) {
                Modifier
            } else {
                Modifier.onPreviewKeyEvent {
                    if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown) runCatching { state.play.requestFocus() }
                    true
                }
            }
            Box(up.then(WholeInViewElement)) {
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
 * A home page with two modes. With focus in the top bar or on the hero's buttons, the hero is featured
 * with the bar over it. With focus in a row the bar fades and the hero describes the focused card; the
 * focused row always sits directly under it. Back from a row goes to the chosen tab.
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
    rows: HeroRows.() -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val list = rememberLazyListState()
    val rowSpec = LocalBringIntoViewSpec.current
    LaunchedEffect(list) {
        snapshotFlow { state.browsing }.collect { if (!it) list.animateScrollToItem(0) }
    }
    BrowseBack(state)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val heights = rememberHeroLayout(maxHeight)
        val panel = heights.panel.dp
        val below = maxHeight - panel
        // Read while measuring, so that a change of mode recomposes no row.
        val heroHeight = Modifier.layout { measurable, constraints ->
            val height = (if (state.browsing) heights.panel else heights.featured).dp.roundToPx()
            val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
            layout(placeable.width, height) { placeable.place(0, 0) }
        }
        CompositionLocalProvider(LocalHeroLayout provides heights) { hero(heroHeight) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides PinToTop) {
            LazyColumn(
                state = list,
                modifier = Modifier
                    .padding(top = panel)
                    .fillMaxWidth()
                    .height(below)
                    .onFocusChanged { state.browsing = it.hasFocus }
                    .focusProperties {
                        // The end of a row is the end: not a jump to the faded bar.
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Left ||
                                requestedFocusDirection == FocusDirection.Right
                            ) {
                                cancelFocusChange()
                            }
                        }
                    }
                    .focusGroup(),
                // So that the last row can come to the top too.
                contentPadding = PaddingValues(bottom = below),
            ) {
                // Where the featured hero reaches below the panel. A focused row scrolls it away.
                if (heights.featured > heights.panel) {
                    item { Spacer(Modifier.height((heights.featured - heights.panel).dp)) }
                }
                HeroRows(this, state, rowSpec).rows()
            }
        }
        BrowseFade(state, Modifier.padding(top = spacing.tvSafeVertical)) { topBar() }
    }
}

@Composable
private fun BrowseBack(state: HeroPageState) {
    BackHandler(state.browsing) { runCatching { state.selectedTab.requestFocus() } }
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
