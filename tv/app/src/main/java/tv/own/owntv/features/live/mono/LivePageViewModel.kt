package tv.own.owntv.features.live.mono

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import tv.own.owntv.core.categorylock.onProfileSwitch
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveRailItem

/** Where the timetable opens: the row of [spot] (null: the first), at [timeMs] (null: now). */
internal data class GuideOpening(val spot: LiveSpot?, val timeMs: Long?)

/** What the Live page remembers while it is off screen: behind the player, and while another tab is open. */
internal class LivePageViewModel(settings: SettingsRepository) : ViewModel() {
    val memory = LiveFocusMemory()

    /** The timetable covers the cards. */
    var guideOpen by mutableStateOf(false)

    /** The timetable was asked for and has not taken focus yet; coming back to it later takes none. */
    var guideOpening by mutableStateOf<GuideOpening?>(null)

    fun openGuide(spot: LiveSpot?, timeMs: Long? = null) {
        guideOpening = GuideOpening(spot, timeMs)
        guideOpen = true
    }

    /** The timetable closes; the cards of [key] go on at its channel. */
    fun leaveGuide(key: LiveKey, grid: MonoGridFocus) {
        grid.channel?.let { memory.note(key, it.id, grid.row) }
        guideOpen = false
        guideOpening = null
    }

    init {
        viewModelScope.onProfileSwitch(settings.activeProfileId) {
            memory.clear()
            guideOpen = false
            guideOpening = null
        }
    }
}

/** The category list's order: Catch-up comes after All channels, then the user's categories. */
internal fun liveListOrder(items: List<LiveRailItem>): List<LiveRailItem> {
    val catchup = items.firstOrNull { it.key == LiveKey.Catchup } ?: return items
    val rest = items - catchup
    val at = rest.indexOfFirst { it.key == LiveKey.All } + 1
    // Without All channels it stays where it was, before the first category.
    val place = if (at > 0) at else items.indexOf(catchup)
    return rest.take(place) + catchup + rest.drop(place)
}
