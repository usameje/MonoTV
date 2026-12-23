package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import tv.own.owntv.core.categorylock.onProfileSwitch
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.GuideReader
import tv.own.owntv.core.live.LiveGuideGrouping
import tv.own.owntv.core.live.LiveGuideGroups
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.LiveListAsk
import tv.own.owntv.core.live.renamed
import tv.own.owntv.core.live.rows
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.AutoRefresh

/** The timetable's list: the channels of [ask] by whether they have a guide or can still get one. */
@Immutable
internal data class TimetableList(
    val ask: LiveListAsk,
    val shiftMinutes: Int,
    val groups: LiveGuideGroups,
    /** Some guide is stored, for whatever channel: then a match may help, else a guide has to be added. */
    val anyGuide: Boolean,
) {
    val key: LiveKey get() = ask.key

    /** The same list for the user's eye, whatever else changed. */
    fun isOf(ask: LiveListAsk): Boolean = this.ask.key == ask.key && this.ask.query == ask.query && this.ask.sort == ask.sort &&
        this.ask.profileId == ask.profileId && this.ask.sourceIds == ask.sourceIds

    /** No channel changed its guide since: then none changes sides either. */
    fun sameGuides(ask: LiveListAsk, shiftMinutes: Int): Boolean = this.shiftMinutes == shiftMinutes &&
        this.ask.cust.epgMatches == ask.cust.epgMatches && this.ask.cust.epgShifts == ask.cust.epgShifts
}

/** The timetable's data. It reads nothing by itself: only [follow] does, for as long as the timetable is on screen. */
internal class TimetableViewModel(
    private val guide: GuideReader,
    private val channels: LiveRowDao,
    private val settings: SettingsRepository,
    private val autoRefresh: AutoRefresh,
) : ViewModel() {
    val time = TimetableTime(System.currentTimeMillis())

    /** Null while it is being read, and while the list is closed. */
    var list by mutableStateOf<TimetableList?>(null)
        private set

    /** The row the view began with when the page was left. */
    var firstRow = 0

    /** The list is opened again: who has a guide is looked up anew. */
    private var opened = true

    /** The guides left out when the rows were read. */
    private var hiddenRead: Set<Long>? = null

    /** What names and guides are read with. */
    private var with: Pair<LiveListAsk, Int>? = null

    /** The guide's revision the rows were read with, also from before the page was left. */
    private var revisionRead = 0
    private val grouping = LiveGuideGrouping(channels)

    val loader = TimetableLoader(object : TimetableReads {
        override suspend fun channels(ids: List<Long>) = read(ids)

        override suspend fun guide(channels: List<ChannelEntity>, window: TimeWindow) =
            with?.let { (ask, shift) -> guide.slice(channels, ask.cust, shift, window.from, window.to) }.orEmpty()

        override suspend fun withShortGuide(channel: ChannelEntity, window: TimeWindow) =
            with?.let { (ask, shift) -> guide.row(channel, ask.cust, shift, window.from, window.to, believableOnly = true) }.orEmpty()
    })

    /** The page or the view was opened, not only come back to. */
    fun open(nowMs: Long) {
        opened = true
        time.toNow(nowMs)
    }

    /** Reads the list [asks] names, again when it changes and when a new guide ([revision]) has arrived. */
    suspend fun follow(asks: Flow<LiveListAsk?>, revision: StateFlow<Int>) {
        viewModelScope.launch { autoRefresh.guideOpened() }
        combine(asks, settings.epgOffsetMinutes.distinctUntilChanged(), guide.hiddenGuides, ::Triple).collectLatest { (ask, shift, hidden) ->
            // A playlist's guide was turned on or off: rows and sides alike are looked up anew.
            if (hiddenRead != null && hiddenRead != hidden) { loader.again(); opened = true }
            hiddenRead = hidden
            if (ask == null || list?.isOf(ask) == false) list = null
            if (ask == null) return@collectLatest
            if (with != ask to shift) loader.again()
            with = ask to shift
            combine(channels.rows(ask), newGuides(revision), ::Pair).collectLatest { (rows, _) ->
                val window = TimeWindow.around(System.currentTimeMillis())
                // A list on show that had no guide at all changes only for one that is really there.
                val waiting = !opened && list?.groups?.withGuide?.isEmpty() == true
                val mayFill = if (waiting) { _ -> false } else guide.shortGuideMayFill()
                val split = grouping.split(ask, rows, shift, window.from, window.to, hidden, mayFill)
                val before = list?.takeIf { !opened && it.sameGuides(ask, shift) && it.groups.withGuide.isNotEmpty() }
                val groups = if (before == null) split else split.keeping(before.groups)
                val anyGuide = groups.withGuide.isNotEmpty() || channels.anyGuide(hidden)
                opened = false
                // The same rows again keep their arrays, so nothing on screen is read or drawn anew.
                list = TimetableList(ask, shift, list?.groups?.takeIf { it == groups } ?: groups, anyGuide)
            }
        }
    }

    /** Now, and once the last of a row of changes has settled. */
    @OptIn(FlowPreview::class)
    private fun newGuides(revision: StateFlow<Int>): Flow<Unit> {
        val first = revision.value
        return revision.drop(1).debounce(GUIDE_SETTLE_MS).onStart { emit(first) }.map {
            if (it != revisionRead) loader.again()
            revisionRead = it
        }
    }

    /** The channels around [channelId] in the list's order, for CH+ and CH- in the player. */
    suspend fun around(channelId: Long): List<ChannelEntity> {
        val ids = list?.groups?.around(channelId, ZAP_REACH).orEmpty()
        val found = read(ids).associateBy { it.id }
        return ids.mapNotNull(found::get)
    }

    private suspend fun read(ids: List<Long>): List<ChannelEntity> {
        val cust = with?.first?.cust ?: return emptyList()
        return if (ids.isEmpty()) emptyList() else channels.channels(ids).map(cust::renamed)
    }

    init {
        viewModelScope.onProfileSwitch(settings.activeProfileId) {
            list = null
            with = null
            loader.clear()
            firstRow = 0
            open(System.currentTimeMillis())
        }
    }

    private companion object {
        const val GUIDE_SETTLE_MS = 1_000L
        const val ZAP_REACH = 100
    }
}
