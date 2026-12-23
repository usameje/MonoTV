package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.live.LiveKey

/** What the Live page shows under its pills: the chosen list in one of the two views, the rows of Home, or what a search found. */
internal enum class LivePlace { LIST, HOME, SEARCH }

/** The list a channel is held in at [place]: the [chosen] one, or the one of Home's row; none in a search. */
internal fun heldIn(place: LivePlace, chosen: LiveKey, homeRow: LiveKey?): LiveKey? = when (place) {
    LivePlace.LIST -> chosen
    LivePlace.HOME -> homeRow
    LivePlace.SEARCH -> null
}

/** Which [LivePlace] the page is at. It outlives the page, so the player and another tab come back to it. */
@Stable
internal class LivePlaces {
    /** Null until it is known where Live opens after the app's start. */
    var now by mutableStateOf<LivePlace?>(null)
        private set

    /** Where a search was started, and where its end leads back to. */
    private var before = LivePlace.LIST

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

    /** To what a search found. A new search out of the results still goes back to where the first one was started. */
    fun toSearch() {
        now?.takeIf { it != LivePlace.SEARCH }?.let { before = it }
        go(LivePlace.SEARCH)
    }

    /** The search is over: back to the list or Home. */
    fun endSearch() { if (now == LivePlace.SEARCH) go(before) }

    /** Another profile starts over. */
    fun forget() = go(null)

    private fun go(place: LivePlace?) {
        now = place
        told.value = place
    }
}
