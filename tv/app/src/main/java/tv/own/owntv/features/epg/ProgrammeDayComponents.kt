package tv.own.owntv.features.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.live.LivePlate
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.MonoKeyHints
import tv.own.owntv.ui.components.mono.MonoLiveBadge
import tv.own.owntv.ui.components.mono.MonoProgressBar
import tv.own.owntv.ui.components.mono.MonoTagChip
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatChannelLabel
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal sealed interface DayPageLine {
    data class Heading(val text: String) : DayPageLine
    data class Programme(val index: Int) : DayPageLine
}

@Composable
internal fun DayPageHeader(channel: ChannelEntity, showNumber: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
        LivePlate(channel.displayLogoUrl, 52.dp, 36.dp, radius = 8.dp)
        Column(Modifier.weight(1f)) {
            MonoText(
                text = formatChannelLabel(channel.number, showNumber, ProviderTags.parse(channel.name).name),
                style = MonoThemeTokens.typography.title,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            MonoText(
                text = stringResource(R.string.content_programme_details),
                style = MonoThemeTokens.typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun DayPagePanel(
    days: List<Int>,
    day: Int,
    today: Long,
    focused: Boolean,
    dayStartAt: (Long, Int) -> Long,
    newestDay: Int,
    dayMs: Long,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val todayLabel = stringResource(R.string.content_epg_today)
    val yesterdayLabel = stringResource(R.string.content_epg_yesterday)
    val tomorrowLabel = stringResource(R.string.content_epg_tomorrow)
    val weekdayDate = rememberBestDateFormatter("EEEd")
    val state = rememberLazyListState()
    LaunchedEffect(day, days) { runCatching { state.animateScrollToItem((days.indexOf(day) - 3).coerceAtLeast(0)) } }
    LazyColumn(state = state, modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs), contentPadding = PaddingValues(bottom = 48.dp)) {
        items(days.size, key = { days[it] }, contentType = { "day" }) { i ->
            val d = days[i]
            val chosen = d == day
            val bg = when {
                chosen && focused -> colors.focusFill
                chosen -> colors.surfaceVariant
                else -> colors.surface
            }
            val fg = when {
                chosen && focused -> colors.onFocus
                chosen -> colors.accent
                else -> colors.onSurfaceMuted
            }
            val label = when (d) {
                0 -> todayLabel
                -1 -> yesterdayLabel
                newestDay -> tomorrowLabel
                else -> weekdayDate(dayStartAt(today, d) + dayMs / 2).westernDigits()
            }
            Box(Modifier.fillMaxWidth().background(bg, MonoThemeTokens.shapes.medium).padding(horizontal = spacing.md, vertical = spacing.sm)) {
                MonoText(label, style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            }
        }
    }
}

@Composable
internal fun DayProgrammeList(
    loaded: List<EpgProgrammeEntity>?,
    list: List<EpgProgrammeEntity>,
    lines: List<DayPageLine>,
    listState: LazyListState,
    vm: EpgViewModel,
    channel: ChannelEntity,
    now: Long,
    index: Int,
    onDays: Boolean,
    inActions: Boolean,
    action: Int,
    onActions: (count: Int, run: (Int) -> Boolean) -> Unit,
    onWatch: () -> Unit,
    onPlayFromStart: (EpgProgrammeEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val locale = Locale.current.platformLocale
    Box(modifier) {
        when {
            loaded == null -> OwnTVSpinner(sizeDp = 28, modifier = Modifier.align(Alignment.Center))
            list.isEmpty() -> MonoText(
                text = stringResource(R.string.content_epg_no_programme),
                style = MonoThemeTokens.typography.body,
                color = colors.onSurfaceMuted,
                modifier = Modifier.align(Alignment.Center),
            )
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 120.dp)) {
                items(
                    count = lines.size,
                    key = { i -> lines[i].let { if (it is DayPageLine.Programme) "p${it.index}-${list[it.index].startMs}" else "h$i" } },
                    contentType = { i -> if (lines[i] is DayPageLine.Heading) "heading" else "programme" },
                ) { i ->
                    when (val line = lines[i]) {
                        is DayPageLine.Heading -> MonoText(
                            text = line.text.uppercase(locale),
                            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurfaceMuted,
                            modifier = Modifier.padding(start = spacing.xs, top = spacing.md, bottom = spacing.xs),
                        )
                        is DayPageLine.Programme -> {
                            val p = list[line.index]
                            if (line.index == index && !onDays) {
                                OpenProgrammeCard(vm, channel, p, now, inActions, action, onActions, onWatch) { onPlayFromStart(p) }
                            } else {
                                ProgrammeLineRow(p, now, highlighted = line.index == index)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgrammeLineRow(p: EpgProgrammeEntity, now: Long, highlighted: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val formatTime = rememberSystemTimeFormatter()
    val time = programmeTime(p, now)
    val titleColor = if (time == ProgrammeTime.PAST) colors.onSurfaceMuted else colors.onBackground
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(if (time == ProgrammeTime.NOW) colors.surfaceVariant else Color.Transparent, MonoThemeTokens.shapes.medium)
            .then(if (highlighted) Modifier.border(2.dp, colors.accent.copy(alpha = 0.6f), MonoThemeTokens.shapes.medium) else Modifier)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(Modifier.width(68.dp)) {
            MonoText(formatTime(p.startMs).westernDigits(), style = typography.label.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Ltr)
            MonoText(formatTime(p.stopMs).westernDigits(), style = typography.meta.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceMuted.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Ltr)
        }
        Column(Modifier.weight(1f)) {
            MonoText(p.title, style = typography.label, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            p.description?.takeIf { it.isNotBlank() }?.let {
                MonoText(it, style = typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            }
            if (time == ProgrammeTime.NOW) MonoProgressBar(programmeProgress(p.startMs, p.stopMs, now), Modifier.width(200.dp).padding(top = spacing.xs))
        }
        if (time == ProgrammeTime.NOW) MonoLiveBadge(stringResource(R.string.player_live))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpenProgrammeCard(
    vm: EpgViewModel,
    channel: ChannelEntity,
    p: EpgProgrammeEntity,
    now: Long,
    inActions: Boolean,
    action: Int,
    onActions: (count: Int, run: (Int) -> Boolean) -> Unit,
    onWatch: () -> Unit,
    onPlayFromStart: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val formatTime = rememberSystemTimeFormatter()
    val time = programmeTime(p, now)
    val actions = guideProgrammeActions(vm, channel, p, now, onWatch = onWatch, onPlayFromStart = onPlayFromStart, onPickEpg = {}, onEpgOffset = {}, autoMatch = false)
    val buttons = pageActions(time).map { kind ->
        when (kind) {
            PageAction.WATCH -> Triple(stringResource(R.string.content_epg_watch_channel), true, actions.onWatchChannel)
            PageAction.WATCH_FROM_START -> Triple(stringResource(R.string.content_epg_watch_start), actions.onWatchFromStart != null, { actions.onWatchFromStart?.invoke(); Unit })
            PageAction.RECORD -> Triple(actions.recordLabel, actions.onRecord != null, { actions.onRecord?.invoke(); Unit })
            PageAction.RECORD_SERIES -> Triple(stringResource(R.string.recording_record_series), actions.onSeries != null, { actions.onSeries?.invoke(); Unit })
            PageAction.RECORD_FROM_CATCHUP -> Triple(stringResource(R.string.recording_from_archive), actions.onRecordFromCatchup != null, { actions.onRecordFromCatchup?.invoke(); Unit })
            PageAction.REMIND -> Triple(stringResource(if (actions.reminderSet) R.string.content_reminder_set else R.string.content_remind_me), actions.onReminder != null, { actions.onReminder?.invoke(); Unit })
        }
    }
    val checked = pageActions(time).map { (it == PageAction.REMIND && actions.reminderSet) || (it == PageAction.RECORD_SERIES && actions.seriesActive) }
    val latest = rememberUpdatedState(buttons)
    LaunchedEffect(buttons.size) { onActions(buttons.size) { i -> latest.value.getOrNull(i)?.takeIf { it.second }?.let { it.third(); true } ?: false } }

    val full by produceState<EpgProgrammeEntity?>(null, p.id) { value = if (p.description == null && p.id > 0) vm.programmeFull(p.id) else null }
    val shown = full?.copy(startMs = p.startMs, stopMs = p.stopMs) ?: p
    val length = shown.details.lengthMin?.let { stringResource(R.string.player_duration_minutes, it).westernDigits() }
    val facts = listOfNotNull(
        stringResource(R.string.content_live_now).takeIf { time == ProgrammeTime.NOW },
        formatTimeRangeLtr(formatTime(shown.startMs), formatTime(shown.stopMs)),
    ) + programmeFacts(shown.details, length)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs)
            .background(colors.surface, MonoThemeTokens.shapes.card)
            .border(2.dp, colors.accent, MonoThemeTokens.shapes.card)
            .padding(spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(Modifier.width(68.dp)) {
            MonoText(formatTime(shown.startMs).westernDigits(), style = typography.label.copy(fontFeatureSettings = "tnum"), color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Ltr)
            MonoText(formatTime(shown.stopMs).westernDigits(), style = typography.meta.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Ltr)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            MonoText(shown.title, style = typography.title, color = colors.onBackground, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            MonoText(facts.joinToString(" · "), style = typography.meta, color = colors.onSurfaceMuted, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            if (time == ProgrammeTime.NOW) MonoProgressBar(programmeProgress(shown.startMs, shown.stopMs, now), Modifier.width(320.dp).padding(top = spacing.xs))
            val tags = shown.details.categoryList
            if (tags.isNotEmpty()) {
                FlowRow(Modifier.padding(top = spacing.xs), horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    tags.forEach { MonoTagChip(it) }
                }
            }
            shown.description?.takeIf { it.isNotBlank() }?.let {
                MonoText(it, style = typography.body, color = colors.onSurfaceMuted, textDirection = TextDirection.Content, textAlign = TextAlign.Start, modifier = Modifier.padding(top = spacing.xs).widthIn(max = 680.dp))
            }
            OpenProgrammeActionRow(buttons, checked, inActions, action)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpenProgrammeActionRow(
    buttons: List<Triple<String, Boolean, () -> Unit>>,
    checked: List<Boolean>,
    inActions: Boolean,
    action: Int,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    FlowRow(Modifier.padding(top = spacing.sm), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        buttons.forEachIndexed { i, (label, enabled, _) ->
            val on = inActions && i == action
            Box(Modifier.background(if (on) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.pill).padding(horizontal = spacing.md, vertical = spacing.xs)) {
                MonoText(
                    text = (if (checked[i]) "✓ " else "") + label,
                    style = MonoThemeTokens.typography.button,
                    color = when { on -> colors.onFocus; enabled -> colors.onBackground; else -> colors.onSurfaceMuted.copy(alpha = 0.5f) },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun DayPageHints(inActions: Boolean, onDays: Boolean) {
    val hints = when {
        inActions -> listOf("◀ ▶" to stringResource(R.string.settings_key_actions), stringResource(R.string.common_back) to stringResource(R.string.content_key_programmes))
        onDays -> listOf("▲ ▼" to stringResource(R.string.content_key_browse), "▶" to stringResource(R.string.content_key_programmes), stringResource(R.string.common_back) to stringResource(R.string.content_close))
        else -> listOf("▲ ▼" to stringResource(R.string.content_key_programmes), "▶" to stringResource(R.string.settings_key_actions), stringResource(R.string.common_back) to stringResource(R.string.content_close))
    }
    MonoKeyHints(hints, modifier = Modifier.padding(top = MonoThemeTokens.spacing.sm))
}
