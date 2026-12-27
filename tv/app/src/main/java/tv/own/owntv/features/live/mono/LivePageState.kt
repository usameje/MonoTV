package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository.LiveView
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.CursorPlace
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.OkAction
import tv.own.owntv.features.live.lockBetween
import tv.own.owntv.features.live.okAction
import tv.own.owntv.features.vod.mono.GridFit
import tv.own.owntv.features.vod.mono.canBeManaged

/** The clock by the minute. Only what shows a time reads it. */
@Composable
internal fun rememberLiveMinute(): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    return produceState(now.longValue) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = System.currentTimeMillis()
        }
    }
}

/** A grid of cards: where focus is in it, what its cards need, and the way in. [reopen] reads a card's row again. */
@Stable
internal class LiveDeck(val cards: LiveCardsFocus, val slot: LiveCardSlot, reopen: (LiveRows?, Int) -> Unit) {
    val port: LiveGridPort = LiveGridPort(cards.grid, { cards.request(it) }, reopen)

    /** Where the user just moved a channel, until the list shows it. */
    var moved: LiveSpot? = null
}

/** The Live page while it is on screen, in both views: where focus is, what is open, and what the keys do. */
@Stable
internal class LivePageState(
    val liveVm: LiveViewModel,
    val epgVm: EpgViewModel,
    val lockVm: CategoryLockViewModel,
    val page: LivePageViewModel,
    val hero: LiveHeroState,
    listCards: LiveCardsFocus,
    foundCards: LiveCardsFocus,
    val timetable: TimetableViewModel,
    slotOf: (LivePageState, LiveCardsFocus) -> LiveCardSlot,
    val fit: GridFit,
    /** The page's width inside the safe edges. */
    val paneWidth: Dp,
    private val scope: CoroutineScope,
) {
    val overlay = MonoLiveOverlayState()

    /** The chosen list's cards, and a search's: each keeps its place while the other is on show. */
    val listed = LiveDeck(listCards, slotOf(this, listCards)) { _, index -> liveVm.reopen(index) }
    val found = LiveDeck(foundCards, slotOf(this, foundCards)) { rows, index -> rows?.read(index) }
    private val deck: LiveDeck get() = if (atSearch) found else listed
    val cards: LiveCardsFocus get() = deck.cards
    val slot: LiveCardSlot get() = deck.slot
    val port: LiveGridPort get() = deck.port

    val pills = LivePillFocus()
    val table = TimetableFocus(timetable, scope)
    val categories = LiveCategoryFocus()

    val home = LiveHomeFocus(page.home, scope)

    /** The categories a search found. */
    val chips = LiveChipFocus(scope)

    val atHome: Boolean get() = page.places.now == LivePlace.HOME
    val atSearch: Boolean get() = page.places.now == LivePlace.SEARCH

    /** The chosen list is on show, in one of the two views. */
    val atList: Boolean get() = !atHome && !atSearch

    /** The timetable is on show, not the cards. */
    val guide: Boolean get() = page.places.now == LivePlace.LIST && page.view.guide

    /** The channel focus came to last, in what is on show. */
    val latest: CardFocus?
        // A channel that is on Home no more, because its category was locked or hidden, is not told of either.
        get() = if (atHome) home.latest?.takeIf { home.rowOf(it.channel) != null } else if (!guide) cards.latest else table.stop?.let { stop -> timetable.loader.row(stop.id).channel?.let { CardFocus(it, stop.turn) } }

    /** The button of a message in the place of the cards or the timetable. */
    val stateButton = FocusRequester()

    /** Focus is in the pills, the cards or the timetable: the tabs are away. */
    var contentFocused by mutableStateOf(false)

    /** Set anew on every composition of the page. */
    lateinit var host: MonoLiveHost
    lateinit var calls: LivePageCalls
    var content by mutableStateOf(LiveContent.LOADING)

    /** The list [content] is about. */
    var contentKey: LiveKey? = null

    /** The PIN was asked for from the message's button, not from a pill. */
    private var pinFromButton = false

    /** The picker was opened from Home's message. */
    private var pickedFromButton = false

    /** The search window was closed with a new search. */
    private var searched = false

    /** The list on show; the one chosen last while Home is. */
    val key: LiveKey get() = if (atSearch) LIVE_SEARCH else liveVm.selectedKey.value

    val exits = LiveGridExits(
        above = { column -> if (!atSearch || !chips.enterAbove(column, fit.columns)) toPill(pills.above(column, fit.columns)) },
        start = { toPill() },
    )

    /** Out of Home's rows. */
    val homeExits = LiveStateExits(above = { toPill(pills.nearest(home.share())) }, start = { toPill() })

    /** The pill of what is on show, where Back and the way to the start lead. */
    val ownPill: LivePill get() = if (atHome) LivePill.HOME else if (atSearch) LivePill.SEARCH else if (inFavourites) LivePill.FAVORITES else if (guide) LivePills.inGuide(key) else LivePill.CATEGORY

    /** The category list beside the timetable shows the favourites alone. */
    private val inFavourites: Boolean get() = guide && page.scope.favourites(key)

    /** In the guide, the way out of the timetable leads to the category list and not to a pill. */
    val ownRow: Boolean get() = guide && LivePills.ownRow(key, if (content == LiveContent.NO_PLAYLIST) emptyList() else categories.shown)

    /** From a message's button: in the guide the category list stands beside it. */
    val messageExits = LiveStateExits(
        above = { toPill(if (guide) pills.nearest(LiveGuideMetrics.timetableShare(0.5f, paneWidth)) else ownPill) },
        start = { if (guide && content != LiveContent.NO_PLAYLIST) toCategories() else toPill() },
    )

    fun ask(button: FocusRequester): Boolean = runCatching { button.requestFocus() }.getOrDefault(false)

    fun toPill(pill: LivePill = ownPill) {
        leaveLists()
        pills.request(pill)
    }

    private fun leaveLists() {
        cards.leave()
        table.leave()
        home.leave()
        chips.leave()
    }

    /** Into the category list beside the timetable: on [key], or on the category on show. */
    fun toCategories(key: LiveKey? = null) {
        table.leave()
        categories.request(key)
    }

    /** Down from the pills: in the guide the pills at the start stand over the category list, in a search over its categories. */
    fun belowPills() {
        if (atHome) page.home.memory.restartRow()
        if (guide && content != LiveContent.NO_PLAYLIST && LivePills.overCategories(pills.last)) toCategories()
        else if (!atSearch || !chips.enter()) enterCards()
    }

    /** OK on a pill. */
    fun press(pill: LivePill) {
        when (pill) {
            LivePill.HOME -> goHome()
            LivePill.CATEGORY -> if (categoriesInGuide || guide) openGuideCategories() else openPicker(fromButton = false)
            LivePill.FAVORITES -> openFavourites()
            LivePill.RECENT -> openList(LiveKey.History)
            LivePill.DAY -> { overlay.dayPicked = false; overlay.dayPickerOpen = true }
            LivePill.GUIDE -> switchView()
            LivePill.SEARCH -> overlay.searchOpen = true
        }
    }

    /** Home's rows, on the card used last. The view the lists open in stays. */
    private fun goHome() {
        leaveToHome()
        home.entering = true
    }

    /** Live was pressed in the tabs: Home, and focus stays on the tabs. */
    fun homeFromTabs() { if (!atHome) leaveToHome() }

    private fun leaveToHome() {
        if (host.guideAsked) host.onGuideClosed()
        leaveLocked()
        leaveLists()
        listed.cards.reset()
        page.places.toHome()
        page.scope.forget()
        page.search.end()
    }

    /** Out of a locked category: its channel leaves the hero with it. */
    private fun leaveLocked() {
        if (!atList || liveVm.railItems.value.none { it.key == key && it.locked }) return
        hero.channel = null
        liveVm.stopPreview()
    }

    /** `Search` in the window. Without words a search there was is over. */
    fun search(words: String) {
        if (words.isBlank()) return backToBefore()
        leaveLocked()
        leaveLists()
        page.memory.restart(LIVE_SEARCH)
        found.cards.reset()
        chips.reset()
        page.search.start(words.trim())
        page.places.toSearch()
        searched = true
    }

    /** The search window is gone: to the first result once there is one, else to its pill. */
    fun searchClosed() {
        if (searched) await(LiveEntry(LIVE_SEARCH, GridTarget())) else toPill(LivePill.SEARCH)
        searched = false
    }

    /** Back to the list or Home the search was started from, on the card used last. */
    fun endSearch() {
        backToBefore()
        if (atHome) home.entering = true else await(LiveEntry(key, GridTarget.of(page.memory.at(key))))
    }

    private fun backToBefore() {
        leaveLists()
        page.places.endSearch()
        page.search.end()
    }

    /** To the chosen list. A search is over with it, and the cards behind it begin anew. */
    private fun toList() {
        if (atSearch) {
            leaveLists()
            listed.cards.reset()
        }
        page.places.toList()
        page.search.end()
    }

    private fun openPicker(fromButton: Boolean, favourites: Boolean = false) {
        pickedFromButton = fromButton
        overlay.openPicker(favourites)
    }

    /** `Favourites`: the favourite channels. With favourite categories too, the list to choose from: beside the timetable, or in the picker. */
    private fun openFavourites() {
        val choice = liveVm.railItems.value.any { it.favourite }
        if (choice && !page.view.guide) return openPicker(fromButton = false, favourites = true)
        openList(LiveKey.Favorites)
        if (choice) {
            table.entering = null
            toCategories(LiveKey.Favorites)
        }
    }

    /** OK on the button of Home's message: as on the category pill. */
    fun pickFromButton() = if (categoriesInGuide) openGuideCategories() else openPicker(fromButton = true)

    /** `Categories` on Home opens the guide, whose category list is always open, and not the picker. */
    val categoriesInGuide: Boolean get() = LivePills.categoriesInGuide(atHome, page.view.guide)

    /** From Home or the favourites to the guide's category list, on the row of the list chosen last, else on the first. */
    private fun openGuideCategories() {
        val rows = if (liveVm.noPlaylist.value) emptyList() else liveListItems(liveVm.railItems.value, favourites = false).map { it.key }
        // What was pressed goes with Home, and the list has no row to focus before it is drawn.
        pills.hold()
        leaveLists()
        toList()
        page.scope.set(favourites = false)
        val row = LivePills.guideRow(key, rows)
        // Without a category: to the message's button, or the pills keep the focus.
        if (row != null) toCategories(row) else await(LiveEntry(key, GridTarget()))
    }

    /** The picker closed and nothing was chosen. */
    fun pickerCancelled() { if (!pickedFromButton || !ask(stateButton)) toPill(if (overlay.pickerFavourites) LivePill.FAVORITES else LivePill.CATEGORY) }

    fun openList(key: LiveKey) { railItem(key)?.let { open(it) } }

    /** OK in the category list beside the timetable, which goes on showing what it shows. */
    fun openBeside(item: LiveRailItem) = open(item, inFavourites)

    /** Hold OK on a category: its menu. */
    fun categoryMenu(item: LiveRailItem) {
        if (item.hasLiveMenu) overlay.categoryMenuFor = item
    }

    /** Into the chosen list, on the card or the row focus was on last; to the message's button when there are none. */
    fun enterCards() = enter(GridTarget.of(page.memory.at(key)))

    fun enter(target: GridTarget) {
        if (content.hasButton && ask(stateButton)) return
        if (atHome) { home.entering = true; return }
        if (content == LiveContent.EMPTY) stayOutside() else await(LiveEntry(key, target))
    }

    /** Focus goes to [entry] as soon as its list is there. */
    fun await(entry: LiveEntry) { if (guide) table.entering = entry else cards.entering = entry }

    /** There is no channel to go to. */
    fun stayOutside() {
        if (guide && categories.hasFocus) return
        if (ownRow) { if (!pills.settled) toCategories() } else stayInPills()
    }

    /** There is no card to go to: focus stays on its pill, or goes to the one of the list on show. */
    fun stayInPills() { if (!pills.settled) toPill(if (atList) LivePills.of(key) else ownPill) }

    /** A list was chosen with OK: its first card, also when it is the one already open. */
    fun open(item: LiveRailItem, favourites: Boolean = item.key == LiveKey.Favorites) {
        LivePerf.categoryChosen(item.key)
        page.memory.restart(item.key)
        forgetClosing(item)
        // The list first: what follows the page never hears of the one left behind.
        liveVm.select(item.key)
        page.scope.set(favourites)
        toList()
        home.leave()
        pinFromButton = false
        if (item.sealed) lockVm.open(MediaType.LIVE, item.key) else await(LiveEntry(item.key, GridTarget()))
    }

    /** Going out of a locked category, or to a closed one: its channel leaves the hero with it. */
    private fun forgetClosing(next: LiveRailItem) {
        if (liveVm.railItems.value.lockBetween(key, next.key)) hero.channel = null
    }

    fun enterPin() {
        pinFromButton = true
        lockVm.open(MediaType.LIVE, key)
    }

    /** The PIN panel closed. The list reads its rows only once the lock is really off. */
    fun pinClosed(opened: Boolean) {
        // Asked for by the menu of a category in the picker, which is still open.
        if (overlay.pickerOpen) return
        if (!opened) {
            if (!pinFromButton || !ask(stateButton)) { if (guide) toCategories() else toPill() }
            return
        }
        scope.launch {
            withTimeoutOrNull(UNLOCK_WAIT_MS) { liveVm.selectedSealed.first { !it } }
            await(LiveEntry(key, GridTarget()))
        }
    }

    /** OK on a card. With "OK previews first" on, the first OK only previews. */
    fun play(channel: ChannelEntity) {
        val twoStep = liveVm.livePreviewOnOk.value
        val canPlay = liveVm.livePreviewEnabled.value && !liveVm.previewBlockedSingleSession.value
        if (okAction(twoStep, canPlay, liveVm.paneChannel.value?.id, channel.id) == OkAction.PREVIEW) {
            hero.channel = channel
            liveVm.playPreview(channel)
        } else {
            watch(channel)
        }
    }

    fun watch(channel: ChannelEntity) {
        if (atHome) return home.rowOf(channel).let { row -> calls.onPlayChannel(channel, row?.channels ?: listOf(channel), row?.key ?: LiveKey.All) }
        val list = key
        if (!guide && !atSearch) return calls.onPlayChannel(channel, port.rows?.channels?.itemSnapshotList?.items.orEmpty(), list)
        val search = page.search.takeIf { atSearch }
        scope.launch {
            val around = search?.around(channel.id) ?: timetable.around(channel.id)
            calls.onPlayChannel(channel, around.ifEmpty { listOf(channel) }, list)
        }
    }

    fun menu(channel: ChannelEntity) = openOptions(channel, null)

    fun openOptions(channel: ChannelEntity, programme: EpgProgrammeEntity?) {
        val list = page.places.now?.let { heldIn(it, key, page.home.memory.list) }
        overlay.openOptions(channel, programme, list, favouriteRow = atHome && railItem(list)?.favourite == true)
    }

    private fun railItem(key: LiveKey?): LiveRailItem? = liveVm.railItems.value.firstOrNull { it.key == key }

    /** Hold OK on the end of Home's row: the menu of its category. */
    fun rowMenu(row: LiveKey) { railItem(row)?.takeIf { it.canBeManaged }?.let(::categoryMenu) }

    /** The held channel stands at [place] of [list] now, which may be far from where the cards are read. */
    fun channelMoved(list: LiveKey, channelId: Long, place: Int) {
        if (atHome || list != key) return
        page.memory.note(list, channelId, place)
        listed.moved = LiveSpot(channelId, place)
    }

    /** The switch between the two views: the other one of the same list, at the same channel. From Home and a search, the last list. */
    fun switchView() {
        val spot = spot()
        val toGuide = !page.view.guide
        leaveLists()
        toList()
        page.choose(if (toGuide) LiveView.GUIDE else LiveView.LIST)
        if (toGuide) timetable.open(System.currentTimeMillis()) else host.onGuideClosed()
        await(LiveEntry(key, GridTarget.of(spot)))
    }

    /** The guide was asked for, and for this visit alone; at [timeMs], or at now. */
    fun openGuide(timeMs: Long? = null) {
        val spot = spot()
        val now = System.currentTimeMillis()
        leaveLists()
        if (!guide) timetable.open(now)
        page.view.ask(LiveView.GUIDE)
        toList()
        timeMs?.let { timetable.time.goTo(it, now) }
        await(LiveEntry(key, GridTarget.of(spot)))
    }

    /** To a channel someone asked for: [atStart] in the profile's own view, else among the cards, unless the guide was asked for. */
    fun reveal(entry: LiveEntry, atStart: Boolean) {
        leaveLists()
        toList()
        page.scope.forget()
        if (!atStart) page.view.ask(if (host.guideAsked) LiveView.GUIDE else LiveView.LIST)
        entry.target.channelId?.let { page.memory.note(entry.key, it, entry.target.index) }
        await(entry)
    }

    /** The card or row of the chosen list focus is or was on, else the channel on show. */
    private fun spot(): LiveSpot? = page.memory.at(liveVm.selectedKey.value) ?: hero.channel?.takeIf { atList }?.let { shown -> placeOf(shown.id)?.let { LiveSpot(shown.id, it) } }

    private fun placeOf(channelId: Long): Int? =
        if (guide) timetable.list?.takeIf { it.key == key }?.groups?.placeOf(channelId) else port.rows?.indexOf(channelId)

    /** Back leaves another time first; a card without a guide stands at no time. */
    fun timePlace(nowMs: Long): CursorPlace =
        if (guide && table.active && table.place is TimetablePlace.Row) table.cursorPlace(nowMs) else CursorPlace.NOW

    /** "Match guide" of a list without any: for the channel used last, else the first. */
    fun matchGuide() {
        val id = page.memory.at(key)?.channelId ?: timetable.list?.groups?.ids?.firstOrNull() ?: return
        scope.launch { overlay.matchEpgFor = timetable.loader.row(id).channel ?: timetable.around(id).firstOrNull { it.id == id } }
    }

    private companion object {
        const val UNLOCK_WAIT_MS = 1_000L
    }
}

@Composable
internal fun rememberLivePageState(
    liveVm: LiveViewModel,
    page: LivePageViewModel,
    hero: LiveHeroState,
    host: MonoLiveHost,
    calls: LivePageCalls,
    now: State<Long>,
    fit: GridFit,
    paneWidth: Dp,
): LivePageState {
    val epgVm: EpgViewModel = koinViewModel()
    val lockVm: CategoryLockViewModel = koinViewModel()
    val timetable: TimetableViewModel = koinViewModel()
    val scope = rememberCoroutineScope()
    // Back on the tab, the cards stand where they were left.
    val grid = rememberLazyGridState(remember { page.memory.at(liveVm.selectedKey.value)?.index ?: 0 })
    val foundGrid = rememberLazyGridState(remember { page.memory.at(LIVE_SEARCH)?.index ?: 0 })
    // Handed on unread: a new programme or favourite redraws the cards it belongs to.
    val programmes = liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val favorites = liveVm.favoriteIds.collectAsStateWithLifecycle()
    val state = remember(liveVm, page, hero, fit, paneWidth) {
        LivePageState(
            liveVm, epgVm, lockVm, page, hero, LiveCardsFocus(grid, scope), LiveCardsFocus(foundGrid, scope), timetable,
            slotOf = { state, cards -> LiveCardSlot(cards, programmes, favorites, now, state::play, state::menu) },
            fit = fit, paneWidth = paneWidth, scope = scope,
        )
    }
    state.host = host
    state.calls = calls
    LivePageEffects(state)
    return state
}
