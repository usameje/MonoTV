package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How long a [MonoToast] stays when [InAppToastState.show] names no duration. */
const val MONO_TOAST_MS = 3_000L

private const val FADE_MS = 200
private val SLIDE = 12.dp
private val MAX_WIDTH = 560.dp
private val FOCUS_GAP = 12.dp

/** Where the focused control of a screen is, read on demand, so a [MonoToast] can keep clear of it. */
@Stable
class FocusedBounds {
    internal var node: FocusedBoundsNode? = null

    /** The focused control inside the tracked screen, in root pixels; null when the focus is elsewhere. */
    internal fun rectInRoot(): Rect? = node?.rectInRoot()
}

@Composable
fun rememberFocusedBounds(): FocusedBounds = remember { FocusedBounds() }

/**
 * Put on a screen's root: [bounds] can then tell where the focused control inside it is. It acts as a
 * focus group (never focused itself), so it changes nothing in how focus moves.
 */
fun Modifier.trackFocusedBounds(bounds: FocusedBounds): Modifier = this then FocusedBoundsElement(bounds)

private data class FocusedBoundsElement(val bounds: FocusedBounds) : ModifierNodeElement<FocusedBoundsNode>() {
    override fun create() = FocusedBoundsNode(bounds)

    override fun update(node: FocusedBoundsNode) = node.rebind(bounds)
}

internal class FocusedBoundsNode(private var bounds: FocusedBounds) : DelegatingNode() {
    private val target = delegate(FocusTargetModifierNode(Focusability.Never))

    override fun onAttach() {
        bounds.node = this
    }

    override fun onDetach() {
        if (bounds.node === this) bounds.node = null
    }

    fun rebind(next: FocusedBounds) {
        if (next === bounds) return
        if (bounds.node === this) bounds.node = null
        bounds = next
        if (isAttached) next.node = this
    }

    fun rectInRoot(): Rect? {
        if (!isAttached) return null
        val local = target.getFocusedRect() ?: return null
        return local.translate(requireLayoutCoordinates().localToRoot(Offset.Zero))
    }
}

/**
 * The app's toast (`docs/design/prime-ux-spec.md`, §3 "Toast"): a short message at the bottom centre, above
 * the TV safe area and [bottomClearance] (what the screen keeps there, for example the player controls),
 * lifted above the focused control when it would cover it ([avoid], see [trackFocusedBounds]),
 * on the popup surface with its 1dp border, `shapes.medium`, Mono type, and an optional leading icon for
 * its [ToastKind]. It fades and slides in and out ([FADE_MS]), one at a time (a new message replaces the
 * shown one), stays [MONO_TOAST_MS] unless told otherwise, and never takes focus. Driven by the same
 * [InAppToastState] as the old toast, so `toast.show(...)` works unchanged.
 */
@Composable
fun MonoToast(state: InAppToastState, bottomClearance: Dp = 0.dp, avoid: FocusedBounds? = null) {
    var shown by remember { mutableStateOf<Pair<String, ToastKind?>?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.tick) {
        val message = state.message ?: return@LaunchedEffect
        shown = message to state.kind
        visible = true
        delay(state.durationMs ?: MONO_TOAST_MS)
        visible = false
        state.clear()
    }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(FADE_MS),
        finishedListener = { if (it == 0f) shown = null },
        label = "monoToast",
    )
    // Where the focus is, read each frame while a message shows (the focus can move under it).
    var focused by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(visible, avoid) {
        if (!visible || avoid == null) return@LaunchedEffect
        while (true) {
            focused = avoid.rectInRoot()
            withFrameNanos { }
        }
    }
    val (text, kind) = shown ?: return
    val density = LocalDensity.current
    val slidePx = with(density) { SLIDE.toPx() }
    val bottomPx = with(density) { (MonoThemeTokens.spacing.tvSafeVertical + bottomClearance).toPx() }
    val gapPx = with(density) { FOCUS_GAP.toPx() }
    var host by remember { mutableStateOf<Rect?>(null) }
    var card by remember { mutableStateOf(IntSize.Zero) }
    Box(
        Modifier.fillMaxSize().onPlaced { host = it.boundsInRoot() }.padding(bottom = MonoThemeTokens.spacing.tvSafeVertical + bottomClearance),
        contentAlignment = Alignment.BottomCenter,
    ) {
        ToastCard(
            text, kind,
            Modifier.onSizeChanged { card = it }.graphicsLayer {
                val lift = host?.let { focusLift(it, card, bottomPx, gapPx, focused) } ?: 0f
                alpha = progress
                translationY = (1f - progress) * slidePx - lift
            },
        )
    }
}

/**
 * How far up the card must go to clear [focused] by [gap]: 0 when they do not meet. Never past the top of
 * [host] (a focused control the size of the screen leaves the card where it is).
 */
internal fun focusLift(host: Rect, card: IntSize, bottom: Float, gap: Float, focused: Rect?): Float {
    if (focused == null || card == IntSize.Zero) return 0f
    val cardBottom = host.bottom - bottom
    val cardRect = Rect(host.center.x - card.width / 2f, cardBottom - card.height, host.center.x + card.width / 2f, cardBottom)
    if (!cardRect.inflate(gap).overlaps(focused)) return 0f
    val lift = cardBottom - focused.top + gap
    return if (cardRect.top - lift < host.top) 0f else lift
}

@Composable
private fun ToastCard(text: String, kind: ToastKind?, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.medium
    Row(
        modifier = modifier.widthIn(max = MAX_WIDTH)
            .background(colors.popupSurfaceBare, shape)
            .border(1.dp, colors.popupBorder, shape)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        kind?.let { k ->
            val (icon, tint) = when (k) {
                ToastKind.INFO -> OwnTVIcon.INFO to colors.onBackground
                ToastKind.ERROR -> OwnTVIcon.WARNING to colors.error
                ToastKind.SUCCESS -> OwnTVIcon.CHECK to colors.accent
            }
            OwnTVIcon(icon, tint, Modifier.size(20.dp))
        }
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.label,
            color = colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
