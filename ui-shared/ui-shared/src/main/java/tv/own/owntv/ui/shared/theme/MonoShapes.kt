package tv.own.owntv.ui.shared.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Raw corner radii (8 / 12 / 16 / 24 dp) from `docs/ui-refactor-guide.md`. */
object MonoRadii {
    val small = 8.dp
    val medium = 12.dp
    val card = 16.dp
    val sheet = 24.dp
}

/** Shared shapes built from [MonoRadii]. */
@Immutable
data class MonoShapes(
    val small: Shape = RoundedCornerShape(MonoRadii.small),
    val medium: Shape = RoundedCornerShape(MonoRadii.medium),
    val card: Shape = RoundedCornerShape(MonoRadii.card),
    val sheet: Shape = RoundedCornerShape(MonoRadii.sheet),
    val pill: Shape = CircleShape,
)
