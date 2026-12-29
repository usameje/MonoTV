package tv.own.owntv.ui.shared.text

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private const val RTL_MARK = '\u200F'

/**
 * A sentence of the app's own that begins with a name in Latin letters ("Xtream …"). A text runs the way its
 * first letter does, so on a right-to-left page such a sentence would come out scrambled; it is told to run
 * with the page. One without a right-to-left letter stays as it is.
 */
@Composable
fun String.inPageDirection(): String = inPageDirection(LocalLayoutDirection.current == LayoutDirection.Rtl)

internal fun String.inPageDirection(rtl: Boolean): String {
    if (!rtl) return this
    val first = firstOrNull { it.isLetter() } ?: return this
    return if (first.isRtl() || none { it.isRtl() }) this else RTL_MARK + this
}

private fun Char.isRtl(): Boolean = when (Character.getDirectionality(this)) {
    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
    else -> false
}
