package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the Live page shows under its pills: the chosen list in one of the two views, or the rows of Home. */
internal enum class LivePlace { LIST, HOME }

/** Which [LivePlace] the page is at. It outlives the page, so the player and another tab come back to it. */
@Stable
internal class LivePlaces {
    /** Null until it is known where Live opens after the app's start. */
    var now by mutableStateOf<LivePlace?>(null)
        private set

    /** [now] for what listens outside of drawing. */
    private val told = MutableStateFlow<LivePlace?>(null)
    val changes: StateFlow<LivePlace?> get() = told

    /** The first visit after the app's start opens Home; with the guide as the saved view, or a list to remember, the list. */
    fun start(guideSaved: Boolean, rememberList: Boolean) {
        if (now == null) go(if (guideSaved || rememberList) LivePlace.LIST else LivePlace.HOME)
    }

    /**
     * The page is drawn anew. The guide or a channel someone [asked] for is in the list, and so is a channel the
     * app opened by itself: the page is come [back] to and was never there.
     */
    fun opened(asked: Boolean, back: Boolean) {
        if (asked || (back && now == null)) toList()
    }

    fun toList() = go(LivePlace.LIST)

    fun toHome() = go(LivePlace.HOME)

    /** Another profile starts over. */
    fun forget() = go(null)

    private fun go(place: LivePlace?) {
        now = place
        told.value = place
    }
}
