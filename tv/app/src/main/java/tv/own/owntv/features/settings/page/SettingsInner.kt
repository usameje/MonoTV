package tv.own.owntv.features.settings.page

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.settings.LocalSettingsPanel
import tv.own.owntv.features.settings.PickerDialog
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.SettingsPanelState
import tv.own.owntv.features.settings.StageAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.edgeScrollSpec
import tv.own.owntv.ui.components.mono.MonoPageHeading
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What a page inside Settings needs to stand beside the menu, as the page it was opened from does. */
@Stable
internal class SettingsInner(
    val state: SettingsPageState,
    val places: List<SettingsPlace>,
    val who: SettingsWho?,
    val onFocusBar: () -> Unit,
    val onEntryHook: ((() -> Boolean)?) -> Unit,
)

/** Set while a page inside Settings is drawn; not in the windows over it, nor where the same page is part of the setup. */
internal val LocalSettingsInner = staticCompositionLocalOf<SettingsInner?> { null }

/** The rows of a page as they were placed, so that those that touch are drawn as one card. */
@Stable
private class InnerCards {
    var root: LayoutCoordinates? = null
    val rows = mutableStateMapOf<Any, Rect>()
}

private val LocalInnerCards = staticCompositionLocalOf<InnerCards?> { null }

/** One rectangle for every run of [rows] without a gap in between. */
internal fun cardRuns(rows: Collection<Rect>): List<Rect> = rows.sortedBy { it.top }.fold(emptyList()) { cards, row ->
    val last = cards.lastOrNull()
    if (last != null && row.top - last.bottom <= 1f) cards.dropLast(1) + last.copy(bottom = maxOf(last.bottom, row.bottom)) else cards + row
}

/** Marks a row of the page: it lies on a card, with the rows next to it. */
internal fun Modifier.innerRow(): Modifier = composed {
    val cards = LocalInnerCards.current ?: return@composed background(MonoThemeTokens.colors.surface, MonoThemeTokens.shapes.large)
    val key = remember { Any() }
    DisposableEffect(cards) { onDispose { cards.rows.remove(key) } }
    onPlaced { place ->
        val root = cards.root?.takeIf { it.isAttached } ?: return@onPlaced
        cards.rows[key] = root.localBoundingBoxOf(place, clipBounds = false)
    }
}

/**
 * The page of one setting: the menu stays at the start side, the rows stand in cards under the page's name, and at the
 * end side is what the focused row does. The keys go to the menu and back as on the first page.
 */
@Composable
internal fun SettingsInnerPage(
    inner: SettingsInner,
    title: String,
    panel: SettingsPanelState,
    scroll: ScrollState,
    rowsFocus: FocusRequester,
    modifier: Modifier = Modifier,
    top: (@Composable ColumnScope.() -> Unit)? = null,
    toolbar: (@Composable RowScope.() -> Unit)? = null,
    list: (@Composable (Modifier) -> Unit)? = null,
    rows: @Composable ColumnScope.() -> Unit,
) {
    val enter = { tryFocus(panel.last) || tryFocus(rowsFocus) }
    DisposableEffect(inner, panel, rowsFocus) {
        inner.onEntryHook { (inner.state.inRows && enter()) || tryFocus(inner.state.menu) || enter() }
        onDispose { inner.onEntryHook(null) }
    }
    val help = panel.help?.takeIf { inner.state.inRows }
    CompositionLocalProvider(LocalSettingsPanel provides panel) {
        SettingsFrame(
            modifier,
            menu = {
                Box(Modifier.focusProperties { onEnter = { tryFocus(inner.state.menu) } }.focusGroup()) {
                    SettingsMenu(inner.state, inner.places, inner.who, inner.onFocusBar) { place ->
                        if (place == inner.state.place) enter() else inner.state.enter(place)
                    }
                }
            },
            explanation = if (help == null && top == null) null else ({ InnerExplanation(help, panel.icon, top) }),
        ) { place ->
            Column(place.onFocusChanged { if (it.hasFocus) inner.state.inRows = true }) {
                InnerHeading(title, toolbar)
                if (list != null) list(Modifier.weight(1f).fillMaxWidth().focusRequester(rowsFocus).focusGroup()) else InnerRows(scroll, rowsFocus, Modifier.weight(1f), rows)
            }
        }
    }
}

private fun tryFocus(to: FocusRequester?): Boolean = to != null && runCatching { to.requestFocus() }.getOrDefault(false)

@Composable
private fun InnerHeading(title: String, toolbar: (@Composable RowScope.() -> Unit)?) {
    MonoPageHeading(title)
    if (toolbar != null) {
        val spacing = MonoThemeTokens.spacing
        Row(
            Modifier.fillMaxWidth().padding(bottom = spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            content = toolbar,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InnerRows(scroll: ScrollState, focus: FocusRequester, modifier: Modifier, rows: @Composable ColumnScope.() -> Unit) {
    val cards = remember { InnerCards() }
    val surface = MonoThemeTokens.colors.surface
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec, LocalInnerCards provides cards) {
        Column(
            modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .focusGroup()
                .softFoot(scroll, MonoThemeTokens.colors.background)
                .verticalScroll(scroll)
                .onPlaced { cards.root = it }
                .drawBehind {
                    val corner = CornerRadius(CARD_CORNER.toPx())
                    cardRuns(cards.rows.values).forEach { drawRoundRect(surface, it.topLeft, it.size, corner) }
                }
                .padding(bottom = MonoListRhythm.ScreenEdge),
            content = rows,
        )
    }
}

/** What the focused row does: a picture of the page's own over it, and what the row adds under it. */
@Composable
private fun InnerExplanation(help: SettingHelp?, icon: OwnTVIcon, top: (@Composable ColumnScope.() -> Unit)?) {
    Column(Modifier.fillMaxSize()) {
        if (help == null) {
            top?.invoke(this)
            return@Column
        }
        SettingsExplanation(icon, help.title, help.text, preview = top?.let { { it() } }, facts = help.facts)
        help.extra?.invoke()
        help.footer?.invoke()
    }
}

/** The words under a row's name: what it is set to, or a line about it that the explanation does not already say. */
@Composable
private fun SettingValue?.words(line: String?): String? = when (this) {
    null -> line
    is SettingValue.Switch, is SettingValue.Custom -> null
    is SettingValue.Choice -> text
    is SettingValue.Opens -> text?.takeIf { it.isNotBlank() } ?: line
    is SettingValue.Stepper -> text
    is SettingValue.Segmented -> options.getOrNull(selected)
    is SettingValue.Saved -> text
    is SettingValue.Action -> listOfNotNull(text, line).joinToString(" · ")
}

/** A setting's line on a page inside Settings, in the look of the first page. */
@Composable
internal fun SettingsInnerRow(
    icon: OwnTVIcon,
    title: String,
    line: String?,
    value: SettingValue?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    help: SettingHelp? = null,
    onHold: (() -> Unit)? = null,
    enabled: Boolean = true,
    /** What holding OK does. */
    holdHint: Int = R.string.content_key_options,
    /** What can be done with the row's subject: OK shows them in the panel at the end side. */
    actions: List<StageAction> = emptyList(),
    /** Only there to be read. */
    fact: Boolean = false,
    badge: SettingsBadge? = null,
    below: (@Composable (focused: Boolean) -> Unit)? = null,
    expanded: Boolean? = null,
) {
    val panel = LocalSettingsPanel.current
    val self = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var heldAt by remember { mutableLongStateOf(-HOLD_GUARD_MS) }
    var acting by remember { mutableStateOf(false) }
    // What was chosen in the panel runs once the focus is back on the row, so that a window it opens keeps the focus.
    var chosen by remember { mutableStateOf<(() -> Unit)?>(null) }
    ReturnFocus(acting, self) { chosen?.also { chosen = null }?.invoke() }
    val about = help ?: SettingHelp(title, line.orEmpty())
    if (focused && panel != null) SideEffect { panel.help = about; panel.icon = icon; panel.last = self }
    val row = SettingsRow(
        key = title,
        icon = icon,
        title = title,
        help = about.text,
        value = value.words(line?.takeIf { it != about.text || badge != null }),
        on = (value as? SettingValue.Switch)?.on,
        badge = badge,
        okHint = when {
            fact -> null
            about.okHint != null -> about.okHint
            actions.isNotEmpty() -> R.string.settings_key_actions
            value is SettingValue.Switch -> R.string.settings_key_switch
            value == null || value is SettingValue.Opens || value is SettingValue.Action -> R.string.settings_key_open
            else -> R.string.settings_key_change
        },
        holdHint = holdHint.takeIf { onHold != null },
        onHold = onHold?.let { hold -> { heldAt = SystemClock.uptimeMillis(); hold() } },
        // Letting go after a hold is not a press of its own.
        onClick = { if (SystemClock.uptimeMillis() - heldAt > HOLD_GUARD_MS) if (actions.isNotEmpty()) acting = true else onClick() },
    )
    val custom = value as? SettingValue.Custom
    SettingsRowItem(
        row,
        modifier.innerRow().focusRequester(self).onFocusChanged { focused = it.isFocused },
        enabled = enabled, end = custom?.let { { _ -> it.content() } }, below = below, expanded = expanded,
    )
    if (acting) {
        val later = actions.map { action ->
            if (action.repeats) action
            else StageAction(action.icon, action.label, { chosen = action.onClick }, action.onLongClick?.let { hold -> { chosen = hold } }, action.danger, about = action.about)
        }
        SettingsActions(icon, title, null, later) { acting = false }
    }
}

/** A line that is only there to be read, and still takes the focus so that a page is never without one. */
@Composable
internal fun SettingsFact(icon: OwnTVIcon, title: String, line: String? = null, about: String = "", modifier: Modifier = Modifier) =
    SettingsInnerRow(icon, title, line, null, {}, modifier, help = SettingHelp(title, about), fact = true)

/** A setting with a few values: OK opens them in the panel. */
@Composable
internal fun SettingsChoiceRow(icon: OwnTVIcon, title: String, about: String, options: List<String>, chosen: Int, modifier: Modifier = Modifier, onChoose: (Int) -> Unit) {
    val self = remember { FocusRequester() }
    var open by remember { mutableStateOf(false) }
    ReturnFocus(open, self)
    SettingsInnerRow(
        icon, title, null, SettingValue.Choice(options.getOrElse(chosen) { "" }), { open = true }, modifier.focusRequester(self), help = SettingHelp(title, about),
    )
    if (open) {
        PickerDialog(
            title = title,
            options = options.mapIndexed { index, text -> index.toString() to text },
            selected = chosen.toString(),
            onSelect = { open = false; onChoose(it.toInt()) },
            onDismiss = { open = false },
        )
    }
}

/** When what is [open] over the page closes, the focus goes back [to] the row that opened it. */
@Composable
private fun ReturnFocus(open: Boolean, to: FocusRequester, then: () -> Unit = {}) {
    var was by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!open && was) {
            withFrameNanos { }
            tryFocus(to)
            then()
        }
        was = open
    }
}

/**
 * What can be done with a row's subject, on a page of its own. OK does it and closes the page, unless it is done step by
 * step: then [place] shows at the end side where the subject stands now, as the list itself is covered.
 */
@Composable
internal fun SettingsActions(
    icon: OwnTVIcon,
    title: String,
    line: String?,
    actions: List<StageAction>,
    place: (@Composable () -> Unit)? = null,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    var at by remember { mutableIntStateOf(0) }
    val action = actions.getOrNull(at)
    MonoSidePanelHost(
        title = title, onBack = onClose, icon = icon, line = line, initialFocus = first,
        aside = when {
            action == null -> null
            action.repeats && place != null -> place
            action.about == null -> null
            else -> ({ SettingsExplanation(action.icon, action.label, action.about) })
        },
    ) {
        actions.forEachIndexed { index, action ->
            MonoSidePanelItem(
                text = action.label,
                icon = action.icon,
                onClick = { if (!action.repeats) onClose(); action.onClick() },
                onLongClick = action.onLongClick?.let { hold -> { onClose(); hold() } },
                danger = action.danger,
                wrapText = true,
                modifier = (if (index == 0) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) at = index },
            )
        }
    }
}

private val CARD_CORNER = 16.dp
private const val HOLD_GUARD_MS = 800L
