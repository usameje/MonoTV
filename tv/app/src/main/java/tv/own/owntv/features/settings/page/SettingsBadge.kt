package tv.own.owntv.features.settings.page

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val BADGE_EXTRA_HEIGHT = 6.dp
private val BADGE_EXTRA_SIDE = 4.dp
private val CHECK_SIZE = 22.dp

/** Visual emphasis of a [SettingsBadge] at the end of a settings row. */
internal enum class BadgeTone { ACCENT, GOOD, BAD, NEUTRAL }

/** A short tag (or check mark when [check] is true) drawn at the end of a settings row. */
@Immutable
internal data class SettingsBadge(val text: String, val tone: BadgeTone, val check: Boolean = false)

/** Draws [badge] with [MonoTechBadge] (or a check mark), keeping contrast on both resting and focused (light) rows. */
@Composable
internal fun SettingsBadgeView(badge: SettingsBadge, focused: Boolean, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val scale = if (focused) colors.ratingScaleOnFocus else colors.ratingScale
    if (badge.check) {
        OwnTVIcon(
            OwnTVIcon.CHECK,
            scale.excellent,
            modifier.size(CHECK_SIZE).semantics { contentDescription = badge.text },
        )
        return
    }
    // Taller than the facts badge with extra side room so Arabic tails and word badges fit cleanly.
    val height = ratingLineHeight() + BADGE_EXTRA_HEIGHT
    val side = Modifier.padding(horizontal = BADGE_EXTRA_SIDE)
    if (badge.tone == BadgeTone.NEUTRAL) {
        MonoTechBadge(badge.text, modifier = modifier, textModifier = side, onFocusFill = focused, height = height)
        return
    }
    val fill = when (badge.tone) {
        BadgeTone.ACCENT -> if (focused) colors.onFocus else colors.accent
        BadgeTone.GOOD -> scale.excellent
        BadgeTone.BAD -> scale.poor
        BadgeTone.NEUTRAL -> Color.Unspecified
    }
    val ink = if (focused) colors.focusFill else colors.background
    MonoTechBadge(badge.text, modifier = modifier, ink = ink, textModifier = side, onFocusFill = focused, fill = fill, height = height)
}
