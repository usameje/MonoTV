package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.features.settings.mono.MonoToggle
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.LocalOnFocusFill
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelRow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.text.control

private val ArrowSize = 16.dp
private val ArrowGap = 6.dp

/** The head of a side panel: the title, with a small [icon] and one muted [line] when the panel explains itself there. */
@Composable
fun MonoPanelHeading(icon: OwnTVIcon?, title: String, line: String?) {
    val settled = LocalSettledPanel.current
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val inset = if (settled) MonoSidePanelDefaults.SettledRowInset else MonoSidePanelDefaults.TextInset
    val bottom = if (settled) MonoListRhythm.TitleToContent else MonoThemeTokens.spacing.md
    val titleStyle = if (settled) {
        monoHeadingStyle().copy(
            fontSize = MonoSidePanelDefaults.SettledTitleSize,
            lineHeight = MonoSidePanelDefaults.SettledTitleLineHeight,
        )
    } else {
        type.heading
    }
    Row(
        Modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md),
    ) {
        if (icon != null) {
            OwnTVIcon(
                icon,
                colors.onBackground,
                Modifier.padding(top = if (settled) 3.dp else 1.dp).size(if (settled) 24.dp else 22.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            MonoText(title, style = titleStyle, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!line.isNullOrBlank()) {
                MonoText(
                    line, style = type.meta, color = colors.onSurfaceMuted, modifier = Modifier.padding(top = MonoThemeTokens.spacing.xs),
                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A muted note between a panel's rows and its buttons. */
@Composable
fun MonoPanelNote(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    val inset = if (LocalSettledPanel.current) MonoSidePanelDefaults.SettledRowInset else MonoSidePanelDefaults.TextInset
    MonoText(
        text,
        style = MonoThemeTokens.typography.meta,
        color = if (error) MonoThemeTokens.colors.error else MonoThemeTokens.colors.onSurfaceMuted,
        modifier = modifier.fillMaxWidth().padding(start = inset, end = inset, top = MonoThemeTokens.spacing.sm),
    )
}

/**
 * A value changed in place: ◀ ▶ step it while the row is focused, the way the page is read (towards the end is
 * more). [onStep] gets -1 or 1 and how long the key has been held, counted in its repeats. OK goes to the
 * next row, unless [onClick] says otherwise.
 */
@Composable
fun MonoStepRow(
    icon: OwnTVIcon,
    label: String,
    value: String,
    onStep: (direction: Int, repeats: Int) -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val direction = LocalLayoutDirection.current
    val focusManager = LocalFocusManager.current
    MonoSidePanelRow(
        text = label,
        onClick = onClick ?: { focusManager.moveFocus(FocusDirection.Down); Unit },
        modifier = modifier.onPreviewKeyEvent { event ->
            val step = when (event.key.horizontalDirection(direction)) {
                HorizontalDirection.START -> -1
                HorizontalDirection.END -> 1
                null -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) onStep(step, event.nativeKeyEvent.repeatCount)
            true
        },
        leading = { tint, _ -> OwnTVIcon(icon, tint, Modifier.size(18.dp)) },
        trailing = { tint -> StepValue(value, tint, rtl = direction == LayoutDirection.Rtl) },
    )
}

/** The value between two arrows on the focused row; elsewhere alone, at the place it has between them. */
@Composable
private fun StepValue(value: String, tint: Color, rtl: Boolean) {
    val focused = LocalOnFocusFill.current
    val colors = MonoThemeTokens.colors
    Row(
        if (focused) Modifier else Modifier.padding(end = ArrowSize + ArrowGap),
        horizontalArrangement = Arrangement.spacedBy(ArrowGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (focused) OwnTVIcon(if (rtl) OwnTVIcon.CHEVRON else OwnTVIcon.CHEVRON_LEFT, tint, Modifier.size(ArrowSize))
        MonoText(
            value,
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ).control(),
            color = if (focused) colors.onFocus else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (focused) OwnTVIcon(if (rtl) OwnTVIcon.CHEVRON_LEFT else OwnTVIcon.CHEVRON, tint, Modifier.size(ArrowSize))
    }
}

/** A row that is switched on and off in place. */
@Composable
fun MonoSwitchRow(
    text: String,
    on: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: OwnTVIcon? = null,
    enabled: Boolean = true,
) {
    MonoSidePanelRow(
        text = text,
        subtitle = subtitle,
        enabled = enabled,
        onClick = onToggle,
        wrapText = true,
        modifier = modifier.semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off },
        leading = icon?.let { { tint, _ -> OwnTVIcon(it, tint, Modifier.size(18.dp)) } },
        trailing = { MonoToggle(on, onFocusSurface = LocalOnFocusFill.current) },
    )
}
