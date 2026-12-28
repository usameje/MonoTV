package tv.own.owntv.features.library

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The one pill a Library page may have over what it shows, with the words after it. */
internal class LibraryTool(
    val label: String,
    val icon: OwnTVIcon,
    val note: String? = null,
    /** Something the pill opened is over the page. */
    val busy: Boolean = false,
    val onClick: () -> Unit,
)

/** Up from the page's first line: to its pill when it has one, else to the bar. */
internal fun upFrom(tool: LibraryTool?, pill: FocusRequester, host: LibraryPageHost): () -> Unit = {
    if (tool == null || !runCatching { pill.requestFocus() }.getOrDefault(false)) host.onUp()
}

/** [tool] at the top of its page. Down goes into the page ([onDown]), Up to the bar, back towards the start to the menu. */
@Composable
internal fun LibraryToolRow(tool: LibraryTool, pill: FocusRequester, layout: LibraryLayout, onDown: () -> Unit, onUp: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val back = towardsStart()
    Row(
        modifier
            .padding(start = layout.start, top = layout.top)
            .onPreviewKeyEvent { e ->
                if (e.key != Key.DirectionDown && e.key != Key.DirectionUp) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    if (e.key == Key.DirectionDown) onDown() else onUp()
                }
                true
            }
            .focusProperties { onExit = { if (requestedFocusDirection in SIDEWAYS && requestedFocusDirection != back) cancelFocusChange() } }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoVodToolbarPill(label = tool.label, icon = tool.icon, onClick = tool.onClick, modifier = Modifier.focusRequester(pill))
        tool.note?.let {
            MonoText(it, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1)
        }
    }
}

internal val SIDEWAYS = setOf(FocusDirection.Left, FocusDirection.Right)
