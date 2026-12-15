package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.theme.animationsOn

private const val HOLD_MS = 1_000L
private val SCROLL_PER_SECOND = 40.dp

/**
 * A card's one-line title. It ends in an ellipsis, unless the card is [focused] and the title does not
 * fit: then it scrolls from its first word to its last, waits, goes back and repeats. With animations
 * off it never moves.
 *
 * The movement is on a graphics layer, so only the title is redrawn.
 */
@Composable
internal fun TitleText(
    text: String,
    focused: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
) {
    var width by remember { mutableIntStateOf(0) }
    val active = focused && animationsOn
    val measurer = rememberTextMeasurer()
    val full = remember(active, text, style) {
        if (!active) {
            null
        } else {
            measurer.measure(text, style.merge(TextStyle(textDirection = TextDirection.Content)), softWrap = false, maxLines = 1)
        }
    }
    val overflow = if (full == null || width == 0) 0 else (full.size.width - width).coerceAtLeast(0)
    // The text's own direction, not the layout's: an Arabic title starts at the right in an LTR layout.
    val rtl = overflow > 0 && full?.getParagraphDirection(0) == ResolvedTextDirection.Rtl
    // Both are new whenever focus or the title changes, which puts the title back at once.
    val travelled = remember(active, text, overflow) { Animatable(0f) }
    var moving by remember(active, text, overflow) { mutableStateOf(false) }
    val speed = with(LocalDensity.current) { SCROLL_PER_SECOND.toPx() }
    LaunchedEffect(travelled) {
        if (overflow == 0) return@LaunchedEffect
        while (true) {
            delay(HOLD_MS)
            moving = true
            travelled.animateTo(overflow.toFloat(), tween((overflow / speed * 1000).toInt(), easing = LinearEasing))
            delay(HOLD_MS)
            travelled.snapTo(0f)
        }
    }
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = lineHeight)
            .onSizeChanged { width = it.width }
            .drawWithContent {
                if (!moving) {
                    drawContent()
                } else {
                    // Cuts the sides only: dots and tashkeel reach above and below the line.
                    clipRect(left = 0f, top = -size.height, right = size.width, bottom = size.height * 2) {
                        this@drawWithContent.drawContent()
                    }
                }
            },
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
    ) {
        if (!moving) {
            MonoText(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            MonoText(
                text,
                Modifier.layout { measurable, constraints ->
                    val line = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                    layout(constraints.maxWidth, line.height) {
                        // Placed by the pixel, so that an RTL layout does not mirror it.
                        line.placeWithLayer(if (rtl) constraints.maxWidth - line.width else 0, 0) {
                            translationX = if (rtl) travelled.value else -travelled.value
                        }
                    }
                },
                style = style,
                color = color,
                maxLines = 1,
            )
        }
    }
}
