package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A pill-shaped button. [primary] fills it with the accent: the main action, or the chosen one of a
 * set. The focus ring stands off the fill, so it shows on both kinds.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.pill
    Box(
        modifier
            .monoFocusScale(focused)
            .monoFocusBorder(focused, shape, colors.accent)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { selected = primary }
            .padding(spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .background(if (primary) colors.accent else colors.surfaceVariant, shape)
                .padding(horizontal = spacing.xl, vertical = spacing.sm),
        ) {
            MonoText(
                text,
                style = MonoThemeTokens.typography.label,
                color = if (primary) colors.onAccent else colors.onBackground,
                maxLines = 1,
            )
        }
    }
}
