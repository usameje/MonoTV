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

/** The Live page while it is on screen: where focus is, what is open, and what the keys do. */
@Stable
internal class LivePageState(
    val liveVm: LiveViewModel,
    val epgVm: EpgViewModel,
    val lockVm: CategoryLockViewModel,
    val page: LivePageViewModel,
    val hero: LiveHeroState,
    val cards: LiveCardsFocus,
    val slotOf: (LivePageState) -> LiveCardSlot,
    val fit: GridFit,
    private val scope: CoroutineScope,
) {
    val overlay = MonoLiveOverlayState()
    val slot = slotOf(this)
    val port = LiveGridPort(cards.grid, { cards.request(it) }, liveVm::reopen)

    val pills = LivePillFocus()

    /** The button of a message in the cards' place. */
    val stateButton = FocusRequester()

    /** Focus is in the pills, the cards or the timetable: the tabs are away. */
    var contentFocused by mutableStateOf(false)

    /** Set anew on every composition of the page. */
    lateinit var host: MonoLiveHost
    lateinit var calls: LivePageCalls
    var content = LiveContent.LOADING

    /** The PIN was asked for from the message's button, not from a pill. */
    private var pinFromButton = false

    val key: LiveKey get() = liveVm.selectedKey.value

    val exits = LiveGridExits(above = { column -> toPill(pills.above(column, fit.columns)) }, start = { toPill() })

    fun ask(button: FocusRequester): Boolean = runCatching { button.requestFocus() }.getOrDefault(false)

    fun toPill(pill: LivePill = LivePill.CATEGORY) {
        cards.leave()
        pills.request(pill)
    }

    /** OK on a pill. */
    fun press(pill: LivePill) {
        when (pill) {
            LivePill.CATEGORY -> overlay.openPicker()
            LivePill.FAVORITES -> openList(LiveKey.Favorites)
            LivePill.RECENT -> openList(LiveKey.History)
            LivePill.GUIDE -> openGuide()
            LivePill.SEARCH -> overlay.filterDialogOpen = true
        }
    }

    private fun openList(key: LiveKey) { liveVm.railItems.value.firstOrNull { it.key == key }?.let(::open) }

    /** Hold OK on a category: its menu. The built-in lists have none. */
    fun categoryMenu(item: LiveRailItem) {
        if (item.canBeManaged) overlay.categoryMenuFor = item
    }

    /** Into the cards of the chosen list, on the one focus was on last; to the message's button when there are none. */
    fun enterCards() = enter(GridTarget.of(page.memory.at(key)))

    fun enter(target: GridTarget) {
        if (content.hasButton && ask(stateButton)) return
        if (content == LiveContent.EMPTY) stayInPills() else cards.entering = LiveEntry(key, target)
    }

    /** There is no card to go to: focus stays on its pill, or goes to the one of the list on show. */
    fun stayInPills() { if (!pills.hasFocus) toPill(LivePills.of(key)) }

    /** A list was chosen with OK: its first card, also when it is the one already open. */
    fun open(item: LiveRailItem) {
        LivePerf.categoryChosen(item.key)
        page.memory.restart(item.key)
        forgetClosing(item)
        liveVm.select(item.key)
        pinFromButton = false
        if (item.sealed) lockVm.open(MediaType.LIVE, item.key) else cards.entering = LiveEntry(item.key, GridTarget())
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
            if (!pinFromButton || !ask(stateButton)) toPill()
            return
        }
        scope.launch {
            withTimeoutOrNull(UNLOCK_WAIT_MS) { liveVm.selectedSealed.first { !it } }
            cards.entering = LiveEntry(key, GridTarget())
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
    // Handed on unread: a new programme or favourite redraws the cards it belongs to.
    val programmes = liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val favorites = liveVm.favoriteIds.collectAsStateWithLifecycle()
    val state = remember(liveVm, page, hero, fit) {
        val cards = LiveCardsFocus(grid, scope)
        LivePageState(
            liveVm, epgVm, lockVm, page, hero, cards,
            slotOf = { LiveCardSlot(cards, programmes, favorites, now, it::play, it::menu) },
            fit = fit, scope = scope,
        )
    }
    state.host = host
    state.calls = calls
    LivePageEffects(state)
    return state
}
