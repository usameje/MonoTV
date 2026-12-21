package tv.own.owntv.ui.components.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.MonoSidePanel
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelRow
import tv.own.owntv.ui.theme.ownTvTween

/**
 * The window around [MonoSidePanel] for the TV: the app's popup, Back, focus held inside, and the first
 * focus. Every menu, picker and options panel opens through here; it is the only overlay pattern
 * (`docs/design/prime-ux-spec.md`, "One overlay pattern").
 *
 * [onBack] runs on Back and on a click outside: close, or step back a page. [initialFocus] is focused one
 * frame after the panel opens and again whenever [focusKey] changes (a second page of rows).
 */
@Composable
fun MonoSidePanelHost(
    title: String,
    onBack: () -> Unit,
    count: Int? = null,
    titleMaxLines: Int = 1,
    scrollable: Boolean = true,
    initialFocus: FocusRequester? = null,
    focusKey: Any? = Unit,
    /** Scroll the content back to its top once the first focus has settled, so the first section label shows in full. */
    scrollToTopOnOpen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(focusKey) {
        if (initialFocus == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { initialFocus.requestFocus() }
        if (scrollToTopOnOpen) {
            // Focusing a row scrolls it into view; settle that, then show the top (label included).
            withFrameNanos { }
            withFrameNanos { }
            scrollState.scrollTo(0)
        }
    }
    BackHandler { onBack() }
    OwnTVPopup(onDismissRequest = onBack, stageLayout = true, stageScaled = false) {
        MonoSidePanel(
            title = title,
            count = count,
            titleMaxLines = titleMaxLines,
            scrollable = scrollable,
            scrollState = scrollState,
            scrimModifier = Modifier.longPressMenuGuard(),
            modifier = Modifier.trapAllFocusExit(),
            enterSpec = ownTvTween(MonoSidePanelDefaults.SlideMs),
            content = content,
        )
    }
}

/** A [MonoSidePanelRow] with the app's icons: [icon] leads, [locked] puts the lock before the check. */
@Composable
fun MonoSidePanelItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    iconFilled: Boolean = false,
    subtitle: String? = null,
    value: String? = null,
    count: Int? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    locked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Replaces [icon] with other leading content, drawn in the icon column. */
    leadingContent: (@Composable (tint: Color, focused: Boolean) -> Unit)? = null,
) {
    MonoSidePanelRow(
        text = text,
        onClick = onClick,
        modifier = modifier,
        subtitle = subtitle,
        value = value,
        count = count,
        checked = checked,
        enabled = enabled,
        danger = danger,
        onLongClick = onLongClick,
        leading = leadingContent ?: icon?.let { { tint: Color, _: Boolean -> OwnTVIcon(it, tint, Modifier.size(18.dp), filled = iconFilled) } },
        trailing = if (locked) { { tint: Color -> OwnTVIcon(OwnTVIcon.LOCK, tint, Modifier.size(16.dp)) } } else null,
    )
}
