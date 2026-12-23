package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.combine
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.softListFoot
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The guide: the category list, and beside it the timetable or what stands in its place. */
@Composable
internal fun LiveGuidePane(state: LivePageState, modifier: Modifier) {
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    val sealed by state.liveVm.selectedSealed.collectAsStateWithLifecycle()
    val noPlaylist by state.liveVm.noPlaylist.collectAsStateWithLifecycle()
    // The list before is not shown under another category's name.
    val list = state.timetable.list?.takeIf { it.key == selectedKey }
    val content = LiveContent.of(noPlaylist, sealed, list?.groups?.ids?.size ?: 0, loading = list == null)
    SideEffect {
        state.content = content
        state.contentKey = selectedKey
    }
    TimetableEffects(state)
    val slot = rememberTimetableSlot(state)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(LiveGuideMetrics.ListGap)) {
        if (content != LiveContent.NO_PLAYLIST) {
            LiveCategoryList(state, Modifier.width(LiveGuideMetrics.ListWidth).fillMaxHeight())
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(bottom = rememberHintRoom()).timetableKeys(state)) {
            when {
                content == LiveContent.LOADING -> TimetableSkeleton()
                content != LiveContent.CARDS || list == null -> LivePageMessage(state, content, selectedKey)
                list.groups.withGuide.isEmpty() -> NoGuideAtAll(slot, list, onAddGuide = { state.host.onAddEpg() }, onMatchGuide = state::matchGuide)
                else -> Timetable(state, slot, list)
            }
        }
    }
}

@Composable
private fun rememberTimetableSlot(state: LivePageState): TimetableSlot {
    val marks = remember(state) {
        combine(state.epgVm.recordingRows, state.epgVm.reminderRows) { recordings, reminders ->
            TimetableMarks(
                records = recordings.filter { it.status != RecordingStatus.CANCELLED }
                    .groupBy({ it.channelId }, { it.programmeStartMs }).mapValues { it.value.toSet() },
                reminders = reminders.groupBy({ it.channelId }, { it.startMs }).mapValues { it.value.toSet() },
            )
        }
    }.collectAsStateWithLifecycle(TimetableMarks())
    return remember(state) {
        TimetableSlot(
            focus = state.table, time = state.timetable.time, loader = state.timetable.loader, now = state.slot.now, marks = marks,
            archived = state.epgVm::canCatchup, onPlay = state::watch, onMenu = state::menu,
        )
    }
}

/** The ruler, and under it as many whole rows as fit. */
@Composable
private fun Timetable(state: LivePageState, slot: TimetableSlot, list: TimetableList) {
    val style = rememberStripStyle()
    val stripFrom = LiveGuideMetrics.ChannelWidth + LiveGuideMetrics.CellGap
    val withGuide = list.groups.withGuide
    val withoutGuide = remember(list.groups) { list.groups.withoutGuide.asList() }
    TimetableFrame(
        rows = withGuide.size,
        last = if (withoutGuide.isEmpty()) null else LiveGuideMetrics.noGuideHeight(),
        ruler = { TimetableRuler(slot.time, { slot.now.value }, style, it.padding(start = stripFrom)) },
    ) { whole ->
        SideEffect { state.table.whole = whole }
        val rowHeight = LiveGuideMetrics.rowHeight()
        val rows = slot.focus.rows
        TimetableRows(rows, whole, Modifier.nowLine(slot.time, { slot.now.value }, rows, withGuide.size, stripFrom, style.accent, style.rtl)) {
            items(count = withGuide.size, key = { withGuide[it] }, contentType = { "timetable_row" }) { index ->
                TimetableRowView(slot, withGuide[index], index, rowHeight, style)
            }
            if (withoutGuide.isNotEmpty()) item(key = NO_GUIDE, contentType = NO_GUIDE) { NoGuideRow(slot, withoutGuide) }
        }
    }
}

/** Where the ruler and the rows stand, which the category list beside them follows: [rows] of them, then what is [last] tall. */
@Composable
internal fun TimetableFrame(rows: Int, last: Dp?, ruler: @Composable (Modifier) -> Unit, content: @Composable (WholeRows) -> Unit) {
    val rowHeight = LiveGuideMetrics.rowHeight()
    Column {
        ruler(Modifier.fillMaxWidth().height(LiveGuideMetrics.rulerHeight()))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = LiveGuideMetrics.RowGap)) {
            content(
                with(LocalDensity.current) {
                    WholeRows(constraints.maxHeight, rowHeight.roundToPx(), LiveGuideMetrics.RowGap.roundToPx(), rows, last = last?.roundToPx() ?: 0)
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimetableRows(rows: LazyListState, whole: WholeRows, modifier: Modifier, content: LazyListScope.() -> Unit) {
    val foot = with(LocalDensity.current) { whole.foot.toDp() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides StandStill) {
        LazyColumn(
            state = rows,
            verticalArrangement = Arrangement.spacedBy(LiveGuideMetrics.RowGap),
            contentPadding = PaddingValues(bottom = foot),
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .softListFoot(rows, MonoThemeTokens.colors.background) { (whole.fit * (whole.row + whole.gap) - whole.gap).toFloat() }
                .then(modifier),
            content = content,
        )
    }
}

private const val NO_GUIDE = "no_guide_row"

/** Only the focus of the list itself ([TimetableFocus], [LiveCategoryFocus]) moves the rows, whole ones at a time. */
@OptIn(ExperimentalFoundationApi::class)
internal object StandStill : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** The list is being read: quiet rows where the real ones will stand. */
@Composable
private fun TimetableSkeleton() {
    val height = LiveGuideMetrics.rowHeight()
    val fill = MonoThemeTokens.colors.surface
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = LiveGuideMetrics.rulerHeight()).padding(top = LiveGuideMetrics.RowGap)) {
        val fit = ((maxHeight + LiveGuideMetrics.RowGap) / (height + LiveGuideMetrics.RowGap)).toInt()
        Column(Modifier.graphicsLayer { alpha = 0.5f }, verticalArrangement = Arrangement.spacedBy(LiveGuideMetrics.RowGap), horizontalAlignment = Alignment.Start) {
            repeat(fit) {
                Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(LiveGuideMetrics.CellGap)) {
                    Box(Modifier.width(LiveGuideMetrics.ChannelWidth).fillMaxHeight().background(fill, MonoThemeTokens.shapes.small))
                    Box(Modifier.weight(1f).fillMaxHeight().background(fill, MonoThemeTokens.shapes.small))
                }
            }
        }
    }
}

/** All keys of the timetable. A message has its own, and the cards their own OK. */
@Composable
private fun Modifier.timetableKeys(state: LivePageState): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    val paging = rememberChPaging()
    val table = state.table
    val ok = remember(state) { HeldOk() }
    var hasFocus by remember { mutableStateOf(false) }
    return onFocusChanged { hasFocus = it.hasFocus }
        .chNavPaging(
            enabled = paging.enabled, upSkip = paging.upSkip, downSkip = paging.downSkip,
            isFocused = { hasFocus && state.content == LiveContent.CARDS },
            lastIndex = { table.lastRow }, currentTargetIndex = { table.rowIndex }, onJumpToIndex = table::jump,
        )
        .onPreviewKeyEvent { e ->
            if (state.content != LiveContent.CARDS) return@onPreviewKeyEvent false
            val down = e.type == KeyEventType.KeyDown
            val move = e.key.gridMove(layoutDirection)
            val row = table.place is TimetablePlace.Row
            when {
                move != null -> if (down) table.move(move, above = { state.toPill(state.pills.nearest(table.shareIn(state.paneWidth))) }, start = state::toCategories)
                e.key == Key.Menu -> if (down) state.cellMenu()
                e.key == Key.Info && row -> if (down) state.cellDetails()
                row && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) ->
                    ok.key(down, e.nativeKeyEvent.repeatCount, onPress = state::cellOk, onHold = state::cellMenu)
                else -> return@onPreviewKeyEvent false
            }
            true
        }
        .focusGroup()
}

/** Tells a press from a hold: the hold acts while the key is down, the press when it comes up. */
private class HeldOk {
    private var down = false

    fun key(isDown: Boolean, repeat: Int, onPress: () -> Unit, onHold: () -> Unit) {
        if (isDown && repeat == 0) { down = true; return }
        if (!down) return
        down = false
        if (isDown) onHold() else onPress()
    }
}

/** What OK does on a programme of the timetable. */
internal enum class CellOk { PLAY, CATCH_UP, ASK }

/** A gap and a programme that is over and not in the archive play the channel. */
internal fun cellOk(programme: EpgProgrammeEntity?, nowMs: Long, archived: Boolean): CellOk = when {
    programme == null -> CellOk.PLAY
    programme.startMs > nowMs -> CellOk.ASK
    programme.stopMs <= nowMs && archived -> CellOk.CATCH_UP
    else -> CellOk.PLAY
}

private fun LivePageState.cellOk() {
    val channel = table.channel() ?: return
    val programme = table.cell()?.programme
    val now = System.currentTimeMillis()
    val action = cellOk(programme, now, archived = programme != null && epgVm.canCatchup(channel, programme, now))
    when {
        programme == null || action == CellOk.PLAY -> watch(channel)
        action == CellOk.ASK -> overlay.futurePromptFor = channel to programme
        else -> {
            epgVm.noteChannelTuned(channel)
            calls.onPlayCatchup(channel, programme)
        }
    }
}

private fun LivePageState.cellMenu() { table.channel()?.let { openOptions(it, table.cell()?.programme) } }

private fun LivePageState.cellDetails() {
    table.channel()?.let { overlay.daySheetFor = it to (table.cell()?.programme?.startMs ?: System.currentTimeMillis()) }
}
