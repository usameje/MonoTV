package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.OkAction
import tv.own.owntv.features.live.lockBetween
import tv.own.owntv.features.live.okAction
import tv.own.owntv.features.vod.mono.GridFit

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

/** The Live page while it is on screen: where focus is, what is open, and what the keys do. */
@Stable
internal class LivePageState(
    val liveVm: LiveViewModel,
    val epgVm: EpgViewModel,
    val lockVm: CategoryLockViewModel,
    val page: LivePageViewModel,
    val hero: LiveHeroState,
    val cards: LiveCardsFocus,
    val list: LiveListFocus,
    val slotOf: (LivePageState) -> LiveCardSlot,
    val fit: GridFit,
    private val scope: CoroutineScope,
) {
    val overlay = MonoLiveOverlayState()
    val slot = slotOf(this)
    val port = LiveGridPort(cards.grid, { cards.request(it) }, liveVm::reopen)

    /** The button of a message in the cards' place, and `TV guide` over the cards. */
    val stateButton = FocusRequester()
    val guideButton = FocusRequester()

    /** Focus is in the list or the cards: the page has moved up. */
    var contentFocused by mutableStateOf(false)

    /** It has moved up once, so what was below the screen's edge is drawn from now on. */
    var wasMoved by mutableStateOf(false)

    /** Set anew on every composition of the page. */
    lateinit var host: MonoLiveHost
    lateinit var calls: LivePageCalls
    var content = LiveContent.LOADING

    /** The PIN was asked for from the message's button, not from the list. */
    private var pinFromButton = false

    val key: LiveKey get() = liveVm.selectedKey.value

    val exits = LiveGridExits(above = { ask(guideButton) }, list = ::toList)

    val listActions = LiveListActions(
        onSearch = { overlay.filterDialogOpen = true },
        onOpen = ::open,
        onRest = { rested -> show(rested) },
        onEnter = ::enterFrom,
        onMenu = { if (it.key is LiveKey.Folder || it.key is LiveKey.Custom) overlay.categoryMenuFor = it },
        onWalk = { cards.leave() },
        onUp = { host.onFocusBar() },
    )

    val buttons = LiveHeroButtons(
        onWatch = ::watch,
        onMenu = ::menu,
        onGuide = ::openGuide,
        onUp = { host.onFocusBar() },
        onDown = ::enterCards,
        onList = ::toList,
    )

    fun ask(button: FocusRequester): Boolean = runCatching { button.requestFocus() }.getOrDefault(false)

    fun toList() {
        cards.leave()
        list.request()
    }

    /** Into the cards of the chosen list, on the one focus was on last; to the message's button when there are none. */
    fun enterCards() = enter(GridTarget.of(page.memory.at(key)))

    fun enter(target: GridTarget) {
        if (content.hasButton && ask(stateButton)) return
        if (content == LiveContent.EMPTY) toList() else cards.entering = LiveEntry(key, target)
    }

    /** OK on an entry of the list: its first card, also when it is the one already open. */
    private fun open(item: LiveRailItem) {
        LivePerf.categoryChosen(item.key)
        page.memory.restart(item.key)
        forgetClosing(item)
        liveVm.select(item.key)
        pinFromButton = false
        if (item.sealed) lockVm.open(MediaType.LIVE, item.key) else cards.entering = LiveEntry(item.key, GridTarget())
    }

    /** Focus rested on an entry: its cards show, and Back or the way in finds the place it was left at. */
    private fun show(item: LiveRailItem) {
        LivePerf.categoryChosen(item.key)
        forgetClosing(item)
        liveVm.select(item.key, page.memory.at(item.key)?.index ?: 0)
    }

    /** Going out of a locked category, or to a closed one: its channel leaves the hero with it. */
    private fun forgetClosing(next: LiveRailItem) {
        if (liveVm.railItems.value.lockBetween(key, next.key)) hero.channel = null
    }

    private fun enterFrom(item: LiveRailItem?) {
        // Pressed before the rest was over: this entry is meant, not the one chosen before.
        if (item != null && item.key != key) {
            show(item)
            if (!item.sealed) cards.entering = LiveEntry(item.key, GridTarget.of(page.memory.at(item.key)))
        } else {
            enterCards()
        }
    }

    fun enterPin() {
        pinFromButton = true
        lockVm.open(MediaType.LIVE, key)
    }

    /** The PIN panel closed. The list reads its rows only once the lock is really off. */
    fun pinClosed(opened: Boolean) {
        if (!opened) {
            if (!pinFromButton || !ask(stateButton)) toList()
            return
        }
        scope.launch {
            withTimeoutOrNull(UNLOCK_WAIT_MS) { liveVm.selectedSealed.first { !it } }
            cards.entering = LiveEntry(key, GridTarget())
        }
    }

    /** OK on a card, or `Watch live`. With "OK previews first" on, the first OK only previews. */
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
        epgVm.noteChannelTuned(channel)
        calls.onPlayChannel(channel, port.rows?.channels?.itemSnapshotList?.items.orEmpty(), key)
    }

    fun menu(channel: ChannelEntity) { overlay.optionsFor = channel to null }

    fun openGuide() = page.openGuide(spot())

    /** The day picker of the options menu: the timetable at that time. */
    fun openGuideAt(timeMs: Long) = page.openGuide(spot(), timeMs)

    /** The card focus is or was on, else the channel on show. */
    private fun spot(): LiveSpot? = page.memory.at(key)
        ?: hero.channel?.let { shown -> port.rows?.indexOf(shown.id)?.let { LiveSpot(shown.id, it) } }

    /** The timetable closed: the cards go on at its channel. */
    fun cardsAfterGuide() {
        host.onGuideClosed()
        cards.entering = LiveEntry(key, GridTarget.of(page.memory.at(key)))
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
): LivePageState {
    val epgVm: EpgViewModel = koinViewModel()
    val lockVm: CategoryLockViewModel = koinViewModel()
    val scope = rememberCoroutineScope()
    // Back on the tab, the cards stand where they were left.
    val grid = rememberLazyGridState(remember { page.memory.at(liveVm.selectedKey.value)?.index ?: 0 })
    val entries = rememberLazyListState()
    // Handed on unread: a new programme or favourite redraws the cards it belongs to.
    val programmes = liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val favorites = liveVm.favoriteIds.collectAsStateWithLifecycle()
    val state = remember(liveVm, page, hero, fit) {
        val cards = LiveCardsFocus(grid, scope)
        LivePageState(
            liveVm, epgVm, lockVm, page, hero, cards, LiveListFocus(entries),
            slotOf = { LiveCardSlot(cards, programmes, favorites, now, it::play, it::menu) },
            fit = fit, scope = scope,
        )
    }
    state.host = host
    state.calls = calls
    LivePageEffects(state)
    SideEffect { if (state.contentFocused) state.wasMoved = true }
    return state
}
