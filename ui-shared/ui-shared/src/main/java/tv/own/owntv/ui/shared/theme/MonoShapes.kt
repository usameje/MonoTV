package tv.own.owntv.ui.shared.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * The one corner-radius scale (6 / 10 / 16 dp) from `docs/ui-refactor-guide.md`:
 * [small] badges, [medium] cards, buttons, pills, chips, panel rows and text fields,
 * [large] side panels, dialogs and sheets.
 */
object MonoRadii {
    val small = 6.dp
    val medium = 10.dp
    val large = 16.dp
}

/**
 * Shared shapes built from [MonoRadii]. [circle] is only for truly round things:
 * icon-only buttons, avatars and cast photos (plus indicators like dots and toggles).
 * A focus ring uses the same shape as its element.
 */
@Immutable
data class MonoShapes(
    val small: Shape = RoundedCornerShape(MonoRadii.small),
    val medium: Shape = RoundedCornerShape(MonoRadii.medium),
    val large: Shape = RoundedCornerShape(MonoRadii.large),
    val circle: Shape = CircleShape,
)
