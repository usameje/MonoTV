package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.live.CursorPlace
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveSteps
import java.util.Calendar

private const val HALF_HOUR_MS = 30L * 60_000L
private const val HOUR_MS = 60L * 60_000L
private const val DAY_MS = 24L * 60L * 60_000L
private const val GAP_STEP_MS = 30L * 60_000L

/** Strict compact Prime TV metrics for the unified Live TV + EPG experience (960×540dp at 0.90x). */
internal object MonoLiveMetrics {
    val CategoryRailWidth: Dp = 216.dp
    val CategoryItemHeight: Dp = 33.dp
    val CategoryItemGap: Dp = 2.dp
    val HeaderHeight: Dp = 26.dp
    val HeadingHeight: Dp = 30.dp
    val LogoColumnWidth: Dp = 220.dp
    val UnfocusedRowHeight: Dp = 54.dp
    val FocusedRowHeight: Dp = 104.dp
    val RowGap: Dp = 4.dp
    const val VisibleMinutes: Int = 90
    const val SlotMinutes: Int = 30
    const val PreviewDebounceMs: Long = 300L
    const val PastWindowHours: Int = 2
    const val FutureWindowDays: Int = 3
}

/** Computes pixels-per-minute so the visible EPG timeline always spans [visibleMinutes] (default 90m). */
internal fun monoPxPerMin(
    timelinePx: Float,
    visibleMinutes: Int = MonoLiveMetrics.VisibleMinutes,
): Float = if (timelinePx > 0f && visibleMinutes > 0) timelinePx / visibleMinutes.toFloat() else 4f

/** Discrete row height (never animated on focus, per the 60fps Fire TV performance budget). */
internal fun monoRowHeight(focused: Boolean): Dp =
    if (focused) MonoLiveMetrics.FocusedRowHeight else MonoLiveMetrics.UnfocusedRowHeight

/** Host bridge passed from `MonoShell` so `MonoLiveScreen` can auto-hide/restore the top `TabBar`. */
internal data class MonoLiveHost(
    val topBar: @Composable () -> Unit,
    val onFocusBar: () -> Unit,
    val hasMultiplePlaylists: Boolean,
    val onOpenPlaylistPicker: () -> Unit,
    val isOffline: Boolean,
    val onAddPlaylist: () -> Unit,
    /** The section asked for is the TV guide: a remote shortcut, or the start-up choice. */
    val guideAsked: Boolean,
    val onGuideClosed: () -> Unit,
)

/** Mutable overlay/dialog state owned by `MonoLiveScreen`. */
@Stable
internal class MonoLiveOverlayState {
    var optionsFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity?>?>(null)
    var futurePromptFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var daySheetFor by mutableStateOf<Pair<ChannelEntity, Long>?>(null)
    var catchupJumpFor by mutableStateOf<ChannelEntity?>(null)
    var scheduleRecordingFor by mutableStateOf<ChannelEntity?>(null)
    var renameFor by mutableStateOf<ChannelEntity?>(null)
    var matchEpgFor by mutableStateOf<ChannelEntity?>(null)
    var offsetEpgFor by mutableStateOf<ChannelEntity?>(null)
    var categoryMenuFor by mutableStateOf<LiveRailItem?>(null)
    var dayPickerOpen by mutableStateOf(false)
    var sortPickerOpen by mutableStateOf(false)
    var filterDialogOpen by mutableStateOf(false)
    var pickerOpen by mutableStateOf(false)

    /** Chosen in the picker with OK, and opened once the panel is gone. */
    private var picked: LiveRailItem? = null

    fun openPicker() { picked = null; pickerOpen = true }

    /** OK in the picker. Back only closes it, and nothing is picked. */
    fun pick(item: LiveRailItem) { picked = item; pickerOpen = false }

    /** The choice, once. */
    fun takePicked(): LiveRailItem? = picked.also { picked = null }

    val hasAnyModal: Boolean
        get() = optionsFor != null || futurePromptFor != null || daySheetFor != null ||
            catchupJumpFor != null || scheduleRecordingFor != null || renameFor != null ||
            matchEpgFor != null || offsetEpgFor != null || categoryMenuFor != null ||
            dayPickerOpen || sortPickerOpen || filterDialogOpen || pickerOpen
}

/** Computes an immediate, half-hour-aligned EPG timeline window around [nowMs]. */
internal fun monoGuideWindow(
    nowMs: Long,
    pastHours: Int = MonoLiveMetrics.PastWindowHours,
    futureDays: Int = MonoLiveMetrics.FutureWindowDays,
): Pair<Long, Long> {
    val aligned = nowMs - (nowMs % HALF_HOUR_MS)
    val start = aligned - pastHours.coerceAtLeast(1) * HOUR_MS
    val end = aligned + futureDays.coerceAtLeast(1) * DAY_MS
    return start to end
}

/** Returns the programme airing at [timeMs], or `null` inside an empty/unscheduled gap. */
internal fun monoProgrammeAt(
    programmes: List<EpgProgrammeEntity>?,
    timeMs: Long,
): EpgProgrammeEntity? = programmes?.firstOrNull { timeMs in it.startMs until it.stopMs }

/**
 * Steps the timeline cursor one programme forward (`dir > 0`) or backward (`dir < 0`),
 * advancing in 30-minute increments across unscheduled gaps.
 */
internal fun monoCursorStep(
    programmes: List<EpgProgrammeEntity>,
    cursorMs: Long,
    dir: Int,
    windowStart: Long,
    windowEnd: Long,
): Long {
    val cur = monoProgrammeAt(programmes, cursorMs)
    val target = if (dir > 0) {
        val from = cur?.stopMs ?: cursorMs
        val next = programmes.firstOrNull { it.startMs >= from && it.startMs > cursorMs }
        when {
            cur != null && (next == null || next.startMs - cur.stopMs > GAP_STEP_MS) -> cur.stopMs
            cur != null -> next!!.startMs
            next != null && next.startMs - cursorMs <= GAP_STEP_MS -> next.startMs
            else -> cursorMs + GAP_STEP_MS
        }
    } else {
        val until = cur?.startMs ?: cursorMs
        val prev = programmes.lastOrNull { it.stopMs <= until }
        when {
            cur != null && (prev == null || cur.startMs - prev.stopMs > GAP_STEP_MS) -> cur.startMs - GAP_STEP_MS
            cur != null -> prev!!.startMs
            prev != null && cursorMs - prev.stopMs <= GAP_STEP_MS -> prev.stopMs
            else -> cursorMs - GAP_STEP_MS
        }
    }
    return target.coerceIn(windowStart, (windowEnd - 1L).coerceAtLeast(windowStart))
}

/** [monoCursorStep] that never passes the programme on air: reaching it, or going back beyond it, is now. */
internal fun monoStepTime(
    programmes: List<EpgProgrammeEntity>,
    cursorMs: Long,
    dir: Int,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
): Long {
    val next = monoCursorStep(programmes, cursorMs, dir, windowStart, windowEnd)
    val onAir = LiveSteps.placeOf(next, monoProgrammeAt(programmes, next), nowMs) == CursorPlace.NOW
    val passed = if (dir < 0) next < nowMs else cursorMs < nowMs && next > nowMs && monoProgrammeAt(programmes, nowMs) != null
    return if (onAir || passed) nowMs else next
}

/** Midnight timestamp in local timezone for `today + dayOffset`. */
internal fun monoDayStartMs(nowMs: Long, dayOffset: Int): Long = Calendar.getInstance().apply {
    timeInMillis = nowMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, dayOffset)
}.timeInMillis
