package tv.own.owntv.features.profiles.gate

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.features.settings.mono.MonoTag
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ProfilePortrait
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private val PENCIL = 44.dp
private val PENCIL_GAP = 12.dp
private val PORTRAIT = 88.dp
private val RING_ROOM = 6.dp

/** The way out of a start screen item. Said as left and right: the app's direction may not be the system's. */
internal fun FocusProperties.sides(rtl: Boolean, start: FocusRequester, end: FocusRequester) {
    left = if (rtl) end else start
    right = if (rtl) start else end
}

/** At rest the portrait is 64 of its 88 dp. */
private const val REST_SCALE = 64f / 88f
private val SLOT = PORTRAIT + RING_ROOM * 2
private val NAME_GAP = 16.dp
private const val GROW_MS = 150

/** Where every name begins, whatever has the focus. */
internal val GATE_NAME_START = PENCIL + PENCIL_GAP + SLOT + NAME_GAP
internal val GATE_NAME_WIDTH = 280.dp

/**
 * One profile: its portrait, larger and ringed in focus, the name beside it, and on the outer side a pencil
 * that is there only while this row has the focus. Its room is always kept, so nothing moves.
 */
@Composable
internal fun GateProfileRow(
    profile: ProfileEntity,
    actions: GateActions,
    onFocused: () -> Unit,
    toEnd: FocusRequester?,
    bodyModifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val bodyFocus = remember { FocusRequester() }
    val pencilFocus = remember { FocusRequester() }
    val body = remember { MutableInteractionSource() }
    val pencil = remember { MutableInteractionSource() }
    val focused by body.collectIsFocusedAsState()
    val pencilFocused by pencil.collectIsFocusedAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        GatePencil(
            shown = focused || pencilFocused,
            focused = pencilFocused,
            interaction = pencil,
            toBody = bodyFocus,
            onClick = { actions.onEdit(profile) },
            modifier = Modifier.focusRequester(pencilFocus).testTag("gate_pencil_${profile.id}"),
        )
        Spacer(Modifier.width(PENCIL_GAP))
        Row(
            bodyModifier
                .focusRequester(bodyFocus)
                .onFocusChanged { if (it.isFocused) onFocused() }
                .focusProperties {
                    sides(rtl, start = pencilFocus, end = toEnd ?: FocusRequester.Cancel)
                }
                .clickable(interactionSource = body, indication = null) { actions.onOpen(profile) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GatePortraitSlot(focused) {
                ProfilePortrait(
                    avatarId = profile.avatarId,
                    name = profile.name,
                    picturePath = profile.avatarPath.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(NAME_GAP))
            Column(Modifier.width(GATE_NAME_WIDTH)) {
                GateName(profile.name, bright = focused || pencilFocused, Modifier.testTag("gate_name_${profile.id}"))
                GateMarks(kids = profile.isKids, locked = profile.pinHash != null)
            }
        }
    }
}

/** "New": a round plus where the portraits are. */
@Composable
internal fun GateNewRow(onClick: () -> Unit, onFocus: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .padding(start = PENCIL + PENCIL_GAP)
            .then(modifier)
            .onFocusChanged { onFocus(it.isFocused) }
            .focusProperties { sides(rtl, start = FocusRequester.Cancel, end = FocusRequester.Cancel) }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GatePortraitSlot(focused) {
            Box(Modifier.fillMaxSize().background(colors.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                OwnTVIcon(OwnTVIcon.ADD, tint = colors.onBackground, modifier = Modifier.size(36.dp))
            }
        }
        Spacer(Modifier.width(NAME_GAP))
        GateName(stringResource(R.string.profiles_gate_new), bright = focused, Modifier.width(GATE_NAME_WIDTH))
    }
}

/** The room of a focused portrait with its ring; at rest the picture is smaller in the middle of it. */
@Composable
private fun GatePortraitSlot(focused: Boolean, picture: @Composable () -> Unit) {
    val scale by animateFloatAsState(if (focused) 1f else REST_SCALE, ownTvTween(GROW_MS))
    val ring = if (focused) Modifier.border(3.dp, MonoThemeTokens.colors.focusFill, CircleShape) else Modifier
    Box(Modifier.size(SLOT).then(ring), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(PORTRAIT).graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        ) { picture() }
    }
}

@Composable
private fun GateName(name: String, bright: Boolean, modifier: Modifier = Modifier) {
    val heading = MonoThemeTokens.typography.heading
    MonoText(
        text = name,
        style = if (bright) heading.copy(fontWeight = FontWeight.Bold) else heading,
        color = MonoThemeTokens.colors.onBackground.copy(alpha = if (bright) 1f else 0.85f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun GateMarks(kids: Boolean, locked: Boolean) {
    if (!kids && !locked) return
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Spacer(Modifier.height(spacing.xs))
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        if (kids) MonoTag(stringResource(R.string.profiles_kids_tag))
        if (locked) {
            val label = stringResource(R.string.profiles_locked_tag)
            OwnTVIcon(OwnTVIcon.LOCK, tint = colors.onBackground.copy(alpha = 0.85f), modifier = Modifier.size(18.dp).semantics { contentDescription = label })
        }
    }
}

@Composable
private fun GatePencil(
    shown: Boolean,
    focused: Boolean,
    interaction: MutableInteractionSource,
    toBody: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MonoThemeTokens.colors
    val label = stringResource(R.string.common_edit)
    Box(
        Modifier
            // From the pencil, Up and Down go where they go from its profile.
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && (it.key == Key.DirectionUp || it.key == Key.DirectionDown)) toBody.requestFocus()
                false
            }
            .then(modifier)
            .focusProperties {
                canFocus = shown
                sides(rtl, start = FocusRequester.Cancel, end = toBody)
            }
            .size(PENCIL)
            .alpha(if (shown) 1f else 0f)
            .clip(CircleShape)
            .background(if (focused) colors.focusFill else colors.buttonFill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(OwnTVIcon.PENCIL, tint = if (focused) colors.onFocus else colors.onBackground, modifier = Modifier.size(20.dp))
    }
}
