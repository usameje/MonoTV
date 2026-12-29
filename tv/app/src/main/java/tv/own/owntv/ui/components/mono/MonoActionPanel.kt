package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.monoPanelRowGap

/** Set inside a [MonoActionPanel]: a form row there is drawn as one of the panel's rows. */
internal val LocalPanelRows = staticCompositionLocalOf { false }

/** Wide enough for a form's own fields and two buttons side by side. */
internal val FormPanelWidth = 440.dp

/**
 * A side panel with [buttons] that stay in place under its rows: a short form, or choices that are saved
 * together. The rows scroll by themselves, and while the TV keyboard is open they end above it. A panel whose
 * rows act at once needs no buttons and no Cancel; Back closes it. [first] is the row the focus starts on, or
 * with [startOnButton] the marked button.
 */
@Composable
internal fun MonoActionPanel(
    icon: OwnTVIcon,
    title: String,
    line: String?,
    onDismiss: () -> Unit,
    first: FocusRequester,
    buttons: List<MonoWindowButton> = emptyList(),
    focusKey: Any? = Unit,
    width: Dp = FormPanelWidth,
    /** Off for rows that bring their own lazy list. */
    scrollable: Boolean = true,
    startOnButton: Boolean = false,
    /** As in [MonoSidePanelHost]. */
    aside: (@Composable () -> Unit)? = null,
    settledWidth: Dp = MonoSidePanelDefaults.SettledWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    MonoSidePanelHost(
        title = title, onBack = onDismiss, icon = icon, line = line, scrollable = false, initialFocus = first, focusKey = focusKey, width = width,
        aside = aside, settledWidth = settledWidth,
    ) {
        val ime = LocalTvImeMetrics.current
        val settled = LocalSettledPanel.current
        val rowGap = monoPanelRowGap
        CompositionLocalProvider(LocalPanelRows provides true, LocalPopupButtons provides true) {
            Column(
                Modifier.weight(1f, fill = false).then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                verticalArrangement = Arrangement.spacedBy(rowGap),
                content = content,
            )
            if (ime.visible) {
                val covered = with(LocalDensity.current) { (ime.displayHeightPx - ime.keyboardTopPx).coerceAtLeast(0).toDp() }
                Spacer(Modifier.height(covered))
            } else {
                val unused = remember { FocusRequester() }
                MonoWindowButtons(
                    buttons, if (startOnButton) first else unused,
                    if (settled && buttons.isNotEmpty()) Modifier.padding(top = MonoListRhythm.RowsToButtons - MonoSidePanelDefaults.ButtonsGap) else Modifier,
                )
            }
        }
    }
}

/** The inset of plain words inside a side panel, on the line of its rows. */
internal val panelWordsInset: Dp
    @Composable @ReadOnlyComposable get() =
        if (LocalSettledPanel.current) MonoSidePanelDefaults.SettledRowInset else MonoSidePanelDefaults.TextInset
