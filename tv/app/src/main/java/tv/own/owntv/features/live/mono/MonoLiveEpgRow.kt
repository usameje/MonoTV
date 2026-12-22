package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.features.live.LiveExit
import tv.own.owntv.features.live.LiveSteps
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.ui.shared.components.MonoTechBadge

private const val ARCHIVE_PREFETCH_MS = 700L
private const val EMPTY_RETRY_DELAY_MS = 3_000L

/**
 * Single Prime Video–style unified EPG row: compact 54dp unfocused or discrete 104dp focused
 * inline expansion with zero layout animation, immediate empty-EPG fallback, and 60fps Canvas cells.
 */
@Composable
internal fun MonoLiveEpgRow(
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    cleanName: String,
    /** "4K", or null for no badge. */
    quality: String?,
    isFavorite: Boolean,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    ppm: Float,
    scrollPx: () -> Int,
    focusRequester: FocusRequester,
    isFocusedRow: Boolean,
    cursorMs: Long,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    onFocused: (EpgProgrammeEntity?) -> Unit,
    onStepRow: (Int) -> Boolean,
    onStepTime: (List<EpgProgrammeEntity>, Int) -> Unit,
    onBackToRail: () -> Unit,
    onOk: (EpgProgrammeEntity?) -> Unit,
    onMenu: (EpgProgrammeEntity?) -> Unit,
    onDetails: (EpgProgrammeEntity?) -> Unit,
) {
    val cacheRevision by epgVm.cacheRevision.collectAsStateWithLifecycle()
    val programmes by produceState(
        initialValue = remember(channel.id, windowStart, windowEnd) { epgVm.cachedProgrammesInWindow(channel, windowStart, windowEnd).orEmpty() },
        channel.id,
        windowStart,
        windowEnd,
        cacheRevision,
    ) {
        val loaded = epgVm.programmesInWindow(channel, windowStart, windowEnd)
        value = loaded
        if (loaded.isEmpty()) {
            delay(EMPTY_RETRY_DELAY_MS)
            val retry = epgVm.programmesInWindow(channel, windowStart, windowEnd)
            if (retry.isNotEmpty()) value = retry
        }
    }
    if (channel.catchup) {
        LaunchedEffect(channel.id) {
            delay(ARCHIVE_PREFETCH_MS)
            epgVm.requestArchiveGuide(channel)
        }
    }

    var focused by remember { mutableStateOf(false) }
    var okDown by remember { mutableStateOf(false) }
    val expanded = focused || isFocusedRow
    val activeProgramme = remember(programmes, cursorMs, expanded) {
        if (expanded) monoProgrammeAt(programmes, cursorMs) else null
    }
    LaunchedEffect(focused, cursorMs, programmes) {
        if (focused) onFocused(monoProgrammeAt(programmes, cursorMs))
    }
    val focusedDetail = rememberFocusedDetail(epgVm, cleanName, activeProgramme, nowMs, expanded)
    val catchupIds = remember(programmes, channel.catchup, channel.catchupDays, nowMs) {
        if (!channel.catchup) emptySet()
        else programmes.filter { epgVm.canCatchup(channel, it, nowMs) }.mapTo(HashSet()) { it.id }
    }
    val layoutDirection = LocalLayoutDirection.current

    Row(
        modifier = Modifier.fillMaxWidth().height(monoRowHeight(expanded)),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoChannelLogoCell(channel, cleanName, quality, isFavorite, focused = expanded)
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .keyHint(guideHint(activeProgramme, nowMs, archived = activeProgramme?.id in catchupIds))
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused(monoProgrammeAt(programmes, cursorMs))
                }
                .monoRowKeys(
                    layoutDirection = layoutDirection,
                    programmes = { programmes },
                    cursorMs = cursorMs,
                    getOkDown = { okDown },
                    setOkDown = { okDown = it },
                    onStepRow = onStepRow,
                    onStepTime = { dir -> onStepTime(programmes, dir) },
                    onBackToRail = onBackToRail,
                    onOk = onOk,
                    onMenu = onMenu,
                    onDetails = onDetails,
                )
                .focusable(),
        ) {
            MonoProgrammeStripCanvas(
                programmes = programmes,
                channelName = cleanName,
                windowStart = windowStart,
                windowEnd = windowEnd,
                nowMs = nowMs,
                ppm = ppm,
                focusTime = if (expanded) cursorMs else null,
                focusedDetail = focusedDetail,
                catchupIds = catchupIds,
                recordingStarts = recordingStarts,
                reminderStarts = reminderStarts,
                scrollPx = scrollPx,
            )
        }
    }
}

/** What OK does on [programme], by the rule of the grid's own OK; null is a gap in the guide. */
internal fun guideHint(programme: EpgProgrammeEntity?, nowMs: Long, archived: Boolean): MonoHint = when {
    programme != null && programme.stopMs <= nowMs && archived -> MonoHint.CATCH_UP
    programme != null && programme.startMs > nowMs -> MonoHint.REMIND
    else -> MonoHint.WATCH
}

@Composable
private fun rememberFocusedDetail(
    epgVm: EpgViewModel,
    cleanName: String,
    activeProgramme: EpgProgrammeEntity?,
    nowMs: Long,
    expanded: Boolean,
): MonoFocusedDetail? {
    val fullSynopsis by produceState<String?>(activeProgramme?.description, activeProgramme?.id, expanded) {
        if (!expanded || activeProgramme == null) {
            value = null
            return@produceState
        }
        value = activeProgramme.description
            ?: activeProgramme.id.takeIf { it > 0 }?.let { epgVm.programmeFull(it)?.description }
    }
    if (!expanded) return null
    val leftMin = activeProgramme
        ?.takeIf { nowMs in it.startMs until it.stopMs }
        ?.let { programmeMinutesRemaining(it.stopMs, nowMs) }
        ?.takeIf { it > 0 }
    return MonoFocusedDetail(
        channelName = cleanName,
        liveBadge = stringResource(R.string.player_live),
        minutesLeft = leftMin?.let { timeLeftText(it) },
        synopsis = fullSynopsis,
    )
}

@Composable
private fun MonoChannelLogoCell(
    channel: ChannelEntity,
    cleanName: String,
    quality: String?,
    isFavorite: Boolean,
    focused: Boolean,
) {
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.small
    val bg = if (focused) colors.focusFill else colors.surface
    val fg = if (focused) colors.onFocus else colors.onBackground
    val heartTint = if (focused) colors.onFocus else colors.accent
    val logoSize = if (focused) 44.dp else 36.dp
    val logoHeight = if (focused) 38.dp else 30.dp
    Row(
        Modifier
            .width(MonoLiveMetrics.LogoColumnWidth)
            .fillMaxHeight()
            .clip(shape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogoTile(
            logoUrl = channel.displayLogoUrl,
            modifier = Modifier.size(logoSize, logoHeight),
            fill = Color.Transparent,
            surface = bg,
        ) {
            OwnTVIcon(
                icon = OwnTVIcon.LIVE_TV,
                tint = if (focused) colors.onFocusMuted else colors.onSurfaceMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        MonoText(
            text = cleanName,
            style = MonoThemeTokens.typography.cardTitle.copy(
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = if (focused) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
        if (quality != null) MonoTechBadge(quality, onFocusFill = focused)
        if (isFavorite) {
            OwnTVIcon(
                icon = OwnTVIcon.FAVORITE,
                tint = heartTint,
                filled = true,
                modifier = Modifier.size(if (focused) 12.dp else 11.dp),
            )
        }
    }
}

private fun Modifier.monoRowKeys(
    layoutDirection: LayoutDirection,
    programmes: () -> List<EpgProgrammeEntity>,
    cursorMs: Long,
    getOkDown: () -> Boolean,
    setOkDown: (Boolean) -> Unit,
    onStepRow: (Int) -> Boolean,
    onStepTime: (Int) -> Unit,
    onBackToRail: () -> Unit,
    onOk: (EpgProgrammeEntity?) -> Unit,
    onMenu: (EpgProgrammeEntity?) -> Unit,
    onDetails: (EpgProgrammeEntity?) -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    val progs = programmes()
    val down = e.type == KeyEventType.KeyDown
    when (e.key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
            val repeat = e.nativeKeyEvent.repeatCount
            if (down && repeat == 0) setOkDown(true)
            else if (down && getOkDown()) { setOkDown(false); onMenu(monoProgrammeAt(progs, cursorMs)) }
            else if (!down && getOkDown()) { setOkDown(false); onOk(monoProgrammeAt(progs, cursorMs)) }
            true
        }
        Key.Menu -> { if (down) onMenu(monoProgrammeAt(progs, cursorMs)); true }
        Key.Info -> { if (down) onDetails(monoProgrammeAt(progs, cursorMs)); true }
        Key.DirectionUp -> if (down) onStepRow(-1) else true
        Key.DirectionDown -> if (down) onStepRow(+1) else true
        else -> when (e.key.horizontalDirection(layoutDirection)) {
            HorizontalDirection.END -> { if (down) onStepTime(+1); true }
            HorizontalDirection.START -> {
                if (down) {
                    val place = LiveSteps.placeOf(cursorMs, monoProgrammeAt(progs, cursorMs), System.currentTimeMillis())
                    if (LiveSteps.onStart(place) == LiveExit.STEP_BACK) onStepTime(-1) else onBackToRail()
                }
                true
            }
            null -> false
        }
    }
}
