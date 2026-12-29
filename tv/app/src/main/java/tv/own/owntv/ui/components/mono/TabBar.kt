package tv.own.owntv.ui.components.mono

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.brand.MonoLogo
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Longer than the pause between two presses of someone on the way to a further tab. */
private const val SELECT_DELAY_MS = 500L
private val LOGO_WIDTH = 96.dp
private val ICON_SIZE = 24.dp
private val PORTRAIT_SIZE = 32.dp
private val PORTRAIT_FOCUS_RING = 2.dp

/** The clock's digits, as big as goes with the logo and the portrait, and the AM/PM mark beside them. */
private val CLOCK_SIZE = 30.sp
private val CLOCK_MARK_SIZE = 16.sp

/** The least height of the bar, which the pages under it count on. */
private val BAR_TEXT_HEIGHT = 42.6.sp
private val BAR_ROOM = 7.dp
private val FIGURE = Regex("\\d")
private val DIGITS = Regex("\\d[\\d:]*")

/** The bar's two icons. */
enum class TabBarIcon { SEARCH, PROFILE }

/**
 * The top bar: the logo and the [tabs], then search and profile, and at the far end the clock.
 *
 * Selection follows focus: a tab is chosen once focus has rested on it for half a second after the last
 * key, at once on OK, or when focus leaves the bar downwards. While the bar has focus only the focused item has a pill; otherwise the
 * chosen tab keeps a quiet one. Focus coming into the bar from the page lands on the chosen tab.
 *
 * [clock] is read only by its own line, so a new time recomposes nothing else. When not everything fits, the
 * logo is left out.
 */
@Composable
fun TabBar(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    searchLabel: String,
    onSearch: () -> Unit,
    profileLabel: String,
    onProfile: () -> Unit,
    clock: () -> String,
    modifier: Modifier = Modifier,
    selectedTab: FocusRequester = remember { FocusRequester() },
    /** Where Down goes from any item, when the nearest thing below is not the right one. */
    downTarget: FocusRequester? = null,
    /** With no tab chosen, the icon that focus coming into the bar lands on. */
    landingIcon: TabBarIcon? = null,
    /**
     * Takes over Down: the tab focus is on is chosen first, then this is called with whether focus was on
     * an icon.
     */
    onDown: ((fromIcon: Boolean) -> Unit)? = null,
    /** Whether an item may take focus now; asked at every focus search. */
    focusable: () -> Boolean = { true },
    /** The current profile's portrait; null shows the person icon. */
    profileArt: (@Composable (Modifier) -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var barFocused by remember { mutableStateOf(false) }
    // The tab focus is resting on, until it has been chosen.
    var pending by remember { mutableStateOf<Int?>(null) }
    var presses by remember { mutableIntStateOf(0) }
    var onAnIcon by remember { mutableStateOf(false) }
    val select by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    fun commit() {
        val tab = pending ?: return
        pending = null
        if (tab != current) select(tab)
    }
    // Read in the flow and not in the bar, which is not drawn anew for a key.
    LaunchedEffect(Unit) {
        snapshotFlow { pending to presses }.collectLatest { (tab, _) ->
            if (tab == null) return@collectLatest
            delay(SELECT_DELAY_MS)
            commit()
        }
    }
    val mayFocus by rememberUpdatedState(focusable)
    val clockStyle = MonoThemeTokens.typography.clock.copy(fontSize = CLOCK_SIZE, lineHeight = CLOCK_SIZE * 1.4f, fontFeatureSettings = "tnum")
    val timePaint = rememberInkPaint(clockStyle)
    val down = Modifier.focusProperties {
        canFocus = mayFocus()
        if (downTarget != null) this.down = downTarget
    }

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .focusProperties {
                onEnter = { runCatching { selectedTab.requestFocus() } }
                // At either end the bar stops: a wider search would find something in the page below.
                onExit = {
                    if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange()
                }
            }
            .onFocusChanged {
                if (barFocused && !it.hasFocus) commit()
                barFocused = it.hasFocus
            }
            .focusGroup()
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) presses++
                val down = onDown ?: return@onPreviewKeyEvent false
                if (e.key != Key.DirectionDown || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                commit()
                down(onAnIcon)
                true
            }
            .padding(horizontal = spacing.tvSafeHorizontal),
        content = {
            MonoLogo(width = LOGO_WIDTH)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                tabs.forEachIndexed { index, label ->
                    val chosen = index == selected
                    BarItem(
                        onClick = {
                            pending = null
                            onSelect(index)
                        },
                        modifier = down
                            .then(if (chosen) Modifier.focusRequester(selectedTab) else Modifier)
                            .onFocusChanged {
                                if (it.isFocused) {
                                    pending = index
                                    onAnIcon = false
                                }
                            }
                            .semantics { this.selected = chosen },
                        quiet = chosen && !barFocused,
                    ) { color -> MonoText(label, style = MonoThemeTokens.typography.label.control(), color = color, maxLines = 1) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                val onIcon = down.onFocusChanged {
                    if (it.isFocused) {
                        pending = null
                        onAnIcon = true
                    }
                }
                fun landing(icon: TabBarIcon) =
                    if (landingIcon == icon && selected !in tabs.indices) onIcon.focusRequester(selectedTab) else onIcon
                IconItem(OwnTVIcon.SEARCH, searchLabel, onSearch, landing(TabBarIcon.SEARCH))
                ProfileItem(profileLabel, onProfile, landing(TabBarIcon.PROFILE), profileArt)
            }
            Box { ClockText(clock, clockStyle) }
        },
    ) { measurables, constraints ->
        val logo = measurables[0].measure(Constraints())
        val pills = measurables[1].measure(Constraints())
        val icons = measurables[2].measure(Constraints())
        val time = measurables[3].measure(Constraints())
        val gap = spacing.md.roundToPx()
        val clockGap = spacing.ml.roundToPx()
        val logoGap = spacing.lg.roundToPx()
        val withLogo = logo.width + logoGap + pills.width + gap + icons.width + clockGap + time.width <= constraints.maxWidth
        val height = maxOf(logo.height, pills.height, icons.height, (BAR_TEXT_HEIGHT.toPx() + BAR_ROOM.toPx()).roundToInt())

        // What is drawn, as opposed to the line box: the digits stand in the bar's middle and the last letter at its edge.
        val text = clock()
        val digits = timePaint.ink("0", clockStyle.fontSize.toPx())
        val markLast = !text.last().isDigit()
        val last = timePaint.ink(if (markLast) text.split(DIGITS).last().trim() else "0", (if (markLast) CLOCK_MARK_SIZE else CLOCK_SIZE).toPx())
        val rtl = layoutDirection == LayoutDirection.Rtl

        // How far the line box has to move towards the end for its ink to meet the edge.
        fun InkBox.endInset() = if (rtl) left else right

        layout(constraints.maxWidth, height) {
            // Relative placing mirrors the bar in right-to-left layouts.
            fun androidx.compose.ui.layout.Placeable.at(x: Int) = placeRelative(x, (height - this.height) / 2)
            var start = 0
            if (withLogo) {
                logo.at(0)
                start = logo.width + logoGap
            }
            pills.at(start)
            icons.at(constraints.maxWidth - time.width - clockGap - icons.width)

            val baseline = (height - digits.top - digits.bottom) / 2
            time.placeRelative(constraints.maxWidth - time.width + last.endInset(), baseline - time[FirstBaseline])
        }
    }
}

/** The box of a line's drawn pixels, from its start and its baseline. */
private class InkBox(val top: Int, val bottom: Int, val left: Int, val right: Int)

/**
 * Where [text] is inked at [size] pixels; [InkBox.right] is the space left after its last letter. Figures are
 * measured as zeros, which they are all as wide and as tall as, so a new minute moves nothing.
 */
private fun Paint.ink(text: String, size: Float): InkBox {
    textSize = size
    val steady = text.replace(FIGURE, "0")
    val bounds = android.graphics.Rect()
    getTextBounds(steady, 0, steady.length, bounds)
    val after = (measureText(steady) - bounds.right).toInt().coerceAtLeast(0)
    return InkBox(bounds.top, bounds.bottom, bounds.left.coerceAtLeast(0), after)
}

/** A paint that sets [style]'s letters as the text on screen does, to measure them. */
@Composable
private fun rememberInkPaint(style: TextStyle): Paint {
    val face by LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal)
    return remember(face) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face as? Typeface
            fontFeatureSettings = "tnum"
        }
    }
}

/** The time. Its own scope, so a new time redraws this text alone. */
@Composable
private fun ClockText(text: () -> String, style: TextStyle) {
    val time = text()
    val written = remember(time) {
        buildAnnotatedString {
            append(time)
            val digits = DIGITS.find(time)?.range ?: return@buildAnnotatedString
            val mark = SpanStyle(fontSize = CLOCK_MARK_SIZE)
            addStyle(mark, 0, digits.first)
            addStyle(mark, digits.last + 1, time.length)
        }
    }
    // The mark stays on its side of the digits, whichever way the page reads.
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr
    BasicText(written, style = style.copy(color = MonoThemeTokens.colors.onBackground, textDirection = direction), maxLines = 1)
}

@Composable
private fun IconItem(icon: OwnTVIcon, label: String, onClick: () -> Unit, modifier: Modifier) {
    BarItem(onClick, modifier.semantics { contentDescription = label }, quiet = false, round = true) { color ->
        OwnTVIcon(icon, color, Modifier.size(ICON_SIZE))
    }
}

@Composable
private fun ProfileItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    art: (@Composable (Modifier) -> Unit)?,
) {
    if (art == null) {
        IconItem(OwnTVIcon.PERSON, label, onClick, modifier)
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    // Match IconItem's outer diameter (icon + sm padding on both sides) so neighbours never shift.
    val itemSize = ICON_SIZE + MonoThemeTokens.spacing.sm * 2
    Box(
        modifier
            .size(itemSize)
            .semantics { contentDescription = label }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .drawWithContent {
                drawContent()
                // Without focus the portrait stands alone. The ring lies inside the item's own size.
                if (focused) {
                    val ring = PORTRAIT_FOCUS_RING.toPx()
                    drawCircle(
                        color = colors.focusFill,
                        radius = size.minDimension / 2f - ring / 2f,
                        style = Stroke(width = ring),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        art(Modifier.size(PORTRAIT_SIZE))
    }
}

/** One item of the bar. Its size is the same in every state. */
@Composable
private fun BarItem(
    onClick: () -> Unit,
    modifier: Modifier,
    quiet: Boolean,
    /** Icon-only items are a circle; text tabs use the medium radius. */
    round: Boolean = false,
    content: @Composable (color: Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Box(
        modifier
            .background(
                when {
                    focused -> colors.focusFill
                    quiet -> colors.surfaceVariant
                    else -> Color.Transparent
                },
                if (round) MonoThemeTokens.shapes.circle else MonoThemeTokens.shapes.medium,
            )
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = if (round) spacing.sm else spacing.md, vertical = spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        content(
            when {
                focused -> colors.onFocus
                quiet -> colors.onBackground
                else -> colors.onSurfaceMuted
            },
        )
    }
}
