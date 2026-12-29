package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The measures of a centred window: one big line icon, a title, one line, then the buttons. */
private val WindowWidth = 420.dp
private val WindowIcon = 64.dp

/** The big icon's line, 1.4 of its 24 units: as thin to the eye as the small icons beside it. */
private val WindowIconLine = 3.7.dp
private val LineWidth = 320.dp

/** One button of a window. [focused] marks the one the window opens on; [primary] gives it the accent fill at rest. */
class MonoWindowButton(
    val label: String,
    val onClick: () -> Unit,
    val focused: Boolean = false,
    val icon: OwnTVIcon? = null,
    val enabled: Boolean = true,
    val primary: Boolean = false,
)

/**
 * The centred window of the app: every question, message and progress outside a list looks like this. [icon]
 * says at a glance what it is about, [line] explains it in one sentence, [content] is what stands between
 * the words and the buttons. Lists, values and settings are side panels instead ([MonoSidePanelHost]).
 *
 * The focus goes to the button marked `focused`, and again whenever [focusKey] changes (a window that goes
 * from working to done). With [closable] off, Back does nothing.
 */
@Composable
fun MonoWindow(
    icon: OwnTVIcon,
    title: String,
    line: String?,
    onDismiss: () -> Unit,
    buttons: List<MonoWindowButton>,
    modifier: Modifier = Modifier,
    closable: Boolean = true,
    focusKey: Any? = Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(focusKey) {
        restoreAfterDialogClose(first)
    }
    MonoPopupDialog(
        onDismiss = { if (closable) onDismiss() },
        title = null,
        width = WindowWidth,
        dismissOnBackPress = closable,
        modifier = modifier.longPressMenuGuard(),
    ) {
        WindowHeading(icon, title, line)
        content()
        MonoWindowButtons(buttons, first)
    }
}

@Composable
private fun WindowHeading(icon: OwnTVIcon, title: String, line: String?) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Column(
        Modifier.fillMaxWidth().padding(start = spacing.md, end = spacing.md, top = 28.dp, bottom = spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OwnTVIcon(icon, colors.onBackground, Modifier.size(WindowIcon), strokeWidth = WindowIconLine)
        MonoText(
            title,
            style = monoHeadingStyle().copy(lineBreak = LineBreak.Heading),
            color = colors.onBackground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp),
        )
        if (!line.isNullOrBlank()) {
            MonoText(
                line,
                style = type.body.copy(lineBreak = LineBreak.Heading),
                color = colors.onSurfaceMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp).widthIn(max = LineWidth),
            )
        }
    }
}

/**
 * The buttons under a window or a panel: equally wide, side by side, filling the row. When a label does not fit
 * its share (long words in some languages), they stand under each other instead, so none is cut off.
 */
@Composable
fun MonoWindowButtons(buttons: List<MonoWindowButton>, first: FocusRequester = remember { FocusRequester() }, modifier: Modifier = Modifier) {
    if (buttons.isEmpty()) return
    val gap = MonoThemeTokens.spacing.sm
    // The marked button, or the last one: a window never opens without a focus.
    val start = buttons.indexOfFirst { it.focused }.takeIf { it >= 0 } ?: buttons.lastIndex
    Layout(
        modifier = modifier.fillMaxWidth().padding(top = MonoSidePanelDefaults.ButtonsGap),
        content = {
            buttons.forEachIndexed { index, button ->
                // Keep the marked button's node and focus if another button is inserted before it.
                key(if (index == start) -1 else index) {
                    val draw: @Composable () -> Unit = {
                        PillButton(
                            text = button.label,
                            onClick = button.onClick,
                            primary = button.primary,
                            enabled = button.enabled,
                            translucent = !button.primary,
                            horizontalPadding = MonoThemeTokens.spacing.md,
                            modifier = if (index == start) Modifier.focusRequester(first) else Modifier,
                            leadingIcon = button.icon?.let { { tint -> OwnTVIcon(it, tint, Modifier.size(18.dp)) } },
                        )
                    }
                    if (button.primary) {
                        CompositionLocalProvider(LocalPopupButtons provides false, content = draw)
                    } else {
                        draw()
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val space = gap.roundToPx()
        val share = (constraints.maxWidth - space * (measurables.size - 1)) / measurables.size
        val stacked = !buttonsFit(measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }, share)
        val width = if (stacked) constraints.maxWidth else share
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(width)) }
        val height = if (stacked) placeables.sumOf { it.height } + space * (placeables.size - 1) else placeables.maxOf { it.height }
        layout(constraints.maxWidth, height) {
            var at = 0
            placeables.forEach {
                if (stacked) it.placeRelative(0, at) else it.placeRelative(at, 0)
                at += space + if (stacked) it.height else it.width
            }
        }
    }
}

/** True when every label, [widths] wide, fits into an equal [share] of the row. */
internal fun buttonsFit(widths: List<Int>, share: Int): Boolean = widths.all { it <= share }

/**
 * A question with two answers. [focusCancel] puts the focus on the safe button, for what deletes, hides or
 * cannot be undone. [body] explains it; [line] is for what plain text cannot show. Back is [onBack].
 */
@Composable
fun MonoConfirmDialog(
    icon: OwnTVIcon,
    title: String,
    body: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    cancelLabel: String = stringResource(R.string.common_cancel),
    onBack: () -> Unit = onCancel,
    focusCancel: Boolean = false,
    confirmIcon: OwnTVIcon? = null,
    cancelIcon: OwnTVIcon? = null,
    line: @Composable ColumnScope.() -> Unit = {},
) {
    MonoWindow(
        icon = icon,
        title = title,
        line = body,
        onDismiss = onBack,
        modifier = modifier,
        buttons = listOf(
            MonoWindowButton(cancelLabel, onCancel, focused = focusCancel, icon = cancelIcon),
            MonoWindowButton(confirmLabel, onConfirm, focused = !focusCancel, icon = confirmIcon),
        ),
        content = line,
    )
}

/** A message with one button. */
@Composable
fun MonoNotice(
    title: String,
    body: String?,
    onDismiss: () -> Unit,
    icon: OwnTVIcon = OwnTVIcon.WARNING,
    ok: String = stringResource(R.string.common_ok),
) {
    MonoWindow(icon = icon, title = title, line = body, onDismiss = onDismiss, buttons = listOf(MonoWindowButton(ok, onDismiss, focused = true)))
}
