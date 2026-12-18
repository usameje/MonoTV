package tv.own.owntv.features.settings.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Hold-OK context menu for pinning/unpinning/reordering a Settings row in Quick. */
@Composable
internal fun MonoSettingsRowMenu(
    title: String,
    pinned: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPinToggle: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler { onDismiss() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        MonoShellTheme {
            val colors = MonoThemeTokens.colors
            val spacing = MonoThemeTokens.spacing
            Box(
                Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .width(320.dp)
                        .background(colors.popupSurface, MonoThemeTokens.shapes.sheet)
                        .border(1.dp, colors.popupBorder, MonoThemeTokens.shapes.sheet)
                        .trapAllFocusExit()
                        .focusGroup()
                        .padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    MonoText(
                        text = title,
                        style = MonoThemeTokens.typography.title,
                        color = colors.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = spacing.sm),
                    )
                    MonoRowMenuItem(
                        text = stringResource(if (pinned) R.string.settings_row_menu_unpin else R.string.settings_row_menu_pin),
                        icon = OwnTVIcon.SPARKLE,
                        modifier = Modifier.focusRequester(first),
                        onClick = { onPinToggle(); onDismiss() },
                    )
                    if (canMoveUp) {
                        MonoRowMenuItem(
                            text = stringResource(R.string.settings_row_menu_move_up),
                            icon = OwnTVIcon.CHEVRON_UP,
                            onClick = { onMoveUp(); onDismiss() },
                        )
                    }
                    if (canMoveDown) {
                        MonoRowMenuItem(
                            text = stringResource(R.string.settings_row_menu_move_down),
                            icon = OwnTVIcon.CHEVRON_DOWN,
                            onClick = { onMoveDown(); onDismiss() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonoRowMenuItem(
    text: String,
    icon: OwnTVIcon,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.onFocus else colors.onBackground
    val iconColor = if (focused) colors.onFocus else colors.accent
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, iconColor, Modifier.size(18.dp))
        MonoText(text, style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
