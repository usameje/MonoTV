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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A pill-shaped button. At rest [primary] fills it with the accent and the others with the surface
 * variant; in focus either one turns into a solid fill of the text colour. Text controls take no ring and
 * do not grow.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.pill
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .background(
                when {
                    focused -> colors.onBackground
                    primary -> colors.accent
                    else -> colors.surfaceVariant
                },
                shape,
            )
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { selected = primary }
            .padding(horizontal = spacing.xl, vertical = spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text,
            style = MonoThemeTokens.typography.button,
            color = when {
                focused -> colors.background
                primary -> colors.onAccent
                else -> colors.onBackground
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
