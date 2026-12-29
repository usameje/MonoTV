package tv.own.owntv.features.profiles

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import tv.own.owntv.ui.components.ProfilePortrait as SharedProfilePortrait

/** The profile's face: an own picture, a chosen face or tile, or the first letter on the accent disc. */
@Composable
internal fun ProfilePortrait(avatarId: Int, name: String, picturePath: String, modifier: Modifier = Modifier) =
    SharedProfilePortrait(avatarId = avatarId, name = name, picturePath = picturePath, modifier = modifier)
