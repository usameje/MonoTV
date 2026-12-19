package tv.own.owntv.features.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.CatchupJumps
import tv.own.owntv.core.live.DEFAULT_CATCHUP_DAYS
import tv.own.owntv.core.live.MAX_CATCHUP_DAYS
import tv.own.owntv.core.parser.EpgDetails
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.shared.epg.EpgProgrammePhase
import tv.own.owntv.ui.shared.epg.programmePhase
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal fun programmeFacts(d: EpgDetails, lengthText: String?): List<String> =
    listOfNotNull(d.episode?.westernDigits(), d.year?.toString()?.westernDigits(), d.rating, lengthText?.westernDigits())

internal enum class ProgrammeTime { PAST, NOW, LATER }

internal fun programmeTime(p: EpgProgrammeEntity, now: Long): ProgrammeTime = when (programmePhase(p.startMs, p.stopMs, now)) {
    EpgProgrammePhase.PAST -> ProgrammeTime.PAST
    EpgProgrammePhase.NOW -> ProgrammeTime.NOW
    EpgProgrammePhase.LATER -> ProgrammeTime.LATER
}

internal fun openingIndex(list: List<EpgProgrammeEntity>, wantedStartMs: Long?, now: Long): Int {
    if (list.isEmpty()) return 0
    wantedStartMs?.let { s -> list.indexOfFirst { it.startMs == s }.takeIf { it >= 0 }?.let { return it } }
    list.indexOfFirst { programmeTime(it, now) == ProgrammeTime.NOW }.takeIf { it >= 0 }?.let { return it }
    list.indexOfFirst { it.startMs > now }.takeIf { it >= 0 }?.let { return it }
    return 0
}

internal enum class PageAction { WATCH, WATCH_FROM_START, RECORD, RECORD_SERIES, RECORD_FROM_CATCHUP, REMIND }

internal fun pageActions(time: ProgrammeTime): List<PageAction> = when (time) {
    ProgrammeTime.PAST -> listOf(PageAction.WATCH_FROM_START, PageAction.RECORD_FROM_CATCHUP)
    ProgrammeTime.NOW -> listOf(PageAction.WATCH, PageAction.WATCH_FROM_START, PageAction.RECORD, PageAction.RECORD_SERIES)
    ProgrammeTime.LATER -> listOf(PageAction.REMIND, PageAction.RECORD, PageAction.RECORD_SERIES)
}

private const val DAY_MS = 24L * 60 * 60 * 1000
private const val NEWEST_DAY = 1

internal fun oldestDay(channel: ChannelEntity): Int {
    if (!channel.catchup) return -1
    val windowSec = (channel.catchupDays.takeIf { it > 0 } ?: DEFAULT_CATCHUP_DAYS).coerceAtMost(MAX_CATCHUP_DAYS) * 24 * 3600
    return -(CatchupJumps.selectableDays(windowSec) - 1)
}

private fun dayStartAt(today: Long, offset: Int): Long = localMidnight(today + offset * DAY_MS + DAY_MS / 2)

internal fun archivePageSpan(channel: ChannelEntity, nowMs: Long): LongRange {
    val today = localMidnight(nowMs)
    return dayStartAt(today, oldestDay(channel)) until dayStartAt(today, NEWEST_DAY + 1)
}

internal fun dayPanelOrder(oldest: Int): List<Int> = listOf(NEWEST_DAY) + (0 downTo oldest)

/**
 * Full-screen Mono programme day page for one channel: days panel on the start side, full-height
 * schedule on the end side, eliminating legacy wasted space under the top bar in both shells.
 */
@Composable
internal fun ProgrammeDayPage(
    vm: EpgViewModel,
    channel: ChannelEntity,
    showNumber: Boolean,
    focusStartMs: Long?,
    startDay: Int = 0,
    onWatch: () -> Unit,
    onPlayFromStart: (EpgProgrammeEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val today = remember { localMidnight(System.currentTimeMillis()) }
    val oldest = remember(channel.id) { oldestDay(channel) }
    var day by remember {
        mutableIntStateOf(
            focusStartMs?.let { Math.round((localMidnight(it) - today).toDouble() / DAY_MS).toInt() }?.coerceIn(oldest, NEWEST_DAY)
                ?: startDay.coerceIn(oldest, NEWEST_DAY),
        )
    }
    var wanted by remember { mutableStateOf(focusStartMs) }
    val dayStart = dayStartAt(today, day)
    val dayEnd = dayStartAt(today, day + 1)
    var archiveRevision by remember { mutableIntStateOf(0) }
    val loaded by produceState<List<EpgProgrammeEntity>?>(null, dayStart, archiveRevision) {
        value = null
        value = try { vm.dayProgrammes(channel, dayStart, dayEnd) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }
    val list = loaded.orEmpty()
    LaunchedEffect(channel.id) {
        if (channel.catchup) vm.requestArchiveGuide(channel)
        vm.archiveGuideAdded.collect { id -> if (id == channel.id) archiveRevision++ }
    }

    var index by remember { mutableIntStateOf(0) }
    var inActions by remember { mutableStateOf(false) }
    var action by remember { mutableIntStateOf(0) }
    var onDays by remember { mutableStateOf(focusStartMs == null && startDay != 0) }
    val dayOrder = remember(oldest) { dayPanelOrder(oldest) }
    LaunchedEffect(loaded) { if (loaded != null) { index = openingIndex(list, wanted, now); wanted = null; inActions = false } }

    val lines = rememberDayPageLines(list, day, now)
    val listState = rememberLazyListState()
    var pagingJump by remember { mutableStateOf(false) }
    LaunchedEffect(index, lines) {
        val line = lines.indexOfFirst { it is DayPageLine.Programme && it.index == index }
        if (line < 0) return@LaunchedEffect
        val to = (line - 2).coerceAtLeast(0)
        runCatching { if (pagingJump) listState.scrollToItem(to) else listState.animateScrollToItem(to) }
        pagingJump = false
    }
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    var runAction by remember { mutableStateOf<(Int) -> Boolean>({ false }) }
    var actionCount by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { focus.requestFocus() } }

    val spacing = MonoThemeTokens.spacing
    val topPad = belowShellTop(spacing.tvSafeVertical, spacing.tvSafeVertical)
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MonoThemeTokens.colors.background)
                .focusRequester(focus)
                .dayPageKeys(
                    { list.isNotEmpty() }, { (list.size - 1).coerceAtLeast(0) }, dayOrder,
                    { day }, { day = it }, { index }, { index = it },
                    { inActions }, { inActions = it }, { action }, { action = it },
                    { actionCount }, { runAction(it) }, { onDays }, { onDays = it }, onDismiss,
                )
                .chNavPaging(
                    enabled = chNavEnabled, upSkip = chNavUpSkip, downSkip = chNavDownSkip,
                    isFocused = { list.isNotEmpty() }, lastIndex = { list.lastIndex }, currentTargetIndex = { index },
                    onJumpToIndex = { i -> pagingJump = true; inActions = false; onDays = false; index = i },
                )
                .focusable(),
        ) {
            Column(Modifier.fillMaxSize().padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = topPad, bottom = spacing.lg)) {
                DayPageHeader(channel, showNumber)
                Row(Modifier.weight(1f).fillMaxWidth().padding(top = spacing.md), horizontalArrangement = Arrangement.spacedBy(spacing.lg)) {
                    DayPagePanel(dayOrder, day, today, onDays, ::dayStartAt, NEWEST_DAY, DAY_MS, Modifier.width(170.dp).fillMaxHeight())
                    DayProgrammeList(
                        loaded, list, lines, listState, vm, channel, now, index, onDays, inActions, action,
                        onActions = { count, run -> actionCount = count; runAction = run },
                        onWatch = { onDismiss(); onWatch() },
                        onPlayFromStart = { p -> onDismiss(); onPlayFromStart(p) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                DayPageHints(inActions, onDays)
            }
        }
    }
}

@Composable
private fun rememberDayPageLines(list: List<EpgProgrammeEntity>, day: Int, now: Long): List<DayPageLine> {
    val earlier = stringResource(R.string.content_programmes_earlier)
    val onNow = stringResource(R.string.home_row_on_now)
    val later = stringResource(R.string.content_programmes_later)
    return remember(list, day, now, earlier, onNow, later) {
        buildList {
            var last: ProgrammeTime? = null
            list.forEachIndexed { i, p ->
                val t = programmeTime(p, now)
                if (day == 0 && t != last) {
                    add(DayPageLine.Heading(when (t) { ProgrammeTime.PAST -> earlier; ProgrammeTime.NOW -> onNow; ProgrammeTime.LATER -> later }))
                    last = t
                }
                add(DayPageLine.Programme(i))
            }
        }
    }
}

private fun Modifier.dayPageKeys(
    listNotEmpty: () -> Boolean,
    listLastIndex: () -> Int,
    dayOrder: List<Int>,
    getDay: () -> Int,
    setDay: (Int) -> Unit,
    getIndex: () -> Int,
    setIndex: (Int) -> Unit,
    getInActions: () -> Boolean,
    setInActions: (Boolean) -> Unit,
    getAction: () -> Int,
    setAction: (Int) -> Unit,
    getActionCount: () -> Int,
    runAction: (Int) -> Boolean,
    getOnDays: () -> Boolean,
    setOnDays: (Boolean) -> Unit,
    onDismiss: () -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    val up = e.type == KeyEventType.KeyUp
    if (e.type != KeyEventType.KeyDown && !up) return@onPreviewKeyEvent false
    val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
    if ((isOk || e.key == Key.Back) && !up) return@onPreviewKeyEvent true
    if (!isOk && e.key != Key.Back && up) return@onPreviewKeyEvent false
    when {
        e.key == Key.Back -> if (getInActions()) setInActions(false) else onDismiss()
        isOk -> when {
            getOnDays() -> if (listNotEmpty()) setOnDays(false)
            !getInActions() -> if (listNotEmpty() && getActionCount() > 0) { setInActions(true); setAction(0) }
            else -> runAction(getAction())
        }
        e.key == Key.DirectionUp -> when {
            getInActions() -> setInActions(false)
            getOnDays() -> dayOrder.getOrNull(dayOrder.indexOf(getDay()) - 1)?.let(setDay)
            else -> setIndex((getIndex() - 1).coerceAtLeast(0))
        }
        e.key == Key.DirectionDown -> when {
            getInActions() -> setInActions(false)
            getOnDays() -> dayOrder.getOrNull(dayOrder.indexOf(getDay()) + 1)?.let(setDay)
            else -> setIndex((getIndex() + 1).coerceAtMost(listLastIndex()))
        }
        e.key == Key.DirectionRight -> when {
            getOnDays() -> if (listNotEmpty()) setOnDays(false)
            !getInActions() -> if (listNotEmpty() && getActionCount() > 0) { setInActions(true); setAction(0) }
            else -> setAction((getAction() + 1).coerceAtMost(getActionCount() - 1))
        }
        e.key == Key.DirectionLeft -> when {
            getInActions() -> if (getAction() == 0) setInActions(false) else setAction(getAction() - 1)
            !getOnDays() -> setOnDays(true)
        }
        else -> return@onPreviewKeyEvent false
    }
    true
}
