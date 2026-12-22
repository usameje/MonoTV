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
import tv.own.owntv.core.categorylock.firstUnsealed
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.player.LiveDiagnosticsLog

/** How long the search waits for the last letter before it reads, and a little more. */
private const val SEARCH_SETTLE_MS = 450L
private const val MODAL_CLOSED_MS = 60L

/** What runs beside the drawing: focus in and out, the preview, and what the shell asks for. */
@Composable
internal fun LivePageEffects(state: LivePageState) {
    GuideAskedEffect(state)
    ClosedCategoryEffect(state)
    val cardsOnScreen = !state.page.guideOpen
    val modal = state.overlay.hasAnyModal
    if (cardsOnScreen) {
        EntryHookEffect(state)
        EnterCardsEffect(state)
        AfterPlayerEffect(state)
        RevealEffect(state)
        EmptyListEffect(state)
        LivePreviewEffect(state, active = state.calls.previewEnabled && !modal && !state.content.hasNoChannel)
        AfterModalEffect(state, modal)
    }
    BackHandler(enabled = cardsOnScreen && state.contentFocused && !modal) {
        if (state.pills.hasFocus) state.host.onFocusBar() else state.toPill()
    }
}

/** A remote shortcut or the start-up choice asks for the timetable. */
@Composable
private fun GuideAskedEffect(state: LivePageState) {
    val reveal by state.liveVm.reveal.collectAsStateWithLifecycle()
    LaunchedEffect(state.host.guideAsked) { if (state.host.guideAsked && !state.page.guideOpen) state.openGuide() }
    // "Go to channel" with the timetable open, or the start on it: the row of that channel.
    LaunchedEffect(reveal, state.page.guideOpen) {
        val wanted = reveal ?: return@LaunchedEffect
        if (!state.page.guideOpen) return@LaunchedEffect
        state.page.openGuide(LiveSpot(wanted.id, wanted.position))
        state.liveVm.revealDone()
    }
}

/** Down from the tabs lands on the category pill. */
@Composable
private fun EntryHookEffect(state: LivePageState) {
    val register = state.calls.onEntryHook
    DisposableEffect(register, state) {
        register?.invoke {
            if (state.content == LiveContent.NO_PLAYLIST) state.ask(state.stateButton) else state.pills.request(LivePill.CATEGORY)
        }
        onDispose { register?.invoke(null) }
    }
}

/** Answers [LiveCardsFocus.entering]: into the cards once they are there, or stays in the pills when there are none. */
@Composable
private fun EnterCardsEffect(state: LivePageState) {
    val cards = state.cards
    LaunchedEffect(state, cards.entering) {
        val entry = cards.entering ?: return@LaunchedEffect
        state.port.wanted = entry.key
        val entered = enterGrid(state.port, entry.target)
        cards.entering = null
        val rows = state.port.rows
        if (entered && rows != null) LivePerf.rowsShown(entry.key, rows.count)
        if (!entered && !(state.content.hasButton && state.ask(state.stateButton))) state.stayInPills()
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

/** Search's "Go to channel" and the start-up channel: focus goes to its card. */
@Composable
private fun RevealEffect(state: LivePageState) {
    val reveal by state.liveVm.reveal.collectAsStateWithLifecycle()
    LaunchedEffect(reveal) {
        val wanted = reveal ?: return@LaunchedEffect
        // The timetable was opened in this very moment: it takes the channel.
        if (state.page.guideOpen) return@LaunchedEffect
        state.page.memory.note(wanted.key, wanted.id, wanted.position)
        state.cards.entering = LiveEntry(wanted.key, GridTarget(wanted.position, wanted.id))
        state.liveVm.revealDone()
    }
}

/** Nothing plays behind a closed category's lock or its PIN, and nothing from before is on show. */
@Composable
private fun ClosedCategoryEffect(state: LivePageState) {
    val sealed by state.liveVm.selectedSealed.collectAsStateWithLifecycle()
    LaunchedEffect(sealed, state.calls.previewEnabled) {
        if (sealed && state.calls.previewEnabled) {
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
        // Back from the timetable the page may still hold the answer for the list it was left with.
        withFrameNanos { }
        if (state.content.hasNoChannel) {
            state.liveVm.stopPreview()
            state.hero.channel = null
        }
    }
}

/**
 * The hero and the preview follow focus once it has rested. Every visit asks again, so a channel that could not
 * play is tried again; one that plays already only goes on. Before focus was in the cards they show the card it
 * will go to.
 */
@Composable
private fun LivePreviewEffect(state: LivePageState, active: Boolean) {
    val liveVm = state.liveVm
    val previewOn by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val onOk by liveVm.livePreviewOnOk.collectAsStateWithLifecycle()
    val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
    LaunchedEffect(state, active, previewOn, onOk, sealed) {
        if (!active || sealed) return@LaunchedEffect
        snapshotFlow { state.cards.latest ?: state.candidate()?.let { CardFocus(it, 0) } }.collectLatest { focus ->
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

/** The card focus will enter, before it was in the cards. Never a channel whose category a relock has closed since. */
private fun LivePageState.candidate(): ChannelEntity? {
    val rows = port.rows?.takeIf { it.key == key } ?: return null
    val spot = page.memory.next(rows.key, afterPlayer = calls.restoreFocus, liveVm.previewChannel.value?.id, rows::indexOf)
    val card = port.cardFor(GridTarget.of(spot))?.let(rows::at)
    return firstUnsealed(listOf(card), liveVm.sealedCategories.value) { it.categoryId }
}

/** A closed menu or dialog gives focus back to where it was opened. */
@Composable
private fun AfterModalEffect(state: LivePageState, modal: Boolean) {
    var back by remember(state) { mutableStateOf<ModalOrigin?>(null) }
    val search = state.overlay.filterDialogOpen
    LaunchedEffect(modal, search) {
        if (modal) {
            // A menu may open a second one: where the first was opened counts.
            if (back == null || search) back = ModalOrigin.of(state, search)
            return@LaunchedEffect
        }
        val origin = back ?: return@LaunchedEffect
        back = null
        if (state.page.guideOpen) return@LaunchedEffect
        delay(if (origin == ModalOrigin.SEARCH) SEARCH_SETTLE_MS else MODAL_CLOSED_MS)
        when (origin) {
            ModalOrigin.PILL -> state.toPill(state.pills.last)
            // Only now is the panel's window gone, so nothing takes the focus back from the cards.
            ModalOrigin.PICKER -> state.overlay.takePicked()?.let(state::open) ?: state.toPill()
            ModalOrigin.CARDS -> state.enter(GridTarget.of(state.page.memory.at(state.key)))
            // With a search on, its first result; without one, its pill.
            ModalOrigin.SEARCH -> if (state.liveVm.searchQuery.value.isBlank()) state.toPill(LivePill.SEARCH) else state.enter(GridTarget())
        }
    }
}

private enum class ModalOrigin {
    PILL, PICKER, CARDS, SEARCH;

    companion object {
        fun of(state: LivePageState, search: Boolean): ModalOrigin = when {
            search -> SEARCH
            state.overlay.pickerOpen -> PICKER
            state.pills.hasFocus -> PILL
            else -> CARDS
        }
    }
}

/** Whether the list on screen changed to another one: focus and the grid start over. */
internal fun LivePageState.listChanged(key: LiveKey) {
    val waiting = cards.entering
    cards.reset()
    cards.entering = waiting?.takeIf { it.key == key }
}
