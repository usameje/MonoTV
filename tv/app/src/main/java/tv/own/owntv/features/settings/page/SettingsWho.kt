package tv.own.owntv.features.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVAvatar
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val AVATAR = 48.dp
private val SWITCH_ICON = 14.dp

/** Whose settings these are, and what the shell does for them. */
@Immutable
internal data class SettingsWho(
    val name: String,
    val avatarId: Int,
    val avatarPath: String,
    val onSwitch: () -> Unit,
    val onPickAvatar: () -> Unit,
    /** The playlist on show and the list to choose another; null when there is only one. */
    val playlist: PlaylistSwitch? = null,
)

@Immutable
internal data class PlaylistSwitch(val label: String, val onOpen: () -> Unit)

/** The profile over the menu; OK goes to the profiles. */
@Composable
internal fun ProfileRow(who: SettingsWho, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) colors.focusFill else colors.background.copy(alpha = 0f))
            .combinedClickable(interactionSource = interaction, indication = null, onClick = who.onSwitch)
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(AVATAR).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
            if (who.avatarId != -1 || who.avatarPath.isNotBlank()) {
                OwnTVAvatar(avatarId = who.avatarId, imagePath = who.avatarPath, modifier = Modifier.fillMaxSize())
            } else {
                MonoText(who.name.take(1).uppercase(), style = type.label, color = colors.onAccent, maxLines = 1)
            }
        }
        Column(Modifier.weight(1f)) {
            MonoText(who.name, style = type.label, color = if (focused) colors.onFocus else colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                OwnTVIcon(OwnTVIcon.SWAP, muted, Modifier.size(SWITCH_ICON))
                MonoText(stringResource(R.string.more_profile_switch), style = type.meta, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
