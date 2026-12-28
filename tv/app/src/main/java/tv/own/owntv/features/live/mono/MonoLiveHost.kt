package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.shell.mono.MonoBarFade
import java.util.Calendar

/** Host bridge passed from `MonoShell` so `MonoLiveScreen` can auto-hide/restore the top `TabBar`. */
internal data class MonoLiveHost(
    val barFade: MonoBarFade,
    val onFocusBar: () -> Unit,
    val isOffline: Boolean,
    val onAddPlaylist: () -> Unit,
    /** The section asked for is the TV guide: a remote shortcut, or the start-up choice. */
    val guideAsked: Boolean,
    val onGuideClosed: () -> Unit,
)

/** Mutable overlay/dialog state owned by `MonoLiveScreen`. */
@Stable
internal class MonoLiveOverlayState {
    var optionsFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity?>?>(null)

    /** The list [optionsFor] was held in, on Home that of its row; null in a search. */
    var optionsList: LiveKey? = null
        private set

    /** [optionsFor] was held on Home. */
    var optionsOnHome = false
        private set

    /** [optionsFor] was held in Recently watched: in Home's row, among the cards or in the guide. */
    val optionsInRecent: Boolean get() = optionsList == LiveKey.History

    /** The move of a channel and into another category. */
    val moves = LiveChannelMoves()
    var futurePromptFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var daySheetFor by mutableStateOf<Pair<ChannelEntity, Long>?>(null)
    var catchupJumpFor by mutableStateOf<ChannelEntity?>(null)
    var scheduleRecordingFor by mutableStateOf<ChannelEntity?>(null)
    var renameFor by mutableStateOf<ChannelEntity?>(null)
    var matchEpgFor by mutableStateOf<ChannelEntity?>(null)
    var offsetEpgFor by mutableStateOf<ChannelEntity?>(null)
    var categoryMenuFor by mutableStateOf<LiveRailItem?>(null)

    /** [categoryMenuFor] was held at its row on Home. */
    var categoryMenuOnHome = false
        private set

    fun openCategoryMenu(item: LiveRailItem, onHome: Boolean = false) {
        categoryMenuOnHome = onHome
        categoryMenuFor = item
    }

    /** The list a category is moved in is on screen. */
    var categoryListShown by mutableStateOf(false)
    var dayPickerOpen by mutableStateOf(false)

    /** The day menu closed with a day: focus goes to it, not back to the pill. */
    var dayPicked = false
    var sortPickerOpen by mutableStateOf(false)
    var searchOpen by mutableStateOf(false)
    var pickerOpen by mutableStateOf(false)

    /** The picker shows the favourites alone. */
    var pickerFavourites by mutableStateOf(false)
        private set

    fun openOptions(channel: ChannelEntity, programme: EpgProgrammeEntity?, list: LiveKey?, onHome: Boolean = false) {
        optionsList = list
        optionsOnHome = onHome
        optionsFor = channel to programme
    }

    /** Chosen in the picker with OK, and opened once the panel is gone. */
    private var picked: LiveRailItem? = null

    fun openPicker(favourites: Boolean = false) { picked = null; pickerFavourites = favourites; pickerOpen = true }

    /** OK in the picker. Back only closes it, and nothing is picked. */
    fun pick(item: LiveRailItem) { picked = item; pickerOpen = false }

    /** The choice, once. */
    fun takePicked(): LiveRailItem? = picked.also { picked = null }

    val hasAnyModal: Boolean
        get() = optionsFor != null || futurePromptFor != null || daySheetFor != null ||
            catchupJumpFor != null || scheduleRecordingFor != null || renameFor != null ||
            matchEpgFor != null || offsetEpgFor != null || categoryMenuFor != null ||
            dayPickerOpen || sortPickerOpen || searchOpen || pickerOpen || categoryListShown || moves.open
}

/** Midnight timestamp in local timezone for `today + dayOffset`. */
internal fun monoDayStartMs(nowMs: Long, dayOffset: Int): Long = Calendar.getInstance().apply {
    timeInMillis = nowMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, dayOffset)
}.timeInMillis
