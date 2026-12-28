package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.core.categorylock.onProfileSwitch
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.CustomCategoryDao
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.live.LiveHomeRows
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.livePagingSource
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SettingsRepository.LiveView
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.vod.mono.monoPickerItems

/** Which view the page shows: the one asked for while this visit lasts, else the one the profile chose last. */
@Stable
internal class LiveViewChoice {
    /** The profile's own; null until it was read. */
    private var saved by mutableStateOf<LiveView?>(null)
    private var asked by mutableStateOf<LiveView?>(null)

    /** Which view it is to be is known. */
    val ready: Boolean get() = (asked ?: saved) != null
    val guide: Boolean get() = (asked ?: saved) == LiveView.GUIDE

    fun read(view: LiveView) { saved = view }

    /** The page is opened, not come back to: with [guideAsked] on the guide, else on the profile's view. */
    fun opened(guideAsked: Boolean) { asked = LiveView.GUIDE.takeIf { guideAsked } }

    /** Someone asked for [view], for this visit alone. */
    fun ask(view: LiveView) { asked = view }

    /** The guide is no longer asked for. */
    fun guideGone() { if (asked == LiveView.GUIDE) asked = null }

    /** The user chose [view] with the pill. */
    fun chosen(view: LiveView) {
        saved = view
        asked = view
    }
}

/** Chosen in the tabs Live is on Home, wherever it was left and whatever was asked for then. */
internal fun openedFromTabs(view: LiveViewChoice, places: LivePlaces) {
    view.opened(guideAsked = false)
    places.toHome()
}

/** What the Live page remembers while it is off screen: behind the player, and while another tab is open. */
internal class LivePageViewModel(
    private val settings: SettingsRepository,
    rows: LiveRowDao,
    channelDao: ChannelDao,
    customCategoryDao: CustomCategoryDao,
) : ViewModel() {
    val memory = LiveFocusMemory()
    val view = LiveViewChoice()
    val equalNames = LiveEqualNames(rows)
    val places = LivePlaces()
    val scope = LiveListScope()
    val home = LiveHome(
        LiveHomeRows(rows) { ask ->
            livePagingSource(
                ask.key, ask.profileId, ask.sourceIds, ask.query, ask.sort, channelDao, customCategoryDao,
                contextKey = { ask.contextKey }, hasManualOrder = { ask.manualOrder },
            )
        },
    )

    val search = LiveSearch(rows, viewModelScope, startAt = { memory.at(LIVE_SEARCH)?.index ?: 0 })

    /** It is known what the page shows. */
    val ready: Boolean get() = view.ready && places.now != null

    /** How often Live was pressed while the page was on show: the page itself has to leave what it shows. */
    var homeAsked by mutableIntStateOf(0)
        private set

    /** Live was chosen in the tabs: it opens on Home. The saved view still decides how the lists open. */
    fun openHome(onShow: Boolean) {
        if (onShow) {
            homeAsked++
            return
        }
        openedFromTabs(view, places)
        scope.forget()
        search.end()
    }

    fun choose(view: LiveView) {
        this.view.chosen(view)
        viewModelScope.launch { settings.setLivePageView(view) }
    }

    init {
        viewModelScope.launch { settings.livePageView.collect(view::read) }
        viewModelScope.onProfileSwitch(settings.activeProfileId) {
            memory.clear()
            view.opened(guideAsked = false)
            home.clear()
            search.end()
            scope.forget()
            places.forget()
            viewModelScope.launch { start() }
        }
        viewModelScope.launch { start() }
    }

    private suspend fun start() {
        settings.activeProfileId.first { it >= 0 }
        places.start(guideSaved = settings.livePageView.first() == LiveView.GUIDE)
    }
}

/** Whether the category list shows the favourites alone: Favourites was opened, and what was chosen in it since. */
@Stable
internal class LiveListScope {
    /** Null while nothing in Live said so: then the list on show does. */
    private var asked by mutableStateOf<Boolean?>(null)

    fun favourites(shown: LiveKey): Boolean = asked ?: (shown == LiveKey.Favorites)

    fun set(favourites: Boolean) { asked = favourites }

    fun forget() { asked = null }
}

/** What the category list shows: every category, or with [favourites] the favourite channels and the favourite categories. */
internal fun liveListItems(items: List<LiveRailItem>, favourites: Boolean): List<LiveRailItem> =
    if (favourites) items.filter { it.key == LiveKey.Favorites || it.favourite } else monoPickerItems(liveListOrder(items))

/** The category list's order: Catch-up comes after All channels, then the user's categories. */
internal fun liveListOrder(items: List<LiveRailItem>): List<LiveRailItem> {
    val catchup = items.firstOrNull { it.key == LiveKey.Catchup } ?: return items
    val rest = items - catchup
    val at = rest.indexOfFirst { it.key == LiveKey.All } + 1
    // Without All channels it stays where it was, before the first category.
    val place = if (at > 0) at else items.indexOf(catchup)
    return rest.take(place) + catchup + rest.drop(place)
}
