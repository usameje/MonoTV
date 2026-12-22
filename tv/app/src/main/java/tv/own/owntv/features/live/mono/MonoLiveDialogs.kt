package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.GuideCandidate
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.MonoInlineSearchField
import tv.own.owntv.ui.components.mono.MonoMenuChoiceRow
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.MonoPopupOptionRow
import tv.own.owntv.ui.components.mono.MonoToast
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.core.live.GuidePlausibility
import tv.own.owntv.ui.shared.epg.ageText
import tv.own.owntv.ui.shared.epg.isolated

private const val DAY_MS = 24L * 60L * 60_000L

/** Compact near-opaque channel filter dialog triggered by the rail's top search button. */
@Composable
internal fun MonoLiveFilterDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { fieldFocus.requestFocus() } }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.common_search),
        width = 480.dp,
        buttons = {
            if (query.isNotEmpty()) {
                PillButton(stringResource(R.string.live_clear_filter), onClick = { onQueryChange(""); onDismiss() }, primary = false)
            }
            PillButton(stringResource(R.string.common_done), onClick = onDismiss, primary = true)
        },
    ) {
        MonoInlineSearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(R.string.live_filter_channels),
            modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
        )
    }
}

/** Compact full-day programme schedule + details sheet for one channel. */
@Composable
internal fun MonoProgrammeDaySheet(
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    initialDayMs: Long,
    nowMs: Long,
    onWatchChannel: () -> Unit,
    onWatchFromStart: (EpgProgrammeEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    // The sheet is a window of its own, so its messages show in it.
    val toast = rememberInAppToast()
    val actions = rememberDayActions(epgVm, channel, toast)
    var asking by remember { mutableStateOf<EpgProgrammeEntity?>(null) }
    val cleanName = LocalChannelNames.current.of(channel).name
    val dayOffsets = remember { listOf(-1, 0, 1, 2) }
    val todayStart = remember(nowMs) { monoDayStartMs(nowMs, 0) }
    var selectedOffset by remember(initialDayMs) {
        val diff = ((initialDayMs - todayStart) / DAY_MS).toInt().coerceIn(-1, 2)
        mutableIntStateOf(dayOffsets.indexOf(diff).coerceAtLeast(1))
    }
    val dayStart = monoDayStartMs(nowMs, dayOffsets[selectedOffset])
    val programmes by produceState<List<EpgProgrammeEntity>?>(null, channel.id, dayStart) {
        value = runCatching { epgVm.dayProgrammes(channel, dayStart, dayStart + DAY_MS).filter(GuidePlausibility::believable) }.getOrDefault(emptyList())
    }
    val formatDay = rememberBestDateFormatter("EEEd")
    val dayLabels = dayOffsets.map { off ->
        when (off) {
            -1 -> stringResource(R.string.content_epg_yesterday)
            0 -> stringResource(R.string.content_epg_today)
            1 -> stringResource(R.string.content_epg_tomorrow)
            else -> formatDay(monoDayStartMs(nowMs, off)).westernDigits()
        }
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(programmes != null) { delay(60); runCatching { firstFocus.requestFocus() } }

    MonoPopupDialog(
        onDismiss = onDismiss,
        title = cleanName,
        body = stringResource(R.string.content_programme_details),
        width = 620.dp,
        scroll = false,
        overlay = { MonoToast(toast) },
        buttons = {
            PillButton(stringResource(R.string.content_epg_watch_channel), onClick = { onDismiss(); onWatchChannel() }, primary = true)
            PillButton(stringResource(R.string.content_close), onClick = onDismiss, primary = false)
        },
    ) {
        MonoMenuChoiceRow(
            options = dayLabels,
            selected = selectedOffset,
            onSelect = { selectedOffset = it },
            focusRequester = if (programmes.isNullOrEmpty()) firstFocus else null,
        )
        Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
        MonoDayProgrammeList(
            epgVm = epgVm,
            channel = channel,
            programmes = programmes,
            nowMs = nowMs,
            firstFocus = firstFocus,
            onWatchChannel = { onDismiss(); onWatchChannel() },
            onWatchFromStart = { p -> onDismiss(); onWatchFromStart(p) },
            onToggleReminder = actions::toggleReminder,
            onAsk = { asking = it },
            modifier = Modifier.fillMaxWidth().height(270.dp),
        )
    }
    asking?.let { p -> DayProgrammePanel(epgVm, channel, p, actions, onDismiss = { asking = null }) }
}

@Composable
private fun MonoDayProgrammeList(
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programmes: List<EpgProgrammeEntity>?,
    nowMs: Long,
    firstFocus: FocusRequester,
    onWatchChannel: () -> Unit,
    onWatchFromStart: (EpgProgrammeEntity) -> Unit,
    onToggleReminder: (EpgProgrammeEntity) -> Unit,
    onAsk: (EpgProgrammeEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val formatTime = rememberSystemTimeFormatter()
    val colors = MonoThemeTokens.colors
    when {
        programmes == null -> Box(modifier, contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 24) }
        programmes.isEmpty() -> Box(modifier, contentAlignment = Alignment.Center) {
            MonoText(
                text = stringResource(R.string.content_epg_no_programme),
                style = MonoThemeTokens.typography.body,
                color = colors.onSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        else -> {
            val activeIdx = remember(programmes, nowMs) {
                programmes.indexOfFirst { nowMs in it.startMs until it.stopMs }.coerceAtLeast(0)
            }
            LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(programmes, key = { i, p -> "${p.id}_${p.startMs}_$i" }, contentType = { _, _ -> "day_prog" }) { idx, p ->
                    val range = formatTimeRangeLtr(formatTime(p.startMs), formatTime(p.stopMs))
                    val sub = listOfNotNull(range, ageText(p.rating), p.description?.takeIf { it.isNotBlank() }?.let(::isolated)).joinToString(" · ")
                    val isNow = nowMs in p.startMs until p.stopMs
                    val canReplay = p.stopMs <= nowMs && epgVm.canCatchup(channel, p, nowMs)
                    val icon = when {
                        isNow -> OwnTVIcon.PLAY
                        canReplay -> OwnTVIcon.REWIND
                        p.startMs > nowMs -> OwnTVIcon.BELL
                        else -> OwnTVIcon.CLOCK
                    }
                    MonoPopupOptionRow(
                        title = p.title,
                        subtitle = sub,
                        icon = icon,
                        checked = isNow,
                        onClick = {
                            when (dayOkAction(p.startMs, p.stopMs, nowMs, canReplay, epgVm.canRecord(channel, p, nowMs))) {
                                DayOkAction.WATCH -> onWatchChannel()
                                DayOkAction.REPLAY -> onWatchFromStart(p)
                                DayOkAction.ASK -> onAsk(p)
                                DayOkAction.TOGGLE_REMINDER -> onToggleReminder(p)
                            }
                        },
                        modifier = if (idx == activeIdx) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }
            }
        }
    }
}

/** Near-opaque Mono EPG manual match picker dialog (zero `StageColors` / tv-material `Text`). */
@Composable
internal fun MonoEpgMatchDialog(
    channelName: String,
    currentMatch: String?,
    loadChannels: suspend (String) -> List<GuideCandidate>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val results by produceState<List<GuideCandidate>?>(null, query) {
        delay(220)
        value = runCatching { loadChannels(query) }.getOrDefault(emptyList())
    }
    val searchFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(results) {
        if (focusedOnce || results == null) return@LaunchedEffect
        focusedOnce = true
        delay(60)
        if (results!!.isNotEmpty()) runCatching { firstFocus.requestFocus() }
        else runCatching { searchFocus.requestFocus() }
    }
    val prompt = if (currentMatch != null) {
        stringResource(R.string.content_epg_match_prompt_current, channelName, currentMatch)
    } else {
        stringResource(R.string.content_epg_match_prompt, channelName)
    }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_match_epg),
        body = prompt,
        width = 560.dp,
        scroll = false,
        buttons = {
            if (currentMatch != null) {
                PillButton(stringResource(R.string.content_clear_match), onClick = onClear, primary = false)
            }
            PillButton(stringResource(R.string.content_close), onClick = onDismiss, primary = true)
        },
    ) {
        MonoInlineSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(R.string.content_search_guide_channels).trimEnd('…'),
            modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
        )
        Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
        val list = results
        when {
            list == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 24) }
            list.isEmpty() -> MonoText(
                text = if (query.isBlank()) stringResource(R.string.content_no_epg_data) else stringResource(R.string.content_no_guide_channels, query),
                style = MonoThemeTokens.typography.body,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            else -> LazyColumn(Modifier.fillMaxWidth().height(250.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(list, key = { _, it -> it.epgChannelId }, contentType = { _, _ -> "epg_cand" }) { idx, epg ->
                    MonoPopupOptionRow(
                        title = epg.displayName ?: epg.epgChannelId,
                        subtitle = epg.epgChannelId.takeIf { epg.displayName != null },
                        checked = epg.epgChannelId == currentMatch,
                        onClick = { onPick(epg.epgChannelId) },
                        modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }
            }
        }
    }
}

/** Near-opaque Mono per-channel EPG offset stepper dialog (-12h .. +14h in 30-min steps). */
@Composable
internal fun MonoEpgOffsetDialog(
    channelName: String,
    currentMinutes: Int?,
    globalMinutes: Int,
    onSet: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember { mutableIntStateOf(currentMinutes ?: globalMinutes) }
    val valueFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { valueFocus.requestFocus() } }
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_epg_time_offset),
        body = stringResource(R.string.content_epg_offset_channel_description, channelName),
        width = 520.dp,
        buttons = {
            if (currentMinutes != null) {
                PillButton(stringResource(R.string.content_epg_offset_use_global), onClick = { onSet(null); onDismiss() }, primary = false)
            }
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false)
            PillButton(stringResource(R.string.common_done), onClick = { onSet(minutes); onDismiss() }, primary = true)
        },
    ) {
        val bg = if (focused) colors.focusFill else colors.surfaceVariant
        val fg = if (focused) colors.onFocus else colors.accent
        val chevron = if (focused) colors.onFocus else colors.onSurfaceMuted
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(bg, MonoThemeTokens.shapes.medium)
                .focusRequester(valueFocus)
                .onPreviewKeyEvent { e ->
                    val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                    if (d != 0 && e.type == KeyEventType.KeyDown) minutes = (minutes + d * 30).coerceIn(-12 * 60, 14 * 60)
                    d != 0
                }
                .combinedClickable(interactionSource = interaction, indication = null) { onSet(minutes); onDismiss() }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnTVIcon(OwnTVIcon.CHEVRON, chevron, Modifier.size(18.dp).graphicsLayer { rotationZ = 180f })
            MonoText(
                text = liveEpgShiftLabel(minutes).westernDigits(),
                style = MonoThemeTokens.typography.title,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            OwnTVIcon(OwnTVIcon.CHEVRON, chevron, Modifier.size(18.dp))
        }
        MonoText(
            text = stringResource(
                if (currentMinutes == null) R.string.content_epg_offset_following_global else R.string.content_epg_offset_channel_only,
                liveEpgShiftLabel(globalMinutes).westernDigits(),
            ),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = MonoThemeTokens.spacing.sm),
        )
    }
}
