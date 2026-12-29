package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Visual emphasis of a [SettingsBadge] beside a settings row's name. */
internal enum class BadgeTone { ACCENT, GOOD, BAD, NEUTRAL }

/** A short tag drawn right after a settings row's title. */
@Immutable
internal data class SettingsBadge(val text: String, val tone: BadgeTone)

/** Draws [badge] with [MonoTechBadge], keeping contrast on both resting and focused (light) rows. */
@Composable
internal fun SettingsBadgeView(badge: SettingsBadge, focused: Boolean, modifier: Modifier = Modifier) {
    if (badge.tone == BadgeTone.NEUTRAL) {
        MonoTechBadge(badge.text, modifier = modifier, onFocusFill = focused)
        return
    }
    val colors = MonoThemeTokens.colors
    val scale = if (focused) colors.ratingScaleOnFocus else colors.ratingScale
    val fill = when (badge.tone) {
        BadgeTone.ACCENT -> if (focused) colors.onFocus else colors.accent
        BadgeTone.GOOD -> scale.excellent
        BadgeTone.BAD -> scale.poor
        BadgeTone.NEUTRAL -> Color.Unspecified
    }
    val ink = if (focused) colors.focusFill else colors.background
    MonoTechBadge(badge.text, modifier = modifier, ink = ink, onFocusFill = focused, fill = fill)
}
