package tv.own.owntv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A clock number as two Western digits, "07". */
internal fun twoDigits(n: Int): String = n.toString().padStart(2, '0').westernDigits()

/**
 * One value wheel with explicit OK-to-edit D-pad mode so Up/Down never trap spatial navigation.
 */
@Composable
internal fun TimeWheel(
    value: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var editing by remember { mutableStateOf(false) }

    val bg = when {
        editing -> colors.surface
        focused -> colors.focusFill
        else -> colors.surfaceVariant
    }
    val fg = when {
        editing -> colors.accent
        focused -> colors.onFocus
        else -> colors.onBackground
    }
    val arrowColor = if (editing) colors.accent else Color.Transparent

    Box(
        modifier
            .height(84.dp)
            .background(bg, shapes.medium)
            .then(if (editing) Modifier.border(2.dp, colors.accent, shapes.medium) else Modifier)
            .onFocusChanged { if (!it.isFocused) editing = false }
            .onPreviewKeyEvent { e ->
                if (!editing || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUp(); true }
                    Key.DirectionDown -> { onDown(); true }
                    Key.Back -> { editing = false; true }
                    else -> false
                }
            }
            .combinedClickable(interactionSource = interaction, indication = null) { editing = !editing },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            MonoText("▲", style = MonoThemeTokens.typography.meta, color = arrowColor)
            MonoText(
                text = value.westernDigits(),
                style = MonoThemeTokens.typography.title.copy(fontFeatureSettings = "tnum"),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            MonoText("▼", style = MonoThemeTokens.typography.meta, color = arrowColor)
        }
    }
}
