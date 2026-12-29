package tv.own.owntv.ui.components.mono

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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
private val PORTRAIT_RIM = 1.dp
private val PORTRAIT_FOCUS_RING = 2.dp
private val WEATHER_ICON_SIZE = 17.dp
private val SYMBOL_GAP = 5.dp
private val WEATHER_MAX_WIDTH = 120.dp

/** The space seen between the time and the line under it. */
private val INK_GAP = 7.dp

/** The tallest and deepest letters either line can have, to size the bar whatever it shows. */
private const val TALLEST_TIME = "0 صم"
private const val TALLEST_LINE = "0°Ågأي"
private val FIGURE = Regex("\\d")

/**
 * The weather shown under the clock: [temperatureAndCity] is null when there is no city. [art], when
 * given, draws the condition in place of [icon].
 */
@Immutable
data class TabBarWeather(
    val icon: OwnTVIcon,
    val temperature: String,
    val temperatureAndCity: String? = null,
    val art: (@Composable (Modifier) -> Unit)? = null,
)

/** The bar's two icons. */
enum class TabBarIcon { SEARCH, PROFILE }

/**
 * The top bar: the logo and the [tabs], then search and profile, and at the far end the clock with the
 * weather under it.
 *
 * Selection follows focus: a tab is chosen once focus has rested on it for half a second after the last
 * key, at once on OK, or when focus leaves the bar downwards. While the bar has focus only the focused item has a pill; otherwise the
 * chosen tab keeps a quiet one. Focus coming into the bar from the page lands on the chosen tab.
 *
 * [clock] and [weather] are read only by their own lines, so a new value recomposes nothing else. The bar
 * is the same height with and without weather. When everything does not fit, the city is left out first,
 * then the weather, then the logo.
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
    weather: () -> TabBarWeather? = { null },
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
    val clockStyle = MonoThemeTokens.typography.clock.copy(fontFeatureSettings = "tnum")
    val lineStyle = MonoThemeTokens.typography.meta.copy(fontFeatureSettings = "tnum")
    val timePaint = rememberInkPaint(clockStyle)
    val linePaint = rememberInkPaint(lineStyle)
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
            // The clock and the weather, one block of two lines. Each part reads its own value.
            Box { ClockText(clock, clockStyle) }
            Box { WeatherSymbol(weather) }
            Box { WeatherText(weather, lineStyle, withCity = true) }
            Box { WeatherText(weather, lineStyle, withCity = false) }
        },
    ) { measurables, constraints ->
        val logo = measurables[0].measure(Constraints())
        val pills = measurables[1].measure(Constraints())
        val icons = measurables[2].measure(Constraints())
        val time = measurables[3].measure(Constraints())
        val symbol = measurables[4].measure(Constraints())
        val symbolGap = SYMBOL_GAP.roundToPx()
        val textRoom = Constraints(maxWidth = (WEATHER_MAX_WIDTH - WEATHER_ICON_SIZE - SYMBOL_GAP).roundToPx())
        val full = measurables[5].measure(textRoom)
        val short = measurables[6].measure(textRoom)
        fun lineWidth(text: androidx.compose.ui.layout.Placeable) =
            if (text.width > 0) symbol.width + symbolGap + text.width else 0

        val gap = spacing.md.roundToPx()
        val blockGap = spacing.ml.roundToPx()
        val logoGap = spacing.lg.roundToPx()
        val end = fitBarEnd(
            available = constraints.maxWidth,
            fixed = pills.width + gap + icons.width + blockGap,
            logo = logo.width + logoGap,
            time = time.width,
            withCity = lineWidth(full),
            withoutCity = lineWidth(short),
        )
        val second = when (end.weather) {
            BarWeather.WITH_CITY -> full
            BarWeather.WITHOUT_CITY -> short
            BarWeather.NONE -> null
        }?.takeIf { it.width > 0 }
        val blockWidth = maxOf(time.width, second?.let(::lineWidth) ?: 0)
        // Room for two lines whether or not there is weather, so the content below never moves.
        val tallTime = timePaint.ink(TALLEST_TIME, clockStyle.fontSize.toPx())
        val tallLine = linePaint.ink(TALLEST_LINE, lineStyle.fontSize.toPx())
        val block = tallTime.bottom - tallTime.top + INK_GAP.roundToPx() + tallLine.bottom - tallLine.top
        val height = maxOf(logo.height, pills.height, icons.height, block)

        // What is drawn, as opposed to the line boxes: the lines are spaced and aligned by their ink, so
        // the fonts' own leading does not part them and nothing is cut.
        val timeText = clock()
        val timeInk = timePaint.ink(timeText, clockStyle.fontSize.toPx())
        val value = weather()
        val lineText = value?.let { if (end.weather == BarWeather.WITH_CITY) it.temperatureAndCity ?: it.temperature else it.temperature }
        val lineSize = lineStyle.fontSize.toPx()
        val cut = second != null && lineText != null && linePaint.width(lineText, lineSize) > textRoom.maxWidth
        // A cut line can end short of its box; the difference moves it to the edge.
        val shown = if (cut) {
            TextUtils.ellipsize(lineText, TextPaint(linePaint), textRoom.maxWidth.toFloat(), TextUtils.TruncateAt.END).toString()
        } else {
            lineText.orEmpty()
        }
        val slack = if (cut && second != null) (second.width - linePaint.width(shown, lineSize)).toInt().coerceAtLeast(0) else 0
        val lineInk = linePaint.ink(if (cut) "\u2026" else shown, lineSize)
        val lineTall = linePaint.ink(lineText.orEmpty(), lineSize)
        val rtl = layoutDirection == LayoutDirection.Rtl

        // How far the line box has to move towards the end for its ink to meet the edge.
        fun InkBox.endInset() = if (rtl) left else right

        layout(constraints.maxWidth, height) {
            // Relative placing mirrors the bar in right-to-left layouts.
            fun androidx.compose.ui.layout.Placeable.at(x: Int) = placeRelative(x, (height - this.height) / 2)
            var start = 0
            if (end.logo) {
                logo.at(0)
                start = logo.width + logoGap
            }
            pills.at(start)
            icons.at(constraints.maxWidth - blockWidth - blockGap - icons.width)

            val timeTall = timeInk.bottom - timeInk.top
            val between = INK_GAP.roundToPx()
            val blockTall = if (second == null) timeTall else timeTall + between + (lineTall.bottom - lineTall.top)
            val timeBaseline = (height - blockTall) / 2 - timeInk.top
            time.placeRelative(constraints.maxWidth - time.width + timeInk.endInset(), timeBaseline - time[FirstBaseline])
            if (second != null) {
                val baseline = timeBaseline + timeInk.bottom + between - lineTall.top
                val x = constraints.maxWidth - second.width + slack + lineInk.endInset()
                second.placeRelative(x, baseline - second[FirstBaseline])
                // Centred on the figures, not on the line box.
                val figures = linePaint.ink("0", lineSize)
                symbol.placeRelative(x - symbolGap - symbol.width, baseline + (figures.top + figures.bottom - symbol.height) / 2)
            }
        }
    }
}

/** How much of the weather the bar has room for. */
internal enum class BarWeather { WITH_CITY, WITHOUT_CITY, NONE }

internal data class BarEnd(val logo: Boolean, val weather: BarWeather)

/**
 * What fits in [available] pixels beside the [fixed] tabs and icons: first the city goes, then the whole
 * weather line, then the [logo].
 */
internal fun fitBarEnd(available: Int, fixed: Int, logo: Int, time: Int, withCity: Int, withoutCity: Int): BarEnd {
    fun fits(line: Int) = fixed + logo + maxOf(time, line) <= available
    return when {
        fits(withCity) -> BarEnd(logo = true, BarWeather.WITH_CITY)
        fits(withoutCity) -> BarEnd(logo = true, BarWeather.WITHOUT_CITY)
        else -> BarEnd(logo = fits(0), BarWeather.NONE)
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

private fun Paint.width(text: String, size: Float): Float {
    textSize = size
    return measureText(text)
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
    MonoText(text(), style = style, color = MonoThemeTokens.colors.onBackground, maxLines = 1)
}

/** The symbol before the temperature. Nothing without weather. */
@Composable
private fun WeatherSymbol(weather: () -> TabBarWeather?) {
    val value = weather() ?: return
    val color = MonoThemeTokens.colors.onSurfaceMuted
    value.art?.invoke(Modifier.size(WEATHER_ICON_SIZE))
        ?: OwnTVIcon(value.icon, color, Modifier.size(WEATHER_ICON_SIZE))
}

/** The temperature, with the city when [withCity]. Nothing without weather. */
@Composable
private fun WeatherText(weather: () -> TabBarWeather?, style: TextStyle, withCity: Boolean) {
    val value = weather() ?: return
    MonoText(
        if (withCity) value.temperatureAndCity ?: value.temperature else value.temperature,
        style = style,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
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
                val portraitRadius = PORTRAIT_SIZE.toPx() / 2f
                val rim = PORTRAIT_RIM.toPx()
                if (focused) {
                    val ring = PORTRAIT_FOCUS_RING.toPx()
                    drawCircle(
                        color = colors.focusFill,
                        radius = size.minDimension / 2f - ring / 2f,
                        style = Stroke(width = ring),
                    )
                } else {
                    drawCircle(
                        color = colors.pictureShade.copy(alpha = 0.35f),
                        radius = portraitRadius + rim / 2f,
                        style = Stroke(width = rim),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.40f),
                        radius = portraitRadius - rim / 2f,
                        style = Stroke(width = rim),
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
