package tv.own.owntv.mobile.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.staticCompositionLocalOf
import tv.own.owntv.core.theme.AnimationLevel

/**
 * How things move in this app.
 *
 * These are effects: anything that changes colour, alpha or elevation. No bounce, ever. A colour that
 * overshoots is a flicker, not an object.
 *
 * With animations off every spec is [snap], so nothing is merely *fast*: it is absent. That is what
 * the setting promises, and it means a caller reaching for one of these never has to check it.
 *
 * **Not** a Material `MotionScheme`. That interface and `MaterialExpressiveTheme` are both `internal`
 * in material3 1.4.0, which is the version this app resolves — the plan's pre-check said otherwise and
 * has been corrected. Material's own components therefore keep Material's own motion until the day
 * that interface opens up; this scheme is what *this app's* animations use.
 */
class MobileMotion(level: AnimationLevel) {

    private val off = level == AnimationLevel.OFF

    /** Something small and quick, and never bouncy: a press, a chip, a colour. */
    fun <T> fast(): FiniteAnimationSpec<T> =
        if (off) snap() else spring(Spring.DampingRatioNoBouncy, 900f)
}

/** The app's motion, read once at the theme rather than by every control that animates. */
val LocalMobileMotion = staticCompositionLocalOf { MobileMotion(AnimationLevel.FULL) }
