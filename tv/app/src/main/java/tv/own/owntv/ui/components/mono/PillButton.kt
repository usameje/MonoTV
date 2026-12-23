package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Set for the buttons of a popup ([MonoPopupDialog], `OwnTVPopup`): all of them take the `translucent` look, so no popup has an accent button. */
internal val LocalPopupButtons = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * A pill-shaped button. At rest [primary] fills it with the accent and the others with the surface
 * variant; in focus either one turns into a solid fill of the text colour. Text controls take no ring and
 * do not grow. [translucent] is the hero's look instead (see there).
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable (Color) -> Unit)? = null,
    alignStart: Boolean = false,
    /** Overrides the start and end padding (the compact hero buttons use 24dp). */
    horizontalPadding: androidx.compose.ui.unit.Dp? = null,
    /** The secondary look: no fill and a thin outline (while not focused). */
    outlined: Boolean = false,
    /** Overrides the label's style (the compact hero buttons use a step smaller). */
    labelStyle: androidx.compose.ui.text.TextStyle? = null,
    /**
     * The hero look: a translucent neutral fill and the text colour at rest, a solid [MonoColors.focusFill]
     * with [MonoColors.onFocus] in focus. No accent, no border; [primary] and [outlined] are ignored.
     */
    translucent: Boolean = false,
) {
    val plain = translucent || LocalPopupButtons.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.medium
    val contentColor = when {
        focused -> colors.onFocus
        plain -> colors.onBackground
        primary -> colors.onAccent
        else -> colors.onBackground
    }
    val startPad = when {
        alignStart -> spacing.ml
        leadingIcon != null -> spacing.lg
        else -> spacing.xl
    }
    val endPad = if (leadingIcon != null || alignStart) spacing.lg else spacing.xl
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .background(
                when {
                    focused -> colors.focusFill
                    plain -> colors.buttonFill
                    primary -> colors.accent
                    outlined -> androidx.compose.ui.graphics.Color.Transparent
                    else -> colors.surfaceVariant
                },
                shape,
            )
            .then(
                if (outlined && !plain && !focused) {
                    Modifier.border(2.dp, colors.onBackground.copy(alpha = 0.7f), shape)
                } else {
                    Modifier
                },
            )
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { selected = primary }
            .padding(start = horizontalPadding ?: startPad, end = horizontalPadding ?: endPad, top = spacing.sm, bottom = spacing.sm),
        contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center,
    ) {
        if (leadingIcon != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(
                    spacing.sm,
                    if (alignStart) Alignment.Start else Alignment.CenterHorizontally,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leadingIcon(contentColor)
                MonoText(
                    text,
                    style = (labelStyle ?: MonoThemeTokens.typography.button).control(),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            MonoText(
                text,
                style = (labelStyle ?: MonoThemeTokens.typography.button).control(),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
