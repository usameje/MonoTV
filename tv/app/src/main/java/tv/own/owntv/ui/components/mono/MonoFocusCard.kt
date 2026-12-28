package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.theme.MonoColors

/**
 * The two ends of the focused card in a list over video: the palette's accent, and the same accent turned a little
 * toward purple, so every theme gets a card of its own colours. What is written on it uses [MonoColors.onAccent].
 */
internal fun MonoColors.focusCardColors(): Pair<Color, Color> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    // The shorter way round the colour wheel to purple, so green passes through blue and amber through red.
    val away = (PURPLE_HUE - hsv[0] + 540f) % 360f - 180f
    hsv[0] = (hsv[0] + away.coerceIn(-HUE_TURN, HUE_TURN) + 360f) % 360f
    return accent to Color(android.graphics.Color.HSVToColor(hsv))
}

/** The card itself: the two colours from its start to its end corner, over a soft shadow. */
internal fun Modifier.monoFocusCard(colors: MonoColors, shape: Shape, rtl: Boolean): Modifier {
    val (first, second) = colors.focusCardColors()
    return shadow(12.dp, shape).background(Brush.horizontalGradient(if (rtl) listOf(second, first) else listOf(first, second)), shape)
}

private const val PURPLE_HUE = 290f
private const val HUE_TURN = 30f
