package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.SealedCategoryAction
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.CatchupJumpDialog
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.ScheduleRecordingDialog
import tv.own.owntv.features.shell.components.CategoryContextMenu
import tv.own.owntv.features.vod.mono.MonoVodCategoryPicker
import tv.own.owntv.features.vod.mono.canBeManaged
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.mono.FocusedBounds
import tv.own.owntv.ui.components.mono.MonoToast
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.features.live.LocalChannelNames

/** The menus and dialogs of the Live page, for the cards and the guide alike. */
@Composable
internal fun MonoLiveOverlaysHost(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    nowMs: Long,
    favoriteIds: Set<Long>,
    sortMode: SettingsRepository.SortMode,
    hasMultiplePlaylists: Boolean,
    onOpenPlaylistPicker: () -> Unit,
    onWatchChannel: (ChannelEntity) -> Unit,
    onWatchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    onOpenFullscreen: () -> Unit,
    onJumpTime: (Long) -> Unit,
    onPinClosed: (opened: Boolean) -> Unit,
    onAddToMultiview: (ChannelEntity) -> Unit,
    /** Over the timetable, not over the cards. */
    inGuide: Boolean,
) {
    val move by liveVm.moveState.collectAsStateWithLifecycle()
    overlay.optionsFor?.takeIf { move == null }?.let { (ch, prog) ->
        MonoLiveOptionsMenu(
            liveVm = liveVm,
            epgVm = epgVm,
            channel = ch,
            programme = prog,
            nowMs = nowMs,
            isFavorite = ch.id in favoriteIds,
            hasMultiplePlaylists = hasMultiplePlaylists,
            inGuide = inGuide,
            inRecent = overlay.optionsInRecent,
            list = overlay.optionsList,
            calls = LiveOptionsCalls(
                onWatchChannel = { onWatchChannel(ch) },
                onWatchFromStart = { p -> onWatchCatchup(ch, p) },
                onOpenDaySheet = { overlay.daySheetFor = ch to (prog?.startMs ?: nowMs) },
                onOpenCatchupJump = { overlay.catchupJumpFor = ch },
                onOpenScheduleRecording = { overlay.scheduleRecordingFor = ch },
                onOpenDayPicker = { overlay.dayPickerOpen = true },
                onOpenMatchEpg = { overlay.matchEpgFor = ch },
                onOpenOffsetEpg = { overlay.offsetEpgFor = ch },
                onOpenRename = { overlay.renameFor = ch },
                onOpenPlaylistPicker = onOpenPlaylistPicker,
                onAddToMultiview = { onAddToMultiview(ch) },
                onMove = { overlay.optionsList?.let { overlay.moves.start(liveVm, ch, it) } },
                onMoveToCategory = { overlay.optionsList?.let { overlay.moves.toCategory = HeldChannel(ch, it) } },
                onDismiss = { overlay.optionsFor = null },
            ),
        )
    }
    overlay.futurePromptFor?.let { (ch, prog) ->
        MonoFutureProgrammeMenu(
            epgVm = epgVm,
            channel = ch,
            programme = prog,
            nowMs = nowMs,
            onWatchLive = { onWatchChannel(ch) },
            onOpenDetails = { overlay.daySheetFor = ch to prog.startMs },
            onDismiss = { overlay.futurePromptFor = null },
        )
    }
    overlay.daySheetFor?.let { (ch, dayMs) ->
        MonoProgrammeDaySheet(
            epgVm = epgVm,
            channel = ch,
            initialDayMs = dayMs,
            nowMs = nowMs,
            onWatchChannel = { onWatchChannel(ch) },
            onWatchFromStart = { p -> onWatchCatchup(ch, p) },
            onDismiss = { overlay.daySheetFor = null },
        )
    }
    MonoLiveSecondaryDialogs(liveVm, epgVm, lockVm, overlay, nowMs, sortMode, onOpenFullscreen, onJumpTime, onPinClosed)
}

@Composable
private fun MonoLiveSecondaryDialogs(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    nowMs: Long,
    sortMode: SettingsRepository.SortMode,
    onOpenFullscreen: () -> Unit,
    onJumpTime: (Long) -> Unit,
    onPinClosed: (opened: Boolean) -> Unit,
) {
    if (overlay.dayPickerOpen) {
        MonoLiveDayMenu(nowMs, { onJumpTime(System.currentTimeMillis()) }, onJumpTime) { overlay.dayPickerOpen = false }
    }
    if (overlay.sortPickerOpen) {
        MonoLiveSortMenu(sortMode, liveVm::toggleSort) { overlay.sortPickerOpen = false }
    }
    overlay.catchupJumpFor?.let { ch ->
        CatchupJumpDialog(
            title = LocalChannelNames.current.of(ch).name,
            offsetsSec = liveVm.catchupJumpOptions(ch),
            windowSec = liveVm.catchupWindowOf(ch),
            onPick = { offset -> overlay.catchupJumpFor = null; liveVm.playCatchupAt(ch, offset, onOpenFullscreen) },
            onDismiss = { overlay.catchupJumpFor = null },
        )
    }
    overlay.scheduleRecordingFor?.let { ch ->
        ScheduleRecordingDialog(
            channelName = LocalChannelNames.current.of(ch).name,
            clashesFor = { s, e -> liveVm.recordingClashes(ch, s, e) },
            onSchedule = { s, e -> liveVm.scheduleRecording(ch, s, e) {}; overlay.scheduleRecordingFor = null },
            onDismiss = { overlay.scheduleRecordingFor = null },
        )
    }
    overlay.renameFor?.let { ch ->
        TextInputDialog(
            title = stringResource(R.string.content_rename_channel),
            initial = ch.name,
            hint = stringResource(R.string.content_rename_hint),
            onConfirm = { newName -> liveVm.renameChannel(ch, newName.trim().ifBlank { null }); overlay.renameFor = null },
            onDismiss = { overlay.renameFor = null },
        )
    }
    overlay.matchEpgFor?.let { ch ->
        MonoEpgMatchDialog(
            channelName = LocalChannelNames.current.of(ch).name,
            currentMatch = epgVm.currentEpgMatch(ch),
            loadChannels = { q -> epgVm.availableEpgChannels(ch.name, q) },
            onPick = { id -> epgVm.setEpgMatch(ch, id); liveVm.setEpgMatch(ch, id); overlay.matchEpgFor = null },
            onClear = { epgVm.setEpgMatch(ch, null); liveVm.setEpgMatch(ch, null); overlay.matchEpgFor = null },
            onDismiss = { overlay.matchEpgFor = null },
        )
    }
    overlay.offsetEpgFor?.let { ch ->
        MonoEpgOffsetDialog(
            channelName = LocalChannelNames.current.of(ch).name,
            currentMinutes = epgVm.currentEpgShift(ch),
            globalMinutes = epgVm.globalEpgShift(),
            onSet = { mins -> epgVm.setEpgShift(ch, mins); liveVm.setEpgShift(ch, mins) },
            onDismiss = { overlay.offsetEpgFor = null },
        )
    }
    overlay.categoryMenuFor?.let { item ->
        val label = monoCategoryLabel(item)
        CategoryContextMenu(
            categoryName = label.name.westernDigits(),
            badge = label.detail,
            canHide = item.canBeManaged,
            canMove = false,
            onHide = {
                SealedCategoryAction.HIDE.guarded(item.sealed, askPin = { lockVm.open(MediaType.LIVE, item.key, it) }) {
                    liveVm.hideCategory(item.key)
                }
                overlay.categoryMenuFor = null
            },
            onMove = { overlay.categoryMenuFor = null },
            onDismiss = { overlay.categoryMenuFor = null },
            // A built-in list is in the menu for its order alone.
            locked = item.locked.takeIf { item.canBeManaged },
            onToggleLock = { lockVm.toggleLock(MediaType.LIVE, item.key); overlay.categoryMenuFor = null },
            sortValue = stringResource(
                if (sortMode == SettingsRepository.SortMode.ALPHA) R.string.content_epg_sort_alpha else R.string.content_epg_sort_provider,
            ),
            onSort = { overlay.categoryMenuFor = null; overlay.sortPickerOpen = true },
        )
    }
    // Hide is the only action this menu has that asks for the PIN first.
    CategoryLockPrompts(
        MediaType.LIVE,
        nameOf = { key -> liveVm.railItems.value.firstOrNull { it.key == key }?.label?.let(::monoCategoryText) },
        onAction = { key, action -> action.run(key, liveVm::hideCategory, {}, {}) },
    ) { key, opened ->
        if (key == liveVm.selectedKey.value) onPinClosed(opened)
    }
}

/** The picker behind the category pill: the page stays as it is until OK. */
@Composable
private fun LiveCategoryPicker(state: LivePageState) {
    val overlay = state.overlay
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    MonoVodCategoryPicker(
        entries = rememberCategoryEntries(state),
        selectedKey = selectedKey,
        onSelect = overlay::pick,
        onLongPress = state::categoryMenu,
        onDismiss = { overlay.pickerOpen = false },
        menuOpen = overlay.categoryMenuFor != null || overlay.sortPickerOpen,
        hasMenu = { it.hasLiveMenu },
    )
}

/** The menus over both views. What needs the timetable opens it. */
@Composable
internal fun LivePageOverlays(state: LivePageState, host: MonoLiveHost, calls: LivePageCalls, focused: FocusedBounds) {
    val toast = rememberInAppToast()
    LiveChannelMoveOverlays(state)
    // Before the category menu, which opens over it.
    if (state.overlay.pickerOpen && !state.guide) LiveCategoryPicker(state)
    if (state.overlay.searchOpen) {
        MonoLiveSearchDialog(state.page.search.query.takeIf { state.atSearch }.orEmpty(), state::search) { state.overlay.searchOpen = false }
    }
    val favorites by state.liveVm.favoriteIds.collectAsStateWithLifecycle()
    val sortMode by state.liveVm.sortMode.collectAsStateWithLifecycle()
    MonoLiveOverlaysHost(
        state.liveVm, state.epgVm, state.lockVm, state.overlay, System.currentTimeMillis(), favorites, sortMode,
        host.hasMultiplePlaylists, host.onOpenPlaylistPicker,
        onWatchChannel = state::watch,
        onWatchCatchup = { channel, programme ->
            state.epgVm.noteChannelTuned(channel)
            calls.onPlayCatchup(channel, programme)
        },
        onOpenFullscreen = calls.onOpenFullscreen,
        onJumpTime = state::openGuide,
        onPinClosed = state::pinClosed,
        onAddToMultiview = rememberMultiviewAdd(state.liveVm, toast),
        inGuide = state.guide,
    )
    MonoToast(toast, avoid = focused)
}
