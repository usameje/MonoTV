package tv.own.owntv.features.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.features.settings.mono.MonoTag
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVAvatar
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The "Who's watching?" launch gate. Shown when more than one profile exists. Picking a
 * profile makes it active (and prompts for a PIN if it's locked); [onEnter] records the selected
 * profile id and proceeds into the shell.
 */
@Composable
fun ProfileGate(onEnter: (Long) -> Unit, onAddProfile: () -> Unit, modifier: Modifier = Modifier) {
    val vm: ProfilesViewModel = koinViewModel()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var pinFor by remember { mutableStateOf<ProfileEntity?>(null) }
    var pinError by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(profiles.isNotEmpty()) {
        if (profiles.isNotEmpty()) runCatching { firstFocus.requestFocus() }
    }

    fun choose(p: ProfileEntity) {
        if (p.pinHash != null) {
            pinError = false
            pinFor = p
        } else {
            vm.switchTo(p) { onEnter(p.id) }
        }
    }

    MonoShellTheme {
        val colors = MonoThemeTokens.colors
        val spacing = MonoThemeTokens.spacing
        Box(modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MonoText(
                    text = stringResource(R.string.profiles_gate_title),
                    style = MonoThemeTokens.typography.display,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(spacing.xxl))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xl),
                    contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
                    modifier = Modifier.focusGroup(),
                ) {
                    items(profiles, key = { it.id }, contentType = { "profile_tile" }) { p ->
                        ProfileTile(
                            profile = p,
                            modifier = if (p.id == profiles.first().id) Modifier.focusRequester(firstFocus) else Modifier,
                            onClick = { choose(p) },
                        )
                    }
                    item(key = "add_profile", contentType = "add_profile") {
                        AddTile(onClick = onAddProfile)
                    }
                }
            }
        }
    }

    pinFor?.let { p ->
        PinDialog(
            title = if (pinError) stringResource(R.string.profiles_wrong_pin) else stringResource(R.string.profiles_enter_pin, p.name),
            onSubmit = { pin ->
                if (vm.verifyPin(p, pin)) vm.switchTo(p) { onEnter(p.id) } else pinError = true
            },
            onDismiss = { pinFor = null },
        )
    }
}

@Composable
private fun ProfileTile(profile: ProfileEntity, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.sheet
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .width(128.dp)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(120.dp)
                .monoFocusScale(focused)
                .monoFocusBorder(focused, shape, colors.accent)
                .background(colors.surface, shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                OwnTVAvatar(avatarId = profile.avatarId, imagePath = profile.avatarPath.orEmpty(), modifier = Modifier.size(84.dp))
                if (profile.pinHash != null) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                        OwnTVIcon(OwnTVIcon.LOCK, tint = colors.onBackground, modifier = Modifier.size(13.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(spacing.sm))
        MonoText(
            text = profile.name,
            style = MonoThemeTokens.typography.heading,
            color = if (focused) colors.accent else colors.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (profile.isKids) {
            Spacer(Modifier.height(spacing.xs))
            MonoTag(stringResource(R.string.profiles_kids_badge), accentTint = true)
        }
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.sheet
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        Modifier
            .zIndex(if (focused) 1f else 0f)
            .width(128.dp)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(120.dp)
                .monoFocusScale(focused)
                .monoFocusBorder(focused, shape, colors.accent)
                .background(colors.surface, shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                OwnTVIcon(OwnTVIcon.ADD, tint = if (focused) colors.onBackground else colors.onSurfaceMuted, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(spacing.sm))
        MonoText(
            text = stringResource(R.string.profiles_add),
            style = MonoThemeTokens.typography.heading,
            color = if (focused) colors.onBackground else colors.onSurfaceMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
