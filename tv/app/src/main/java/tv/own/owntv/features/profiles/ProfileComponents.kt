package tv.own.owntv.features.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import tv.own.owntv.ui.components.OwnTVAvatar
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The profile's face: an own picture, a chosen face or tile, or the first letter on the accent disc. */
@Composable
internal fun ProfilePortrait(avatarId: Int, name: String, picturePath: String, modifier: Modifier = Modifier) {
    if (picturePath.isBlank() && avatarId == -1) {
        val colors = MonoThemeTokens.colors
        BoxWithConstraints(modifier.background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            if (name.isBlank()) {
                OwnTVIcon(OwnTVIcon.PERSON, colors.onAccent, Modifier.size(side * 0.46f))
            } else {
                val fontSize = with(LocalDensity.current) { (side * 0.4f).toSp() }
                MonoText(
                    text = name.take(1).uppercase(),
                    style = MonoThemeTokens.typography.title.copy(fontSize = fontSize, lineHeight = fontSize),
                    color = colors.onAccent,
                    maxLines = 1,
                )
            }
        }
    } else {
        OwnTVAvatar(avatarId = avatarId, modifier = modifier.clip(CircleShape), imagePath = picturePath)
    }
}
