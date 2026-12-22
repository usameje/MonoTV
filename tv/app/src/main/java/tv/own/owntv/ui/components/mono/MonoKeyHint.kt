package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * What keys of the remote do: each of [keys] as a small cap with a thin outline, then [label]. The caps are
 * always left to right, as on the remote; the label follows them in the reading direction. It takes no focus.
 */
@Composable
internal fun MonoKeyHint(keys: List<String>, label: String, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) { keys.forEach { KeyCap(it) } }
        }
        MonoText(label, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1)
    }
}

@Composable
private fun KeyCap(key: String) {
    val muted = MonoThemeTokens.colors.onSurfaceMuted
    Box(
        Modifier
            .border(1.dp, muted.copy(alpha = 0.5f), MonoThemeTokens.shapes.small)
            .widthIn(min = 26.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { MonoText(key, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 1) }
}
