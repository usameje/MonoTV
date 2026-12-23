package tv.own.owntv.ui.components

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * Where a [picture] of these proportions is drawn in [room], in its middle or from the edge on [side]; nothing of
 * it goes past the room.
 */
internal fun fittedPicture(picture: Size, room: Size, scale: ContentScale = ContentScale.Fit, side: PictureSide = PictureSide.MIDDLE): Rect {
    if (picture.minDimension <= 0f || room.minDimension <= 0f) return Rect(Offset.Zero, room)
    val factor = scale.computeScaleFactor(picture, room)
    val width = (picture.width * factor.scaleX).coerceAtMost(room.width)
    val height = (picture.height * factor.scaleY).coerceAtMost(room.height)
    val left = when (side) {
        PictureSide.LEFT -> 0f
        PictureSide.MIDDLE -> (room.width - width) / 2
        PictureSide.RIGHT -> room.width - width
    }
    return Rect(Offset(left, (room.height - height) / 2), Size(width, height))
}

/** Where a picture narrower than its room stands in it. */
internal enum class PictureSide {
    LEFT, MIDDLE, RIGHT;

    companion object {
        /** The start edge of [direction] when [atStart], else the middle. */
        fun of(atStart: Boolean, direction: LayoutDirection): PictureSide = when {
            !atStart -> MIDDLE
            direction == LayoutDirection.Rtl -> RIGHT
            else -> LEFT
        }
    }
}

/**
 * How round the corners of a picture [size] large are: [corner], but never more than a quarter of the shorter
 * side, so a low, wide logo does not turn into a pill.
 */
internal fun pictureCorner(size: Size, corner: Float): Float = corner.coerceIn(0f, size.minDimension / 4)

/** Rounds the corners of the picture as it is drawn inside a larger box, so the box itself never changes size. */
internal class FittedPictureShape(
    private val picture: Size,
    private val scale: ContentScale,
    private val corner: CornerSize,
    private val atStart: Boolean = false,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val at = fittedPicture(picture, size, scale, PictureSide.of(atStart, layoutDirection))
        return Outline.Rounded(RoundRect(at, CornerRadius(pictureCorner(at.size, corner.toPx(at.size, density)))))
    }
}

/**
 * How far a plate goes past a picture that is not clipped, for the picture's own square corners to lie inside
 * the plate's round ones: a corner of radius r leaves r * (1 - 1/√2) free.
 */
internal fun plateOverhang(corner: Float): Float = corner * 0.3f
