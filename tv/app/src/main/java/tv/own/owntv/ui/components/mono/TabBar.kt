package tv.own.owntv.ui.components.mono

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.brand.MonoLogo
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val SELECT_DELAY_MS = 300L
private val LOGO_WIDTH = 96.dp
private val ICON_SIZE = 24.dp
private val WEATHER_ICON_SIZE = 16.dp
private val WEATHER_MAX_WIDTH = 120.dp
private val LINE_GAP = 2.dp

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
 * Selection follows focus: a tab is chosen once focus has rested on it for 300 ms, at once on OK, or when
 * focus leaves the bar downwards. While the bar has focus only the focused item has a pill; otherwise the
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
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var barFocused by remember { mutableStateOf(false) }
    // The tab focus is resting on, until it has been chosen.
    var pending by remember { mutableStateOf<Int?>(null) }
    var onAnIcon by remember { mutableStateOf(false) }
    val select by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    fun commit() {
        val tab = pending ?: return
        pending = null
        if (tab != current) select(tab)
    }
    LaunchedEffect(pending) {
        if (pending != null) {
            delay(SELECT_DELAY_MS)
            commit()
        }
    }
    val mayFocus by rememberUpdatedState(focusable)
    val down = Modifier.focusProperties {
        canFocus = mayFocus()
        if (downTarget != null) this.down = downTarget
    }

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .focusProperties { onEnter = { runCatching { selectedTab.requestFocus() } } }
            .onFocusChanged {
                if (barFocused && !it.hasFocus) commit()
                barFocused = it.hasFocus
            }
            .focusGroup()
            .onPreviewKeyEvent { e ->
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
                    ) { color -> MonoText(label, style = MonoThemeTokens.typography.label, color = color, maxLines = 1) }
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
                IconItem(OwnTVIcon.PERSON, profileLabel, onProfile, landing(TabBarIcon.PROFILE))
            }
            // The clock and the weather, one block of two lines. Each part reads its own value.
            Box { BarText(clock) }
            Box { WeatherLine(weather, withCity = true) }
            Box { WeatherLine(weather, withCity = false) }
            // Never placed: the second line's height, so the bar is as tall without weather as with it.
            MonoText("0", style = MonoThemeTokens.typography.meta, maxLines = 1)
        },
    ) { measurables, constraints ->
        val items = measurables.map { it.measure(Constraints()) }
        val logo = items[0]
        val pills = items[1]
        val icons = items[2]
        val time = items[3]
        val full = items[4]
        val short = items[5]
        val line = items[6]
        val gap = spacing.md.roundToPx()
        val logoGap = spacing.lg.roundToPx()
        val lineGap = LINE_GAP.roundToPx()

        val end = fitBarEnd(
            available = constraints.maxWidth,
            fixed = pills.width + gap + icons.width + gap,
            logo = logo.width + logoGap,
            time = time.width,
            withCity = full.width,
            withoutCity = short.width,
        )
        val second = when (end.weather) {
            BarWeather.WITH_CITY -> full
            BarWeather.WITHOUT_CITY -> short
            BarWeather.NONE -> null
        }?.takeIf { it.width > 0 }
        val blockWidth = maxOf(time.width, second?.width ?: 0)
        val secondHeight = maxOf(line.height, full.height, short.height)
        val height = maxOf(logo.height, pills.height, icons.height, time.height + lineGap + secondHeight)

        layout(constraints.maxWidth, height) {
            // Relative placing mirrors the bar in right-to-left layouts.
            fun androidx.compose.ui.layout.Placeable.at(x: Int) = placeRelative(x, (height - this.height) / 2)
            var start = 0
            if (end.logo) {
                logo.at(0)
                start = logo.width + logoGap
            }
            pills.at(start)
            if (second == null) {
                time.at(constraints.maxWidth - time.width)
            } else {
                val top = (height - time.height - lineGap - second.height) / 2
                time.placeRelative(constraints.maxWidth - time.width, top)
                second.placeRelative(constraints.maxWidth - second.width, top + time.height + lineGap)
            }
            icons.at(constraints.maxWidth - blockWidth - gap - icons.width)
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

/** The clock. Its own scope, so a new time redraws this text alone. */
@Composable
private fun BarText(text: () -> String) {
    MonoText(
        text(),
        // Tabular figures, so the minute changing moves nothing beside it.
        style = MonoThemeTokens.typography.label.copy(fontFeatureSettings = "tnum"),
        color = MonoThemeTokens.colors.onBackground,
        maxLines = 1,
    )
}

/** The second line: the symbol and the temperature, with the city when [withCity]. Nothing without weather. */
@Composable
private fun WeatherLine(weather: () -> TabBarWeather?, withCity: Boolean) {
    val value = weather() ?: return
    val color = MonoThemeTokens.colors.onSurfaceMuted
    Row(
        Modifier.widthIn(max = WEATHER_MAX_WIDTH),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        value.art?.invoke(Modifier.size(WEATHER_ICON_SIZE))
            ?: OwnTVIcon(value.icon, color, Modifier.size(WEATHER_ICON_SIZE))
        MonoText(
            if (withCity) value.temperatureAndCity ?: value.temperature else value.temperature,
            style = MonoThemeTokens.typography.meta.copy(fontFeatureSettings = "tnum"),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun IconItem(icon: OwnTVIcon, label: String, onClick: () -> Unit, modifier: Modifier) {
    BarItem(onClick, modifier.semantics { contentDescription = label }, quiet = false) { color ->
        OwnTVIcon(icon, color, Modifier.size(ICON_SIZE))
    }
}

/** One item of the bar. Its size is the same in every state. */
@Composable
private fun BarItem(
    onClick: () -> Unit,
    modifier: Modifier,
    quiet: Boolean,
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
                    focused -> colors.onBackground
                    quiet -> colors.surfaceVariant
                    else -> Color.Transparent
                },
                MonoThemeTokens.shapes.pill,
            )
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        content(
            when {
                focused -> colors.background
                quiet -> colors.onBackground
                else -> colors.onSurfaceMuted
            },
        )
    }
}
