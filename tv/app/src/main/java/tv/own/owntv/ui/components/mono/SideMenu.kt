package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A side menu's width; a page beside one starts [MonoThemeTokens.spacing]'s `xxl` after it. */
internal val SIDE_MENU_WIDTH = 200.dp

internal data class SideMenuItem<K : Any>(val key: K, val label: String, val icon: OwnTVIcon)

/** The menu's focus: a requester for each item, and the one that has it. */
@Stable
private class SideMenuFocus<K : Any> {
    var on by mutableStateOf<K?>(null)
    private val rows = HashMap<K, FocusRequester>()

    fun row(key: K) = rows.getOrPut(key) { FocusRequester() }

    fun changed(key: K, focused: Boolean) {
        if (focused) on = key else if (on == key) on = null
    }

    /** One item up or down from the one with focus; false at the ends. */
    fun step(items: List<SideMenuItem<K>>, by: Int): Boolean {
        val next = items.getOrNull(items.indexOfFirst { it.key == on } + by) ?: return false
        return runCatching { row(next.key).requestFocus() }.getOrDefault(false)
    }
}

/**
 * A page's sections, one under the other at its start side; what is [open] shows beside them. Resting on an item
 * opens it ([onOpen]), OK or the key towards the page goes into it at once ([onInto]), and Up from the first goes to
 * the bar ([onUp]). Focus comes in on the open item, which holds [openRow].
 */
@Composable
internal fun <K : Any> SideMenu(
    items: List<SideMenuItem<K>>,
    open: K?,
    openRow: FocusRequester,
    onOpen: (K) -> Unit,
    onInto: (K) -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { SideMenuFocus<K>() }
    val shown by rememberUpdatedState(open)
    val show by rememberUpdatedState(onOpen)
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    LaunchedEffect(focus.on) {
        val key = focus.on ?: return@LaunchedEffect
        // Passing by loads nothing.
        delay(HERO_FOCUS_REST_MS)
        if (key != shown) show(key)
    }
    Column(
        modifier
            .width(SIDE_MENU_WIDTH)
            .onPreviewKeyEvent { e ->
                val action: () -> Unit = when (e.key) {
                    Key.DirectionUp -> ({ if (!focus.step(items, -1)) onUp() })
                    Key.DirectionDown -> ({ focus.step(items, 1) })
                    Key.DirectionRight -> ({ if (ltr) focus.on?.let(onInto) })
                    Key.DirectionLeft -> ({ if (!ltr) focus.on?.let(onInto) })
                    else -> return@onPreviewKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) action()
                true
            }
            .focusProperties { onEnter = { runCatching { openRow.requestFocus() } } }
            .focusGroup()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap),
    ) {
        items.forEach { item ->
            val here = Modifier.focusRequester(focus.row(item.key)).onFocusChanged { focus.changed(item.key, it.isFocused) }
            SideMenuRow(
                item.label, item.icon, chosen = item.key == open, onClick = { onInto(item.key) },
                modifier = if (item.key == open) here.focusRequester(openRow) else here,
            )
        }
    }
}

/** One line of a list at the side: an icon and a name. White with focus, a quiet fill while it is the [chosen] one. */
@Composable
internal fun SideMenuRow(label: String, icon: OwnTVIcon, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val color = if (focused) colors.onFocus else colors.onBackground
    val fill = when {
        focused -> colors.focusFill
        chosen -> colors.surface
        else -> colors.background.copy(alpha = 0f)
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(MonoThemeTokens.shapes.medium)
            .background(fill)
            .then(if (chosen) Modifier.semantics { selected = true } else Modifier)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .heightIn(min = MonoListRhythm.RowMinHeight)
            .padding(horizontal = spacing.md, vertical = MonoListRhythm.RowPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, color, Modifier.size(20.dp))
        MonoText(label, style = MonoThemeTokens.typography.label, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The direction from a page back to the menu at its start side. */
@Composable
internal fun towardsStart(): FocusDirection =
    if (LocalLayoutDirection.current == LayoutDirection.Ltr) FocusDirection.Left else FocusDirection.Right
