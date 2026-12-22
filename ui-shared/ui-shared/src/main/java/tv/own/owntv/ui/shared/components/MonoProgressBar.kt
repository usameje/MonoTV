package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Where the filled part of a bar goes, in pixels. */
internal data class ProgressFill(val left: Float, val width: Float)

/**
 * The filled part of a [width] × [height] bar at [progress] (0 to 1), from the left, or from the right with
 * [fromRight]. Anything started shows at least a piece twice as long as the bar is high; nothing started, nothing.
 */
internal fun progressFill(progress: Float, width: Float, height: Float, fromRight: Boolean): ProgressFill {
    val p = progress.coerceIn(0f, 1f)
    if (p == 0f || p.isNaN()) return ProgressFill(if (fromRight) width else 0f, 0f)
    val done = (width * p).coerceAtLeast(height * 2f).coerceAtMost(width)
    return ProgressFill(if (fromRight) width - done else 0f, done)
}

/** Bars fill from the reading direction's start; media time ([alwaysLtr]) runs left to right in every language. */
internal fun fillsFromRight(direction: LayoutDirection, alwaysLtr: Boolean): Boolean = direction == LayoutDirection.Rtl && !alwaysLtr

/** What lies directly behind a progress bar; it alone decides the bar's colours ([progressBarColors]). */
enum class BarBackground {
    /** A surface, or a picture washed with the page colour (the heroes, the Live info cards): light in a light theme. */
    Page,

    /** A dark gradient or scrim over a picture or a video (cards, the player's timeline), in every theme. */
    Dark,

    /** The fill of a focused row (`focusFill`). */
    Focus,
}

/** The filled and the empty part of a bar. */
internal data class ProgressBarColors(val fill: Color, val track: Color)

internal fun progressBarColors(colors: MonoColors, behind: BarBackground): ProgressBarColors = when (behind) {
    BarBackground.Page -> ProgressBarColors(colors.accent, colors.progressTrack)
    BarBackground.Dark -> ProgressBarColors(colors.accentOnDark, colors.progressTrackOnPicture)
    BarBackground.Focus -> ProgressBarColors(colors.accent, colors.onFocus.copy(alpha = colors.progressTrack.alpha))
}

/**
 * The one progress bar of the app, for cards, heroes, the Details pages and the player's timeline: the
 * watched part in the accent, the rest translucent and drawn only where the bar is not filled, so it never tints
 * the accent; both follow what is [behind] the bar. [progress] null only keeps the bar's room. [buffered] (the
 * player) is a thin line in the filled part's colour inside the rest.
 */
@Composable
fun MonoProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    alwaysLtr: Boolean = false,
    buffered: Float = 0f,
    behind: BarBackground = BarBackground.Page,
) {
    val (fill, track) = progressBarColors(MonoThemeTokens.colors, behind)
    Box(
        modifier.height(height).drawBehind {
            if (progress == null) return@drawBehind
            val fromRight = fillsFromRight(layoutDirection, alwaysLtr)
            val round = CornerRadius(size.height / 2f)
            val done = progressFill(progress, size.width, size.height, fromRight)
            drawPath(barPath(ProgressFill(0f, size.width), size.height, round, minus = done), track)
            if (buffered > progress) {
                val ahead = progressFill(buffered, size.width, size.height, fromRight)
                val line = size.height / 4f
                drawRoundRect(fill, Offset(ahead.left, (size.height - line) / 2f), Size(ahead.width, line), CornerRadius(line / 2f))
            }
            if (done.width > 0f) drawRoundRect(fill, Offset(done.left, 0f), Size(done.width, size.height), round)
        },
    )
}

/** The rounded shape of [part], without the rounded shape of [minus]. */
private fun barPath(part: ProgressFill, height: Float, round: CornerRadius, minus: ProgressFill): Path {
    fun shape(fill: ProgressFill) = Path().apply { addRoundRect(RoundRect(Rect(Offset(fill.left, 0f), Size(fill.width, height)), round)) }
    return if (minus.width > 0f) Path.combine(PathOperation.Difference, shape(part), shape(minus)) else shape(part)
}

/** [MonoProgressBar] at the foot of a card's picture, over a soft dark gradient that keeps it readable on any picture. */
@Composable
fun PictureProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val shade = MonoThemeTokens.colors.pictureShade
    Box(
        modifier.fillMaxSize().drawWithCache {
            val gradient = Brush.verticalGradient(0.62f to shade.copy(alpha = 0f), 0.88f to shade.copy(alpha = 0.60f), 1f to shade.copy(alpha = 0.78f))
            onDrawBehind { drawRect(gradient) }
        },
        contentAlignment = Alignment.BottomCenter,
    ) {
        MonoProgressBar(progress, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), behind = BarBackground.Dark)
    }
}
