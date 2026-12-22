package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val FOCUS_MS = 150

/** The focus lift, on the graphics layer only, so nothing is measured or placed again. */
@Composable
internal fun Modifier.monoFocusScale(focused: Boolean): Modifier {
    val scale = animateFloatAsState(
        targetValue = if (focused) CardSizes.FOCUS_SCALE else 1f,
        animationSpec = ownTvTween(FOCUS_MS),
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** The focus ring, drawn over the content along [shape]. */
internal fun Modifier.monoFocusBorder(focused: Boolean, shape: Shape, color: Color): Modifier =
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = Stroke(CardSizes.focusBorder.toPx())
        onDrawWithContent {
            drawContent()
            if (focused) drawOutline(outline, color, style = stroke)
        }
    }

/**
 * The focusable base of the media cards. The [artwork] lifts and takes the accent border; the [caption]
 * under it stays still, but is part of the same focus target, so scrolling to the card shows both.
 */
@Composable
fun FocusableCard(
    onClick: () -> Unit,
    width: Dp,
    artworkHeight: Dp,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    caption: @Composable ColumnScope.(focused: Boolean) -> Unit = {},
    /** The artwork's shape and its focus ring's: `medium` for cards, `circle` for cast photos. */
    shape: androidx.compose.ui.graphics.Shape = MonoThemeTokens.shapes.medium,
    artwork: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    Column(
        modifier
            // Above its neighbours, so the next card does not draw over the lifted one.
            .zIndex(if (focused) 1f else 0f)
            .width(width)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
    ) {
        Box(
            Modifier
                .width(width)
                .height(artworkHeight)
                .monoFocusScale(focused)
                .monoFocusBorder(focused, shape, colors.accent)
                .background(colors.surface, shape),
        ) { artwork(focused) }
        caption(focused)
    }
}

@Preview
@Composable
private fun FocusableCardPreview() {
    MonoTheme(MonoFormFactor.TV) {
        FocusableCard(onClick = {}, width = CardSizes.posterWidth, artworkHeight = CardSizes.posterHeight) {}
    }
}
