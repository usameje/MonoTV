package tv.own.owntv.features.live.mono

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.categorylock.firstUnsealed
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveExit
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveSteps
import tv.own.owntv.player.LiveDiagnosticsLog

private const val MODAL_CLOSED_MS = 60L
private const val ANSWER_MS = 1_000L

/** What runs beside the drawing: focus in and out, the preview, and what the shell asks for. */
@Composable
internal fun LivePageEffects(state: LivePageState) {
    GuideAskedEffect(state)
    HomeAskedEffect(state)
    ClosedCategoryEffect(state)
    EntryHookEffect(state)
    // What it shows first comes from the settings: until then there is nothing to send focus to.
    if (!state.page.ready) return
    val modal = state.overlay.hasAnyModal
    if (state.atHome) {
        EnterHomeEffect(state)
        HomeAfterPlayerEffect(state)
    } else if (state.guide) {
        // Before the way in, so that a new list does not start over once focus is in it.
        GuideListEffect(state)
        EnterGuideEffect(state)
        GuideAfterPlayerEffect(state)
        HeroProgrammeEffect(state)
    } else {
        EnterCardsEffect(state)
        AfterPlayerEffect(state)
    }
    RevealEffect(state)
    EmptyListEffect(state)
    LivePreviewEffect(state, active = state.calls.previewEnabled && !modal && !state.content.hasNoChannel)
    AfterModalEffect(state, modal)
    BackHandler(enabled = state.contentFocused && !modal) {
        val now = System.currentTimeMillis()
        val inCategories = state.guide && state.categories.hasFocus
        when (LiveSteps.onBack(state.pills.hasFocus, state.timePlace(now), state.atSearch, inCategories, state.ownRow)) {
            LiveExit.NOW -> state.timetable.time.toNow(now)
            LiveExit.CATEGORIES -> state.toCategories()
            LiveExit.PILLS -> state.toPill()
            LiveExit.END_SEARCH -> state.endSearch()
            LiveExit.TABS -> state.host.onFocusBar()
        }
    }
}

/** A remote shortcut or the start-up choice asks for the guide, for as long as its section is the one on show. */
@Composable
private fun GuideAskedEffect(state: LivePageState) {
    val asked = state.host.guideAsked
    var before by remember(state) { mutableStateOf(false) }
    LaunchedEffect(asked) {
        if (asked == before) return@LaunchedEffect
        before = asked
        if (!asked) state.page.view.guideGone()
        // Back from the player, the page goes on as it was.
        else if (!state.calls.restoreFocus) state.openGuide()
    }
}

/** Live was pressed in the tabs while this page is on show. */
@Composable
private fun HomeAskedEffect(state: LivePageState) {
    LaunchedEffect(state) { snapshotFlow { state.page.homeAsked }.drop(1).collect { state.homeFromTabs() } }
}

/** Down from the tabs lands on the category pill, or on that of Home or the search when they are on show; in the guide on that of the list, else on Home. */
@Composable
private fun EntryHookEffect(state: LivePageState) {
    val register = state.calls.onEntryHook
    DisposableEffect(register, state) {
        register?.invoke {
            if (state.content == LiveContent.NO_PLAYLIST) state.ask(state.stateButton) else state.pills.request(state.ownPill)
        }
        onDispose { register?.invoke(null) }
    }
}

/** Answers [LiveCardsFocus.entering]: into the cards once they are there, or stays in the pills when there are none. */
@Composable
private fun EnterCardsEffect(state: LivePageState) {
    val cards = state.cards
    LaunchedEffect(state, cards, cards.entering) {
        val entry = cards.entering ?: return@LaunchedEffect
        state.port.wanted = entry.key
        val entered = enterGrid(state.port, entry.target)
        cards.entering = null
        val rows = state.port.rows
        if (entered && rows != null) LivePerf.rowsShown(entry.key, rows.count)
        // A search without channels: only its whole answer tells where focus can go.
        if (!entered && state.atSearch) withTimeoutOrNull(ANSWER_MS) { snapshotFlow { state.content }.first { it != LiveContent.LOADING } }
        if (!entered && state.atSearch && state.chips.enter()) Unit
        else if (!entered && !(state.content.hasButton && state.ask(state.stateButton))) state.stayInPills()
        if (state.calls.restoreFocus) state.calls.onRestored()
    }
}

/** Back from the player: the channel watched last when it is in this list, else the card that was left. */
@Composable
private fun AfterPlayerEffect(state: LivePageState) {
    val restore = state.calls.restoreFocus
    val rows = state.port.rows
    LaunchedEffect(restore, rows?.key, (rows?.count ?: 0) > 0) {
        if (!restore || rows == null || rows.key != state.key) return@LaunchedEffect
        if (rows.count == 0 && rows.loading) return@LaunchedEffect
        val spot = state.page.memory.afterPlayer(rows.key, state.liveVm.previewChannel.value?.id, rows::indexOf)
        state.enter(GridTarget.of(spot))
        // Nothing to enter: a pill or a message has focus now, and nothing waits any more.
        if (state.cards.entering == null) state.calls.onRestored()
    }
}

/** Search's "Go to channel" and the start-up channel: focus goes to it. */
@Composable
private fun RevealEffect(state: LivePageState) {
    val reveal by state.liveVm.reveal.collectAsStateWithLifecycle()
    LaunchedEffect(reveal) {
        val wanted = reveal ?: return@LaunchedEffect
        state.reveal(LiveEntry(wanted.key, GridTarget(wanted.position, wanted.id)), wanted.atStart)
        state.liveVm.revealDone()
    }
}

/** Nothing plays behind a closed category's lock or its PIN, and nothing from before is on show. */
@Composable
private fun ClosedCategoryEffect(state: LivePageState) {
    val sealed by state.liveVm.selectedSealed.collectAsStateWithLifecycle()
    LaunchedEffect(sealed, state.atList, state.calls.previewEnabled) {
        if (sealed && state.atList && state.calls.previewEnabled) {
            state.liveVm.stopPreview()
            state.hero.channel = null
        }
    }
}

/** A list without channels shows none: the preview of the list before stops, and the hero names this one. */
@Composable
private fun EmptyListEffect(state: LivePageState) {
    val empty = state.content.hasNoChannel
    LaunchedEffect(empty, state.calls.previewEnabled) {
        if (!empty || !state.calls.previewEnabled) return@LaunchedEffect
        // Back from the other view the page may still hold the answer for the list it was left with.
        withFrameNanos { }
        if (state.content.hasNoChannel) {
            state.liveVm.stopPreview()
            state.hero.channel = null
        }
    }
}

/**
 * The hero and the preview follow focus once it has rested. Every visit asks again, so a channel that could not
 * play is tried again; one that plays already only goes on. Before focus was in the list they show the channel it
 * will go to.
 */
@Composable
private fun LivePreviewEffect(state: LivePageState, active: Boolean) {
    val liveVm = state.liveVm
    val previewOn by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val onOk by liveVm.livePreviewOnOk.collectAsStateWithLifecycle()
    val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
    // Nothing of the chosen list is on Home or in a search.
    val closed = sealed && state.atList
    LaunchedEffect(state, active, previewOn, onOk, closed) {
        if (!active || closed) return@LaunchedEffect
        snapshotFlow { state.latest ?: state.candidate()?.let { CardFocus(it, 0) } }.collectLatest { focus ->
            if (focus == null) return@collectLatest
            val focusedAt = SystemClock.elapsedRealtime()
            delay(LivePreviewPolicy.REST_MS)
            state.hero.channel = focus.channel
            if (focus.turn > 0) liveVm.onChannelFocused(focus.channel)
            if (previewOn && !onOk) {
                LiveDiagnosticsLog.event("preview rest ${SystemClock.elapsedRealtime() - focusedAt}ms channel=#${focus.channel.id}")
                liveVm.playPreview(focus.channel)
            }
        }
    }
}

/** The channel focus will enter, before it was in the list. Never a channel whose category a relock has closed since. */
private fun LivePageState.candidate(): ChannelEntity? {
    if (atHome) return firstUnsealed(listOf(homeCandidate()), liveVm.sealedCategories.value) { it.categoryId }
    if (guide) return firstUnsealed(listOf(guideCandidate()), liveVm.sealedCategories.value) { it.categoryId }
    val rows = port.rows?.takeIf { it.key == key } ?: return null
    val spot = page.memory.next(rows.key, afterPlayer = calls.restoreFocus, liveVm.previewChannel.value?.id, rows::indexOf)
    val card = port.cardFor(GridTarget.of(spot))?.let(rows::at)
    return firstUnsealed(listOf(card), liveVm.sealedCategories.value) { it.categoryId }
}

/** A closed menu or dialog gives focus back to where it was opened. */
@Composable
private fun AfterModalEffect(state: LivePageState, modal: Boolean) {
    var back by remember(state) { mutableStateOf<ModalOrigin?>(null) }
    val search = state.overlay.searchOpen
    LaunchedEffect(modal, search) {
        if (modal) {
            // A menu may open a second one: where the first was opened counts.
            if (back == null || search) back = ModalOrigin.of(state, search)
            return@LaunchedEffect
        }
        val origin = back ?: return@LaunchedEffect
        back = null
        delay(MODAL_CLOSED_MS)
        when (origin) {
            ModalOrigin.PILL -> if (state.overlay.dayPicked) state.enterCards() else state.toPill(state.pills.last)
            // Only now is the panel's window gone, so nothing takes the focus back from the list.
            ModalOrigin.PICKER -> state.overlay.takePicked()?.let { state.open(it, state.overlay.pickerFavourites) } ?: state.pickerCancelled()
            ModalOrigin.CATEGORIES -> state.toCategories(state.categories.last)
            ModalOrigin.LIST -> state.enter(GridTarget.of(state.page.memory.at(state.key)))
            ModalOrigin.SEARCH -> state.searchClosed()
        }
        state.overlay.dayPicked = false
    }
}

private enum class ModalOrigin {
    PILL, PICKER, CATEGORIES, LIST, SEARCH;

    companion object {
        fun of(state: LivePageState, search: Boolean): ModalOrigin = when {
            search -> SEARCH
            state.overlay.pickerOpen -> PICKER
            // After a PIN this list opens with the focus still on its way back.
            state.guide && state.overlay.categoryListShown -> CATEGORIES
            state.pills.hasFocus -> PILL
            state.guide && state.categories.hasFocus -> CATEGORIES
            else -> LIST
        }
    }
}

/** Whether the list on screen changed to another one: focus and the grid start over. */
internal fun LiveDeck.listChanged(key: LiveKey) {
    val waiting = cards.entering
    cards.reset()
    cards.entering = waiting?.takeIf { it.key == key }
}
