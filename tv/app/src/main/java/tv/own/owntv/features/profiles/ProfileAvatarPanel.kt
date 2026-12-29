package tv.own.owntv.features.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVAvatars
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.components.MonoCheckMark
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.profile.ProfileFaceIds
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val COLUMNS = 6

/** Room for the grid beside the large preview. */
private val GRID_WIDTH = 620.dp
private val TILE = 72.dp
private val TILE_RING_ROOM = 6.dp
private val TILE_GAP = 16.dp
private val TILE_CHECK = 22.dp
private val TILE_CHECK_RIM = 2.dp

/** The avatar ids in the grid: the letter tile, the old tile when kept, then the 20 faces. */
internal fun avatarChoices(selectedId: Int): List<Int> =
    listOf(-1) +
        (if (selectedId in 0 until OwnTVAvatars.COUNT) listOf(selectedId) else emptyList()) +
        ProfileFaceIds.all

/** Choose a profile's avatar: own picture first, then the letter, any kept old tile and the faces. */
@Composable
internal fun ProfileAvatarPanel(
    selectedId: Int,
    name: String,
    picturePath: String,
    onSelect: (Int) -> Unit,
    onOwnPicture: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.content_avatar_picker_title)
    val choices = remember(selectedId) { avatarChoices(selectedId) }
    val chosenId = selectedId.takeIf { picturePath.isBlank() && it in choices }
    val ownFocus = remember { FocusRequester() }
    val chosenFocus = remember { FocusRequester() }
    // The one with the focus shows large at the end side; on the first row, what the profile has.
    var looking by remember { mutableStateOf<Int?>(null) }
    CompositionLocalProvider(LocalSettledPanel provides true) {
        MonoActionPanel(
            icon = OwnTVIcon.PERSON,
            title = title,
            line = null,
            onDismiss = onDismiss,
            first = if (chosenId != null) chosenFocus else ownFocus,
            settledWidth = GRID_WIDTH,
            aside = { AvatarPreview(looking ?: selectedId, name, picturePath.takeIf { looking == null }.orEmpty()) },
        ) {
            MonoSidePanelItem(
                text = stringResource(R.string.profiles_avatar_own_picture),
                icon = OwnTVIcon.IMAGE,
                checked = picturePath.isNotBlank(),
                opens = true,
                onClick = onOwnPicture,
                modifier = Modifier.focusRequester(ownFocus).onFocusChanged { if (it.isFocused) looking = null },
            )
            AvatarGrid(
                choices = choices,
                chosenId = chosenId,
                name = name,
                title = title,
                ownFocus = ownFocus,
                chosenFocus = chosenFocus,
                onLook = { looking = it },
                onSelect = onSelect,
            )
        }
    }
}

@Composable
private fun AvatarGrid(
    choices: List<Int>,
    chosenId: Int?,
    name: String,
    title: String,
    ownFocus: FocusRequester,
    chosenFocus: FocusRequester,
    onLook: (Int) -> Unit,
    onSelect: (Int) -> Unit,
) {
    val rowInset = if (LocalSettledPanel.current) MonoSidePanelDefaults.SettledRowInset else MonoSidePanelDefaults.TextInset
    // Each cell carries TILE_RING_ROOM around the circle so BringIntoView includes the focus ring; subtract it so col 0 lines up with rows above.
    val gridInset = (rowInset - TILE_RING_ROOM).coerceAtLeast(0.dp)
    Column(
        Modifier.fillMaxWidth().padding(start = gridInset, end = gridInset, top = MonoListRhythm.GroupGap - TILE_RING_ROOM - MonoListRhythm.RowGap, bottom = MonoListRhythm.RowPadding),
        verticalArrangement = Arrangement.spacedBy(TILE_GAP),
    ) {
        choices.chunked(COLUMNS).forEachIndexed { rowIndex, row ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TILE_GAP, Alignment.Start),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.forEachIndexed { column, id ->
                    val number = rowIndex * COLUMNS + column + 1
                    AvatarTile(
                        id = id,
                        name = name,
                        spoken = "$title $number",
                        isChosen = id == chosenId,
                        isFirstTileRow = rowIndex == 0,
                        ownFocus = ownFocus,
                        chosenFocus = chosenFocus,
                        modifier = Modifier.onFocusChanged { if (it.isFocused) onLook(id) },
                        onSelect = onSelect,
                    )
                }
            }
        }
    }
}

@Composable
private fun AvatarTile(
    id: Int,
    name: String,
    spoken: String,
    isChosen: Boolean,
    isFirstTileRow: Boolean,
    ownFocus: FocusRequester,
    chosenFocus: FocusRequester,
    modifier: Modifier,
    onSelect: (Int) -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val panelBg = if (LocalSettledPanel.current) colors.background else colors.popupSurface
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focusModifier = modifier
        .then(if (isChosen) Modifier.focusRequester(chosenFocus) else Modifier)
        .then(if (isFirstTileRow) Modifier.focusProperties { up = ownFocus } else Modifier)
    Box(
        focusModifier
            .zIndex(if (focused) 1f else 0f)
            .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = { onSelect(id) })
            .semantics { selected = isChosen; contentDescription = spoken }
            .padding(TILE_RING_ROOM),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(TILE).monoFocusScale(focused), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .monoFocusBorder(focused, CircleShape, colors.accent)
                    .background(if (id == -1) colors.accent else colors.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                ProfilePortrait(avatarId = id, name = name, picturePath = "", modifier = Modifier.fillMaxSize())
            }
            if (isChosen) {
                // Overlay outside the bordered portrait so the focus ring never cuts into the check.
                MonoCheckMark(
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(TILE_CHECK)
                        .background(panelBg, CircleShape)
                        .padding(TILE_CHECK_RIM),
                )
            }
        }
    }
}

