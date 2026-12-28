package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val RING = 2.dp
private val CIRCLE = 28.dp

/** The room [MonoFailureMark] takes: its circle with the ring around it. */
val FAILURE_MARK_SIZE = CIRCLE + RING * 2

/**
 * Something failed: a filled circle in the palette's `error` colour with one large exclamation mark, a bar and a dot
 * in the page colour, the darkest of the palette. A ring in the page colour parts it from the picture it lies on.
 */
@Composable
fun MonoFailureMark(modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    Canvas(modifier.size(FAILURE_MARK_SIZE)) {
        drawCircle(colors.background)
        drawCircle(colors.error, radius = CIRCLE.toPx() / 2)
        val thick = 3.6.dp.toPx()
        val top = center.y - 8.dp.toPx()
        val bar = 10.4.dp.toPx()
        drawRoundRect(colors.background, Offset(center.x - thick / 2, top), Size(thick, bar), CornerRadius(thick / 2))
        drawCircle(colors.background, radius = 2.dp.toPx(), center = Offset(center.x, center.y + 6.dp.toPx()))
    }
}

/** The most of the screen's width a [MonoFailureCard] takes. */
const val FAILURE_CARD_MAX = 0.6f

/** The least of it on TV, so that a card with short lines is not a square. */
const val FAILURE_CARD_MIN = 0.45f

/** For a [MonoFailureCard]: as wide as its content needs, from [least] to [most] of the width there is. */
fun Modifier.failureCardWidth(least: Float, most: Float = FAILURE_CARD_MAX): Modifier = layout { measurable, constraints ->
    val room = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = (room * least).roundToInt(), maxWidth = (room * most).roundToInt()))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * The one card a failure stands in: a fill of its own that is hardly there, a hairline around it, the corners of our
 * cards, the same padding on all sides. As wide as its content needs, up to the width it is given. It never gets smaller
 * while it is shown: what arrives late or goes away moves nothing around it.
 */
@Composable
fun MonoFailureCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier
        .keepSize()
        .background(MonoThemeTokens.colors.failureFill, MonoThemeTokens.shapes.medium)
        .border(1.dp, MonoThemeTokens.colors.failureBorder, MonoThemeTokens.shapes.medium)
        .padding(MonoThemeTokens.spacing.xl),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
    content = content,
)

/** At least as large as it has ever been, within what there is room for. */
@Composable
private fun Modifier.keepSize(): Modifier {
    val largest = remember { intArrayOf(0, 0) }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = largest[0].coerceIn(constraints.minWidth, constraints.maxWidth),
                minHeight = largest[1].coerceIn(constraints.minHeight, constraints.maxHeight),
            ),
        )
        largest[0] = placeable.width
        largest[1] = placeable.height
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

/** A channel's [name] in quiet text and its [quality] right after it, both on one centre line in every script. */
@Composable
fun MonoQuietChannelName(name: String, quality: String?, modifier: Modifier = Modifier, label: String? = null) = Row(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
    verticalAlignment = Alignment.CenterVertically,
) {
    val muted = MonoThemeTokens.colors.onSurfaceMuted
    MonoText(
        text = name.westernDigits(),
        modifier = Modifier.weight(1f, fill = false),
        // The badge's own style, so the two lines of text lie alike in their boxes.
        style = MonoThemeTokens.typography.meta.centeredInLine(),
        color = muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    label?.let { MonoTechBadge(it, ink = muted) }
    quality?.let { MonoTechBadge(it, ink = muted) }
}
