package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

/** A channel's [name] in quiet text and its [quality] right after it, both on one centre line in every script. */
@Composable
fun MonoQuietChannelName(name: String, quality: String?, modifier: Modifier = Modifier) = Row(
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
    quality?.let { MonoTechBadge(it, ink = muted) }
}
