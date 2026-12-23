package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.shared.format.westernDigits

/** A channel and the list it was held in. */
internal class HeldChannel(val channel: ChannelEntity, val list: LiveKey)

/** Which window of a move is open. */
@Stable
internal class LiveChannelMoves {
    /** In the list, by [LiveViewModel.moveState]. */
    var held: HeldChannel? = null
        private set

    /** The move list is on screen. */
    var listShown by mutableStateOf(false)

    /** A finished move is being stored: focus waits for it. */
    var saving by mutableStateOf(false)

    /** Into another category. */
    var toCategory by mutableStateOf<HeldChannel?>(null)
    var newCategory by mutableStateOf(false)

    val open: Boolean get() = listShown || saving || toCategory != null

    fun start(liveVm: LiveViewModel, channel: ChannelEntity, list: LiveKey) {
        held = HeldChannel(channel, list)
        liveVm.enterMoveMode(channel, list)
    }
}

/** The move list and the way into another category, in the windows Movies and Series use. */
@Composable
internal fun LiveChannelMoveOverlays(state: LivePageState) {
    val moves = state.overlay.moves
    val move by state.liveVm.moveState.collectAsStateWithLifecycle()
    SideEffect { moves.listShown = move != null }
    // The panel is not drawn from the moment the list is; now it is closed too.
    LaunchedEffect(move != null) { if (move != null) state.overlay.optionsFor = null }
    val scope = rememberCoroutineScope()
    val names = LocalChannelNames.current
    move?.let { shown ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_reorder_channel),
            itemNames = remember(shown.items, names) { shown.items.map { names.of(it).name } },
            activeIndex = shown.activeIndex,
            onMove = state.liveVm::move,
            onCommit = {
                val held = moves.held
                val place = shown.items.indexOfFirst { it.id == held?.channel?.id }
                moves.saving = true
                scope.launch {
                    try {
                        state.liveVm.commitMove().join()
                        if (held != null && place >= 0) state.channelMoved(held.list, held.channel.id, place)
                    } finally {
                        moves.saving = false
                    }
                }
            },
            onCancel = state.liveVm::cancelMove,
        )
    }
    moves.toCategory?.let { MoveToCategoryWindows(state, it) }
}

@Composable
private fun MoveToCategoryWindows(state: LivePageState, held: HeldChannel) {
    val liveVm = state.liveVm
    val moves = state.overlay.moves
    val targets by liveVm.moveTargets.collectAsStateWithLifecycle()
    val items by liveVm.railItems.collectAsStateWithLifecycle()
    if (moves.newCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { liveVm.createCustomCategory(it); moves.newCategory = false },
            onDismiss = { moves.newCategory = false },
        )
        return
    }
    val origin = when (val list = held.list) {
        is LiveKey.Folder -> liveVm.folderKey(list.id)
        is LiveKey.Custom -> list.id
        else -> ContentOrderEntity.FAV_CONTEXT
    }
    // The category went away with a sync.
    if (origin == null) return SideEffect { moves.toCategory = null }
    MoveToCategoryDialog(
        moveTargets = targets.filterNot { it.id == origin },
        originName = items.firstOrNull { it.key == held.list }?.let { monoCategoryText(monoCategoryLabel(it)) }
            ?: stringResource(R.string.settings_customize_this_category),
        onNewCategory = { moves.newCategory = true },
        onMove = { target, keepInOrigin ->
            liveVm.moveToCategory(CustomizeKeys.channel(held.channel), held.channel.id, origin, target, keepInOrigin)
            moves.toCategory = null
        },
        onDismiss = { moves.toCategory = null },
    )
}

/** What "Add to Multiview" came to. */
internal enum class MultiviewAdd { ADDED, ALREADY, FULL }

/** Adding [channelId] to those [kept] before, in a grid of [tiles]. */
internal fun multiviewAdd(kept: List<Long>, channelId: Long, tiles: Int): MultiviewAdd = when {
    channelId in kept -> MultiviewAdd.ALREADY
    kept.size >= tiles -> MultiviewAdd.FULL
    else -> MultiviewAdd.ADDED
}

/** "Add to Multiview", with as many tiles as the settings say; [toast] tells what came of it. */
@Composable
internal fun rememberMultiviewAdd(liveVm: LiveViewModel, toast: InAppToastState): (ChannelEntity) -> Unit {
    val settings: SettingsRepository = koinInject()
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    return { channel ->
        scope.launch {
            val tiles = settings.multiviewTiles.first()
            val before = liveVm.multiviewSelection.value.map { it.id }
            liveVm.addToMultiview(channel, tiles) { kept ->
                val result = multiviewAdd(before, channel.id, tiles)
                val text = when (result) {
                    MultiviewAdd.ADDED -> resources.getString(R.string.multiview_added, kept, tiles)
                    MultiviewAdd.ALREADY -> resources.getString(R.string.multiview_already_added)
                    MultiviewAdd.FULL -> resources.getString(R.string.multiview_full, tiles, tiles)
                }
                toast.show(text.westernDigits(), kind = if (result == MultiviewAdd.ADDED) ToastKind.SUCCESS else ToastKind.INFO)
            }
        }
    }
}
