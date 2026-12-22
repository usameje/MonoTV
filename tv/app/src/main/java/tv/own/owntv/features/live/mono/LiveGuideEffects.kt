package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.LivePerf

/** How long focus rests on a row before its provider is asked for its past days. */
private const val ROW_REST_MS = 700L

/** How long focus rests on a programme before its description is read. */
private const val ABOUT_REST_MS = 200L

/** Focus goes with its list: to the same channel when the list changes, and to what stands there when it closes. */
@Composable
internal fun GuideListEffect(state: LivePageState) {
    val table = state.table
    val list = state.timetable.list
    LaunchedEffect(state, list) {
        if (list != null) return@LaunchedEffect table.follow(list, System.currentTimeMillis())
        val left = table.stop ?: return@LaunchedEffect
        // Its row is gone from the screen, and focus with it.
        if (table.active && table.entering == null) table.entering = LiveEntry(state.key, GridTarget(left.listed, left.id))
    }
}

/** Answers [TimetableFocus.entering]: to the channel once the list is there, else to the message's button or the category list. */
@Composable
internal fun EnterGuideEffect(state: LivePageState) {
    val table = state.table
    val list = state.timetable.list
    LaunchedEffect(state, table.entering, state.content, state.contentKey, list) {
        val entry = table.entering ?: return@LaunchedEffect
        // Whether a list is closed is known a moment after it was chosen.
        if (state.content != LiveContent.CARDS) repeat(2) { withFrameNanos { } }
        val content = state.content
        val gone = entry.key != state.key
        if (!gone && (content == LiveContent.LOADING || state.contentKey != entry.key)) return@LaunchedEffect
        if (!gone && content == LiveContent.CARDS && list?.key != entry.key) return@LaunchedEffect
        val place = if (gone || content != LiveContent.CARDS) null else list?.groups?.placeFor(entry.target)
        val entered = place != null && table.arrive(place)
        table.entering = null
        if (!entered && !(content.hasButton && state.ask(state.stateButton))) state.stayOutside()
        if (state.calls.restoreFocus) state.calls.onRestored()
    }
}

/** Back from the player: the channel watched last when it is in this list, else the row that was left. */
@Composable
internal fun GuideAfterPlayerEffect(state: LivePageState) {
    val list = state.timetable.list
    LaunchedEffect(state.calls.restoreFocus, list?.key, state.content) {
        if (!state.calls.restoreFocus || state.content == LiveContent.LOADING || state.contentKey != state.key) return@LaunchedEffect
        if (state.content == LiveContent.CARDS && list?.key != state.key) return@LaunchedEffect
        val spot = list?.groups?.let { state.page.memory.afterPlayer(state.key, state.liveVm.previewChannel.value?.id, it::placeOf) }
        state.enter(GridTarget.of(spot))
        if (state.table.entering == null) state.calls.onRestored()
    }
}

/** The channel focus will enter in the guide, before it was there. */
internal fun LivePageState.guideCandidate(): ChannelEntity? {
    val groups = timetable.list?.takeIf { it.key == key }?.groups ?: return null
    val spot = page.memory.next(key, afterPlayer = calls.restoreFocus, liveVm.previewChannel.value?.id, groups::placeOf)
    val id = when (val place = groups.placeFor(GridTarget.of(spot))) {
        is TimetablePlace.Row -> groups.withGuide[place.index]
        is TimetablePlace.Card -> groups.withoutGuide[place.index]
        else -> return null
    }
    return timetable.loader.row(id).channel
}

/** The hero tells of the programme focus is on: at once, and what it is about after a short rest. */
@Composable
internal fun HeroProgrammeEffect(state: LivePageState) {
    LaunchedEffect(state) {
        snapshotFlow { state.table.stop?.let { it.id to state.table.cell()?.programme } }.collectLatest { on ->
            // The one before stays with its channel until the hero names the next, so nothing blinks on the way.
            if (on != null) snapshotFlow { state.hero.channel?.id }.first { it == on.first }
            val programme = on?.second
            val shown = programme?.let { HeroProgramme(on.first, it, it.description?.inOneLine()) }
            state.hero.programme = shown
            if (shown == null || shown.about != null || programme.id <= 0) return@collectLatest
            delay(ABOUT_REST_MS)
            state.hero.programme = shown.copy(about = state.epgVm.programmeFull(programme.id)?.description?.inOneLine())
        }
    }
    DisposableEffect(state) { onDispose { state.hero.programme = null } }
}

private val SPACES = Regex("\\s+")

internal fun String.inOneLine(): String? = trim().replace(SPACES, " ").ifEmpty { null }

/** What keeps the timetable filled, for as long as it is on show and no longer. */
@Composable
internal fun TimetableEffects(state: LivePageState) {
    val vm = state.timetable
    val table = state.table
    LaunchedEffect(state) { vm.follow(state.liveVm.listAsk, state.epgVm.cacheRevision) }
    LaunchedEffect(state) { snapshotFlow { state.slot.now.value }.collect { vm.time.tick(System.currentTimeMillis()) } }
    LaunchedEffect(state) {
        vm.loader.follow(snapshotFlow { table.rows.onScreen(vm.list?.groups?.withGuide, vm) })
    }
    LaunchedEffect(state) { vm.loader.followShort(System::currentTimeMillis) }
    LaunchedEffect(state) {
        vm.loader.followCards(snapshotFlow { table.cards.onScreen(vm.list?.groups?.withoutGuide, vm) })
    }
    LaunchedEffect(state) {
        snapshotFlow { table.stop }.collectLatest { stop ->
            val key = vm.list?.key ?: return@collectLatest
            if (stop != null) state.page.memory.note(key, stop.id, stop.listed)
        }
    }
    RestedRowEffect(state)
    DisposableEffect(state) { onDispose { vm.firstRow = table.rows.firstVisibleItemIndex } }
    LaunchedEffect(vm.list) { vm.list?.let { LivePerf.rowsShown(it.key, it.groups.ids.size) } }
}

private val NO_ROWS = LongArray(0)

private fun LazyListState.onScreen(ids: LongArray?, vm: TimetableViewModel): RowsOnScreen {
    val shown = layoutInfo.visibleItemsInfo
    // The row of cards after the last channel is not one of them.
    val last = minOf(shown.lastOrNull()?.index ?: -1, (ids?.size ?: 0) - 1)
    return RowsOnScreen(ids ?: NO_ROWS, shown.firstOrNull()?.index ?: 0, last, vm.loader.turn, vm.time.window)
}

/** The past days of the focused row's archive, from its provider and for this row alone. */
@Composable
private fun RestedRowEffect(state: LivePageState) {
    val vm = state.timetable
    LaunchedEffect(state) {
        snapshotFlow {
            val id = state.table.stop?.id?.takeIf { state.table.place is TimetablePlace.Row }
            Triple(id, id?.let { vm.loader.row(it).cells != null }, vm.loader.turn)
        }.collectLatest { (id, read) ->
            if (id == null || read != true) return@collectLatest
            delay(ROW_REST_MS)
            vm.loader.row(id).channel?.takeIf { it.catchup }?.let(state.epgVm::requestArchiveGuide)
        }
    }
}
