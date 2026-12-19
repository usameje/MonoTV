package tv.own.owntv.features.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.GuideCandidate
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.arranged
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.mono.MonoInlineSearchField
import tv.own.owntv.ui.components.mono.MonoMenuGroupLabel
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPopupHost
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.MonoPopupOptionRow
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatChannelLabel
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.text.NumberFormat
import kotlin.math.abs

/** Live TV long-press channel context menu in near-opaque [MonoMenuPopupHost]. */
@Composable
internal fun ChannelContextMenu(
    channel: ChannelEntity,
    showNumber: Boolean,
    title: String,
    subtitle: String?,
    isFavorite: Boolean,
    canMove: Boolean,
    isHistory: Boolean,
    epgMatchManual: Boolean,
    epgShiftMinutes: Int?,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onHide: () -> Unit,
    onMatchEpg: () -> Unit,
    onEpgOffset: () -> Unit,
    onCatchup: () -> Unit,
    hasGuide: Boolean,
    isRecording: Boolean,
    onRecord: () -> Unit,
    onScheduleRecord: () -> Unit,
    onPlayExternal: () -> Unit,
    onAddToMultiview: (() -> Unit)?,
    onMove: () -> Unit,
    onMoveToCategory: () -> Unit,
    onRemoveFromHistory: () -> Unit,
    onRemoveFromCategory: (() -> Unit)?,
    onDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val catchupValue = channel.catchupDays.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.settings_epg_guide_days_value, it, it).westernDigits() }
    val matchValue = if (epgMatchManual) stringResource(R.string.settings_manual) else stringResource(R.string.settings_auto)
    val offsetValue = epgShiftMinutes?.let { liveEpgShiftLabel(it) } ?: stringResource(R.string.content_epg_offset_global_short)
    val actions = buildChannelMenuActions(
        channel, isFavorite, canMove, isHistory, hasGuide, isRecording,
        onDetails, onCatchup, onRecord, onScheduleRecord, onAddToMultiview, onPlayExternal,
        onToggleFavorite, onRename, onHide, onRemoveFromHistory, onMatchEpg, onEpgOffset,
        onMove, onMoveToCategory, onRemoveFromCategory,
    )
    val values = mapOf("catchup" to catchupValue, "match_epg" to matchValue, "epg_offset" to offsetValue)
    val locale = Locale.current.platformLocale
    val groupLabels = listOf(
        R.string.content_menu_group_watch,
        R.string.content_menu_group_channel,
        R.string.content_menu_group_guide_data,
        R.string.content_menu_group_organise,
        R.string.content_menu_group_details,
    ).map { stringResource(it).uppercase(locale) }

    MonoMenuPopupHost(width = 360.dp, onDismiss = onDismiss, alignment = Alignment.CenterEnd) {
        MonoMenuHeader(
            title = formatChannelLabel(channel.number, showNumber, ProviderTags.parse(title).name),
            subtitle = subtitle,
            leading = { LivePlate(channel.displayLogoUrl, 44.dp, 32.dp, radius = 6.dp) },
        )
        val menu = arranged(ContentMenu.LIVE, actions)
        var previousGroup: Int? = null
        menu.actions.forEachIndexed { index, action ->
            if (menu.headings && action.group != previousGroup) MonoMenuGroupLabel(groupLabels[action.group])
            previousGroup = action.group
            MonoMenuItem(
                text = action.label,
                icon = action.icon,
                iconFilled = action.icon == OwnTVIcon.REC,
                value = values[action.key],
                onClick = action.onClick,
                modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
            )
        }
    }
}

@Composable
private fun buildChannelMenuActions(
    channel: ChannelEntity,
    isFavorite: Boolean,
    canMove: Boolean,
    isHistory: Boolean,
    hasGuide: Boolean,
    isRecording: Boolean,
    onDetails: () -> Unit,
    onCatchup: () -> Unit,
    onRecord: () -> Unit,
    onScheduleRecord: () -> Unit,
    onAddToMultiview: (() -> Unit)?,
    onPlayExternal: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onHide: () -> Unit,
    onRemoveFromHistory: () -> Unit,
    onMatchEpg: () -> Unit,
    onEpgOffset: () -> Unit,
    onMove: () -> Unit,
    onMoveToCategory: () -> Unit,
    onRemoveFromCategory: (() -> Unit)?,
): List<MenuAction> = buildList {
    val watch = 0; val chan = 1; val guide = 2; val organise = 3; val details = 4
    add(MenuAction("programme_details", stringResource(R.string.content_programme_details), OwnTVIcon.INFO, group = details, onClick = onDetails))
    if (channel.catchup) add(MenuAction("catchup", stringResource(if (hasGuide) R.string.content_channel_archive else R.string.content_catchup), OwnTVIcon.REWIND, group = watch, onClick = onCatchup))
    add(MenuAction("record", stringResource(if (isRecording) R.string.recording_stop else R.string.recording_record), OwnTVIcon.REC, group = watch, onClick = onRecord))
    add(MenuAction("schedule_record", stringResource(R.string.recording_schedule), OwnTVIcon.CLOCK, group = watch, onClick = onScheduleRecord))
    if (onAddToMultiview != null) add(MenuAction("add_to_multiview", stringResource(R.string.multiview_add_to), OwnTVIcon.MULTIVIEW, group = watch, onClick = onAddToMultiview))
    add(MenuAction("play_external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = watch, onClick = onPlayExternal))
    add(MenuAction("favourite", stringResource(if (isFavorite) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = chan, onClick = onToggleFavorite))
    add(MenuAction("rename", stringResource(R.string.content_rename), OwnTVIcon.PENCIL, group = chan, onClick = onRename))
    add(MenuAction("hide", stringResource(R.string.content_hide_channel), OwnTVIcon.EYE_OFF, group = chan, onClick = onHide))
    if (isHistory) add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = chan, onClick = onRemoveFromHistory))
    add(MenuAction("match_epg", stringResource(R.string.content_match_epg), OwnTVIcon.EPG, group = guide, onClick = onMatchEpg))
    add(MenuAction("epg_offset", stringResource(R.string.content_epg_time_offset), OwnTVIcon.CLOCK, group = guide, onClick = onEpgOffset))
    if (canMove) {
        add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = organise, onClick = onMove))
        add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = organise, onClick = onMoveToCategory))
    }
    if (onRemoveFromCategory != null) add(MenuAction("remove_from_category", stringResource(R.string.content_remove_from_category), OwnTVIcon.CLOSE, group = organise, onClick = onRemoveFromCategory))
}

@Composable
private fun formatCatchupTime(startMs: Long, stopMs: Long, formatTime: (Long) -> String): String {
    val formatDay = rememberBestDateFormatter("EEE")
    return stringResource(R.string.content_live_day_time_range, formatDay(startMs), formatTime(startMs), formatTime(stopMs)).westernDigits()
}

/** Catch-up archive picker built on near-opaque [MonoPopupDialog]. */
@Composable
internal fun CatchupDialog(
    channelName: String,
    loadProgrammes: suspend () -> List<EpgProgrammeEntity>,
    onPick: (EpgProgrammeEntity) -> Unit,
    jumpOffsetsSec: List<Int>,
    jumpWindowSec: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val formatTime = rememberSystemTimeFormatter()
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val list by produceState<List<EpgProgrammeEntity>?>(initialValue = null) {
        value = runCatching { loadProgrammes() }.getOrDefault(emptyList())
    }
    var manualTime by remember { mutableStateOf(false) }
    if (manualTime) {
        CatchupManualTimeDialog(jumpWindowSec, { manualTime = false; onJump(it) }) { manualTime = false }
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(list) {
        if (list == null || (list!!.isEmpty() && jumpOffsetsSec.isEmpty())) return@LaunchedEffect
        delay(60); runCatching { firstFocus.requestFocus() }
    }
    val noGuide = list?.isEmpty() == true && jumpOffsetsSec.isNotEmpty()
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_catchup_title, channelName),
        body = stringResource(if (noGuide) R.string.content_catchup_jump_prompt else R.string.content_catchup_prompt),
        width = 520.dp,
        scroll = false,
        buttons = { PillButton(stringResource(R.string.content_close), onClick = onDismiss) },
    ) {
        when (val progs = list) {
            null -> Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 24) }
            else -> if (progs.isEmpty()) {
                if (jumpOffsetsSec.isNotEmpty()) {
                    CatchupJumpRows(jumpOffsetsSec, firstFocus, onJump, Modifier.fillMaxWidth().weight(1f, fill = false), onChooseExact = { manualTime = true })
                } else {
                    MonoText(stringResource(R.string.content_catchup_empty), style = MonoThemeTokens.typography.body, color = MonoThemeTokens.colors.onSurfaceMuted)
                }
            } else {
                val listState = rememberLazyListState()
                var targetIndex by remember(progs) { mutableIntStateOf(0) }
                var focusedIndex by remember(progs) { mutableIntStateOf(0) }
                var listFocused by remember { mutableStateOf(false) }
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .onFocusChanged { listFocused = it.hasFocus }
                        .chNavPaging(
                            enabled = chNavEnabled,
                            upSkip = chNavUpSkip,
                            downSkip = chNavDownSkip,
                            isFocused = { listFocused },
                            lastIndex = { progs.lastIndex },
                            currentTargetIndex = { focusedIndex },
                            onJumpToIndex = { idx ->
                                targetIndex = idx; scope.jumpLazyListTo(listState, idx) { firstFocus.requestFocus() }
                            },
                        ),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
                ) {
                    itemsIndexed(progs, key = { _, p -> p.id }, contentType = { _, _ -> "catchup_programme" }) { index, p ->
                        MonoPopupOptionRow(
                            title = p.title,
                            subtitle = formatCatchupTime(p.startMs, p.stopMs, formatTime),
                            icon = OwnTVIcon.CATCHUP,
                            onClick = { onPick(p) },
                            modifier = Modifier
                                .onFocusChanged { if (it.isFocused) focusedIndex = index }
                                .then(if (index == targetIndex) Modifier.focusRequester(firstFocus) else Modifier),
                        )
                    }
                }
            }
        }
    }
}

/** Manual EPG channel matcher dialog shared by Live TV and Guide. */
@Composable
internal fun EpgMatchDialog(
    channelName: String,
    currentMatch: String?,
    loadChannels: suspend (String) -> List<GuideCandidate>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val results by produceState<List<GuideCandidate>?>(initialValue = null, query) {
        delay(250)
        value = runCatching { loadChannels(query) }.getOrDefault(emptyList())
    }
    val firstItemFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val buttonsFocus = remember { FocusRequester() }
    var didInitialFocus by remember { mutableStateOf(false) }
    LaunchedEffect(results) {
        if (didInitialFocus || results == null) return@LaunchedEffect
        didInitialFocus = true; delay(60)
        if (results!!.isNotEmpty()) runCatching { firstItemFocus.requestFocus() } else runCatching { searchFocus.requestFocus() }
    }
    val subtitle = if (currentMatch != null) {
        stringResource(R.string.content_epg_match_prompt_current, channelName, currentMatch)
    } else {
        stringResource(R.string.content_epg_match_prompt, channelName)
    }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_match_epg),
        body = subtitle,
        width = 520.dp,
        scroll = false,
        buttons = {
            if (currentMatch != null) {
                PillButton(stringResource(R.string.content_clear_match), onClick = onClear, modifier = Modifier.focusRequester(buttonsFocus))
            }
            PillButton(
                stringResource(R.string.content_close),
                onClick = onDismiss,
                primary = true,
                modifier = if (currentMatch == null) Modifier.focusRequester(buttonsFocus) else Modifier,
            )
        },
    ) {
        BackHandler { onDismiss() }
        MonoInlineSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(R.string.content_search_guide_channels).trimEnd('…'),
            modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
        )
        Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
        val list = results
        when {
            list == null -> Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 24) }
            list.isEmpty() -> MonoText(
                text = if (query.isBlank()) stringResource(R.string.content_no_epg_data) else stringResource(R.string.content_no_guide_channels, query),
                style = MonoThemeTokens.typography.body,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                modifier = Modifier.padding(vertical = MonoThemeTokens.spacing.sm),
            )
            else -> LazyColumn(
                Modifier.fillMaxWidth().height(230.dp).onPreviewKeyEvent { e ->
                    if (e.key == Key.DirectionRight) {
                        if (e.type == KeyEventType.KeyDown) runCatching { buttonsFocus.requestFocus() }
                        true
                    } else false
                },
            ) {
                items(list, key = { it.epgChannelId }, contentType = { "epg_candidate" }) { epg ->
                    MonoMenuItem(
                        text = epg.displayName ?: epg.epgChannelId,
                        value = epg.epgChannelId.takeIf { epg.displayName != null },
                        checked = epg.epgChannelId == currentMatch,
                        onClick = { onPick(epg.epgChannelId) },
                        modifier = if (epg == list.first()) Modifier.focusRequester(firstItemFocus) else Modifier,
                    )
                }
            }
        }
    }
}

/** Per-channel EPG time offset stepper dialog shared by Live TV and Guide. */
@Composable
internal fun EpgOffsetDialog(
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
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_epg_time_offset),
        body = stringResource(R.string.content_epg_offset_channel_description, channelName),
        width = 480.dp,
        buttons = {
            if (currentMinutes != null) {
                PillButton(stringResource(R.string.content_epg_offset_use_global), onClick = { onSet(null); onDismiss() })
            }
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss)
            PillButton(stringResource(R.string.common_done), onClick = { onSet(minutes); onDismiss() }, primary = true)
        },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(60.dp)
                .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.card)
                .focusRequester(valueFocus)
                .onPreviewKeyEvent { e ->
                    val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                    if (d != 0 && e.type == KeyEventType.KeyDown) minutes = (minutes + d * 30).coerceIn(-12 * 60, 14 * 60)
                    d != 0
                }
                .combinedClickable(interactionSource = interaction, indication = null) { onSet(minutes); onDismiss() }
                .padding(horizontal = spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val arrowFg = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
            OwnTVIcon(OwnTVIcon.CHEVRON, arrowFg, Modifier.size(18.dp).graphicsLayer { rotationZ = 180f })
            MonoText(
                text = liveEpgShiftLabel(minutes),
                style = MonoThemeTokens.typography.title.copy(fontFeatureSettings = "tnum"),
                color = if (focused) colors.onFocus else colors.accent,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            OwnTVIcon(OwnTVIcon.CHEVRON, arrowFg, Modifier.size(18.dp))
        }
        MonoText(
            text = stringResource(
                if (currentMinutes == null) R.string.content_epg_offset_following_global else R.string.content_epg_offset_channel_only,
                liveEpgShiftLabel(globalMinutes),
            ).westernDigits(),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.padding(top = spacing.sm),
        )
    }
}

@Composable
internal fun reminderLeadText(minutes: Int): String =
    if (minutes == 0) stringResource(R.string.settings_reminder_at_start)
    else stringResource(R.string.content_remind_before, stringResource(R.string.player_duration_minutes, minutes)).westernDigits()

@Composable
internal fun liveEpgShiftLabel(minutes: Int): String {
    if (minutes == 0) return stringResource(R.string.common_off)
    val locale = LocalConfiguration.current.locales[0] ?: java.util.Locale.US
    val number = NumberFormat.getIntegerInstance(locale)
    val sign = if (minutes < 0) "−" else "+"
    val absolute = abs(minutes)
    val hours = absolute / 60
    val remainder = absolute % 60
    return when {
        hours == 0 -> stringResource(R.string.content_epg_shift_minutes, sign, number.format(remainder))
        remainder == 0 -> stringResource(R.string.content_epg_shift_hours, sign, number.format(hours))
        else -> stringResource(R.string.content_epg_shift_hours_minutes, sign, number.format(hours), number.format(remainder))
    }.westernDigits()
}
