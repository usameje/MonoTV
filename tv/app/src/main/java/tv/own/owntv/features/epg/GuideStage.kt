package tv.own.owntv.features.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.RecordingRuleEntity
import tv.own.owntv.core.database.entity.ReminderEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.home.durationText
import tv.own.owntv.features.live.LivePlate
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.MonoLiveBadge
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatChannelNumber
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.epg.programmeDurationMinutes
import tv.own.owntv.ui.shared.epg.programmeMinutesUntilStart
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.util.Calendar
import kotlin.math.abs

private const val TABULAR = "tnum"
private const val DAY_MS_APPROX = 24L * 60 * 60 * 1000

/**
 * Top-start 16:9 live preview pane in the Mono Guide header (zero blur/shadows, clean scrim over video).
 */
@Composable
internal fun GuideVideo(
    channel: ChannelEntity?,
    channelLine: String?,
    nowTitle: String?,
    previewEngine: LivePreviewEngine,
    showVideo: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewState by previewEngine.state.collectAsStateWithLifecycle()
    val playing = showVideo &&
        previewState != LivePreviewEngine.State.ERROR &&
        previewState != LivePreviewEngine.State.IDLE
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.card
    val spacing = MonoThemeTokens.spacing
    val caption = remember(channelLine, nowTitle) {
        listOfNotNull(channelLine?.takeIf { it.isNotBlank() }, nowTitle?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    }
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, colors.popupBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (channel != null) {
            ChannelLogoTile(
                logoUrl = channel.displayLogoUrl,
                modifier = Modifier.size(96.dp),
                fill = Color.Transparent,
                surface = Color.Black,
            ) {
                OwnTVIcon(OwnTVIcon.LIVE_TV, tint = colors.onSurfaceMuted, modifier = Modifier.size(32.dp))
            }
        }
        if (playing) ExoPreviewSurface(engine = previewEngine, modifier = Modifier.fillMaxSize())
        if (showVideo && previewState == LivePreviewEngine.State.LOADING) OwnTVSpinner(sizeDp = 24)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
        if (channel != null) {
            Box(Modifier.align(Alignment.TopStart).padding(spacing.sm)) {
                MonoLiveBadge(stringResource(R.string.player_live))
            }
            if (caption.isNotEmpty()) {
                MonoText(
                    text = caption,
                    style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = spacing.md, vertical = spacing.sm),
                )
            }
        }
    }
}

/** Eyebrow line for a programme: live/upcoming lead + LTR time range + duration + channel name. */
@Composable
internal fun programmeEyebrow(p: EpgProgrammeEntity, channelName: String, now: Long): String {
    val formatTime = rememberSystemTimeFormatter()
    val range = formatTimeRangeLtr(formatTime(p.startMs), formatTime(p.stopMs))
    val lead = when {
        p.startMs > now -> stringResource(R.string.content_epg_starts_in, durationText(programmeMinutesUntilStart(p.startMs, now))).westernDigits()
        p.stopMs > now -> stringResource(R.string.content_live_now)
        else -> null
    }
    val length = programmeDurationMinutes(p.startMs, p.stopMs)?.let {
        stringResource(R.string.player_duration_minutes, it).westernDigits()
    }
    return listOfNotNull(lead, range, length, channelName).joinToString(" · ")
}

/** Details line: categories, episode, year, rating, and duration (only what the feed provides). */
@Composable
internal fun programmeDetailsLine(p: EpgProgrammeEntity): String? {
    val d = p.details
    val length = d.lengthMin?.let { stringResource(R.string.player_duration_minutes, it).westernDigits() }
    return (d.categoryList + listOfNotNull(d.episode?.westernDigits(), d.year?.toString()?.westernDigits(), d.rating, length))
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")
}

/** Debounced programme info header beside the live preview video. */
@Composable
internal fun GuideProgrammeBlock(
    eyebrow: String?,
    title: String?,
    details: String?,
    synopsis: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        if (eyebrow != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                OwnTVIcon(OwnTVIcon.CLOCK, colors.accent, Modifier.size(14.dp))
                MonoText(
                    text = eyebrow,
                    style = typography.meta.copy(fontWeight = FontWeight.Medium),
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                    textAlign = TextAlign.Start,
                )
            }
        }
        if (title != null) {
            MonoText(
                text = title,
                style = typography.title,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
        }
        if (details != null) {
            MonoText(
                text = details,
                style = typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
        }
        MonoText(
            text = synopsis.orEmpty(),
            style = typography.body,
            color = colors.onSurfaceMuted,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
    }
}

/** Timeline ruler above the EPG grid: half-hour labels + accent now chip. */
@Composable
internal fun GuideRuler(
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    scrollPx: () -> Int,
    modifier: Modifier = Modifier,
) {
    val formatTime = rememberSystemTimeFormatter()
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val slotMs = GuideGridDefaults.SlotMin * 60_000L
    val first = windowStart + (slotMs - windowStart % slotMs) % slotMs
    val times = remember(windowStart, windowEnd, now) {
        generateSequence(first) { it + slotMs }
            .takeWhile { it < windowEnd }
            .filter { abs(it - now) > 12 * 60_000L }
            .toList()
    }
    val nowIn = now in windowStart..windowEnd
    Layout(
        modifier = modifier,
        content = {
            times.forEach { t ->
                MonoText(
                    text = formatTime(t).westernDigits(),
                    style = typography.meta.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = TABULAR),
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Ltr,
                )
            }
            if (nowIn) {
                Box(
                    Modifier
                        .background(colors.accent, MonoThemeTokens.shapes.small)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    MonoText(
                        text = formatTime(now).westernDigits(),
                        style = typography.meta.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TABULAR),
                        color = colors.onAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Ltr,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val scroll = scrollPx()
        val ppm = GuideGridDefaults.PxPerMin.toPx()
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, pl ->
                val isChip = nowIn && i == placeables.lastIndex
                val t = if (isChip) now else times[i]
                val chipShift = if (isChip) pl.width / 2f else 0f
                val x = ((t - windowStart) / 60_000f * ppm - scroll - chipShift).toInt()
                if (x + pl.width < 0 || x > constraints.maxWidth) return@forEachIndexed
                val y = ((constraints.maxHeight - pl.height) / 2).coerceAtLeast(0)
                pl.place(IntOffset(x, y))
            }
        }
    }
}

/** Channel identity column beside each EPG strip. */
@Composable
internal fun GuideChannelLabel(
    channel: ChannelEntity,
    name: String,
    dot: Color?,
    selected: Boolean,
    numberWidth: Dp,
    showNumber: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Row(
        modifier.padding(start = 4.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(dot ?: Color.Transparent, CircleShape))
        if (showNumber) {
            MonoText(
                text = formatChannelNumber(channel.number),
                style = typography.meta.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TABULAR),
                color = if (selected) colors.accent else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Ltr,
                modifier = Modifier.width(numberWidth),
            )
        }
        LivePlate(channel.displayLogoUrl, 40.dp, 28.dp, radius = 6.dp)
        MonoText(
            text = name,
            style = typography.label.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) colors.accent else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
        if (channel.catchup) {
            OwnTVIcon(OwnTVIcon.REWIND, if (selected) colors.accent else colors.onSurfaceMuted, Modifier.size(14.dp))
        }
    }
}

/** Crisp 2dp vertical accent now-line over the EPG rows (zero blur/shadow). */
internal fun Modifier.guideNowLine(accent: Color): Modifier = drawBehind {
    val w = 2.dp.toPx()
    drawRoundRect(accent, cornerRadius = CornerRadius(w / 2f))
}

/** Available actions for a programme in Guide menus and ProgrammeDayPage. */
internal class GuideProgrammeActions(
    val reminderSet: Boolean,
    val onReminder: (() -> Unit)?,
    val onWatchChannel: () -> Unit,
    val onWatchFromStart: (() -> Unit)?,
    val startsAt: Long,
    val catchupPlayer: SettingsRepository.CatchupPlayer,
    val onCatchupPlayer: (SettingsRepository.CatchupPlayer) -> Unit,
    val recordLabel: String,
    val onRecord: (() -> Unit)?,
    val seriesActive: Boolean,
    val onSeries: (() -> Unit)?,
    val onRecordFromCatchup: (() -> Unit)?,
    val isFavorite: Boolean,
    val onFavorite: () -> Unit,
    val onPickEpg: (() -> Unit)?,
    val onAutoMatch: (() -> Unit)?,
    val epgOffsetValue: String?,
    val onEpgOffset: (() -> Unit)?,
)

@Composable
internal fun guideProgrammeActions(
    vm: EpgViewModel,
    ch: ChannelEntity,
    p: EpgProgrammeEntity,
    now: Long,
    onWatch: () -> Unit,
    onPlayFromStart: () -> Unit,
    onPickEpg: () -> Unit,
    onEpgOffset: () -> Unit,
    autoMatch: Boolean = true,
): GuideProgrammeActions {
    val recordingRows by vm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by vm.reminderRows.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteChannelIds.collectAsStateWithLifecycle()
    val catchupPlayer by vm.catchupPlayer.collectAsStateWithLifecycle()
    val recording = remember(recordingRows, ch.id, p.startMs) { vm.recordingFor(ch, p) }
    val seriesRule by produceState<RecordingRuleEntity?>(null, ch.id, p.title, recordingRows) {
        value = vm.seriesRuleFor(ch, p)
    }
    val canCatchup = vm.canCatchup(ch, p, now)
    val upcoming = p.stopMs > now
    val status = recording?.status
    return GuideProgrammeActions(
        reminderSet = reminderRows.any { it.channelId == ch.id && it.startMs == p.startMs },
        onReminder = if (p.startMs > now) ({ vm.toggleReminder(ch, p) }) else null,
        onWatchChannel = onWatch,
        onWatchFromStart = if (canCatchup) onPlayFromStart else null,
        startsAt = p.startMs,
        catchupPlayer = catchupPlayer,
        onCatchupPlayer = vm::setCatchupPlayer,
        recordLabel = stringResource(
            when (status) {
                RecordingStatus.RECORDING -> R.string.recording_stop
                RecordingStatus.SCHEDULED -> R.string.common_cancel
                else -> R.string.recording_record
            },
        ),
        onRecord = when (status) {
            RecordingStatus.RECORDING -> ({ vm.stopRecording(recording) })
            RecordingStatus.SCHEDULED -> ({ vm.cancelRecording(recording) })
            else -> if (upcoming) ({ vm.record(ch, p) }) else null
        },
        seriesActive = seriesRule != null,
        onSeries = if (upcoming) ({ seriesRule?.let { vm.stopSeries(it) } ?: vm.recordSeries(ch, p) }) else null,
        onRecordFromCatchup = if (!upcoming && canCatchup && recording == null) ({ vm.record(ch, p) }) else null,
        isFavorite = ch.id in favoriteIds,
        onFavorite = { vm.toggleFavoriteChannel(ch) },
        onPickEpg = onPickEpg,
        onAutoMatch = if (autoMatch) ({ vm.autoMatchOne(ch) }) else null,
        epgOffsetValue = vm.currentEpgShift(ch)?.let { liveEpgShiftLabel(it) }
            ?: stringResource(R.string.content_epg_offset_global_short),
        onEpgOffset = onEpgOffset,
    )
}

@Composable
internal fun guideSortLabel(sort: SettingsRepository.GuideSort): String = stringResource(
    when (sort) {
        SettingsRepository.GuideSort.LIVE_TV, SettingsRepository.GuideSort.PROVIDER -> R.string.content_epg_sort_provider
        SettingsRepository.GuideSort.ALPHA -> R.string.content_epg_sort_alpha
        SettingsRepository.GuideSort.CATCHUP -> R.string.content_epg_sort_catchup_first
        SettingsRepository.GuideSort.FAVORITES -> R.string.content_epg_sort_favorites_first
    },
)

/** "Today", "Tomorrow", "Yesterday", else weekday and date with Western digits. */
@Composable
internal fun guideDayLabel(day: Long, dateToday: Boolean = false): String {
    val today = localMidnight(System.currentTimeMillis())
    val formatDay = rememberBestDateFormatter("EEEdMMM")
    return when ((day - today) / DAY_MS_APPROX) {
        0L -> {
            val name = stringResource(R.string.content_epg_today)
            if (dateToday) name + stringResource(R.string.content_epg_bits_separator) + formatDay(day).westernDigits() else name
        }
        1L -> stringResource(R.string.content_epg_tomorrow)
        -1L -> stringResource(R.string.content_epg_yesterday)
        else -> formatDay(day).westernDigits()
    }
}

/** Local midnight of [ms], DST-safe. */
internal fun localMidnight(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** Reminder summary line reused by ReminderPrompt and Notify-only toast. */
@Composable
internal fun reminderEyebrow(reminder: ReminderEntity): String = programmeEyebrow(
    EpgProgrammeEntity(sourceId = 0, epgChannelId = "", startMs = reminder.startMs, stopMs = reminder.stopMs, title = reminder.title),
    reminder.channelName,
    System.currentTimeMillis(),
)
