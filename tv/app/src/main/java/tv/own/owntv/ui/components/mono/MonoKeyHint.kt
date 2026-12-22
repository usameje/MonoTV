package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * What keys of the remote do: each of [keys] as a small translucent badge, then [label], all in the reading
 * direction: from the right in Arabic. It takes no focus.
 */
@Composable
internal fun MonoKeyHint(keys: List<String>, label: String, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            keys.forEach { MonoTechBadge(it, Modifier.widthIn(min = 26.dp), onFocusFill = false) }
        }
        MonoText(label, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1)
    }
}
