package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val THUMB_FOCUSED_SIZE = 12.dp
private val THUMB_RESTING_SIZE = 9.dp
private val BAR_HEIGHT_RESTING = 3.dp
private val BAR_HEIGHT_FOCUSED = 6.dp

/**
 * Razor-thin VOD timeline in a strictly LTR row (even in Arabic/RTL locales) with Western digits
 * (`14:32` left, `-32:44` right), crisp white fill + circular thumb, and a floating timestamp pill
 * anchored above the thumb during focus / live keyframe scrubbing so the video stays unobstructed.
 */
@Composable
internal fun VodMonoTimeline(
    player: PlaybackEngine,
    position: () -> Long,
    duration: Long,
    seekFocus: FocusRequester?,
    upFocus: FocusRequester?,
    scrubbing: Boolean = false,
    scrubPositionMs: Long? = null,
) {
    val seekStep by player.seekStepMs.collectAsStateWithLifecycle()
    val buffered by player.bufferedMs.collectAsStateWithLifecycle()
    val pos = if (scrubbing && scrubPositionMs != null) scrubPositionMs else position()
    val played = if (duration > 0L) (pos.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val bufferedFrac = if (duration > 0L) (buffered.toFloat() / duration).coerceIn(played, 1f) else played
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val active = focused || scrubbing

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TimelineCap(formatTime(pos).westernDigits())
        Box(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(played, 0f..1f) }
                .then(if (seekFocus != null) Modifier.focusRequester(seekFocus) else Modifier)
                .then(if (upFocus != null && !scrubbing) Modifier.focusProperties { up = upFocus } else Modifier)
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown) when (e.key) {
                        Key.DirectionLeft -> { player.seekBy(-seekStep); true }
                        Key.DirectionRight -> { player.seekBy(seekStep); true }
                        else -> false
                    } else false
                }
                .focusable(interactionSource = interaction),
            contentAlignment = Alignment.CenterStart,
        ) {
            MonoProgressBar(
                progress = played,
                modifier = Modifier.fillMaxWidth(),
                height = if (active) BAR_HEIGHT_FOCUSED else BAR_HEIGHT_RESTING,
                alwaysLtr = true,
                buffered = bufferedFrac,
            )
            CinemaTimelineThumb(played, active)
            if (active) {
                VodScrubTimestampPill(
                    fraction = played,
                    timestamp = formatTime(pos).westernDigits(),
                )
            }
        }
        val remaining = stringResource(R.string.player_time_remaining, formatTime((duration - pos).coerceAtLeast(0L)))
        TimelineCap(remaining.westernDigits())
    }
}

/** Crisp borderless floating timestamp pill (Western digits `0-9`, e.g. `55:22`) anchored above the thumb. */
@Composable
private fun VodScrubTimestampPill(fraction: Float, timestamp: String) {
    Box(Modifier.fillMaxWidth()) {
        VodSeekTimestampPill(
            timestamp = timestamp,
            modifier = Modifier
                .placeAtFraction(fraction)
                .offset(y = (-38).dp),
        )
    }
}

/** Borderless floating timestamp pill shown above the VOD seek thumb during scrubbing. */
@Composable
internal fun VodSeekTimestampPill(timestamp: String, modifier: Modifier = Modifier) {
    val palette = PlayerHudTheme.palette
    Box(
        modifier = modifier
            .clip(MonoThemeTokens.shapes.small)
            .background(palette.hudControlSurface)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = timestamp.westernDigits(),
            style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = palette.ink,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
    }
}

/**
 * Slim strictly LTR theme-colored Live TV timeline (always rendered, including when EPG is absent):
 * - Catch-up/timeshift channels get a focusable scrub bar with ticks, gaps, and scrub bubble.
 * - Live TV with EPG shows elapsed time on the left, programme progress bar, and remaining duration
 *   on the right (while `Up Next` sits cleanly above the right edge in [LiveBottomMetadataBlock]).
 * - Live TV without EPG still renders the empty theme-colored progress track (or timeshift
 *   progress if active) so the HUD layout stays consistent above the action row.
 */
@Composable
internal fun LiveMonoTimeline(
    epg: EpgNowNext?,
    offsetSec: Int?,
    programmes: List<LiveProgramme>,
    gaps: () -> List<LongRange>,
    onScrubLive: ((Int) -> Unit)?,
    seekFocus: FocusRequester?,
) {
    val nowMs = System.currentTimeMillis()
    val currentProg = epg?.now
    val elapsedCap = currentProg?.let { formatTime((nowMs - it.startMs).coerceAtLeast(0L)).westernDigits() }
    val endCapIsTimer = currentProg != null
    val endCap = currentProg?.let {
        stringResource(R.string.player_time_remaining, formatTime((it.stopMs - nowMs).coerceAtLeast(0L))).westernDigits()
    } ?: stringResource(R.string.player_live)

    if (onScrubLive != null) {
        LiveCatchupTimeline(
            offsetSec = offsetSec ?: 0,
            programmes = programmes,
            liveEdgeMs = nowMs,
            gaps = gaps,
            onScrub = onScrubLive,
            seekFocus = seekFocus,
            startCap = elapsedCap,
            endCap = endCap,
            endCapIsTimer = endCapIsTimer,
        )
    } else {
        val progress = when {
            currentProg != null -> programmeProgress(currentProg.startMs, currentProg.stopMs, nowMs)
            offsetSec != null && offsetSec > 1 -> offsetFrac(offsetSec)
            else -> 0f
        }
        LiveStaticTimelineRow(
            startCap = elapsedCap,
            progress = progress,
            endCap = endCap,
            endCapIsTimer = endCapIsTimer,
            showThumb = progress > 0f,
        )
    }
}

/** Thin non-focused Live TV progress bar rendered directly under [LiveBottomMetadataBlock] during zap peek. */
@Composable
internal fun LiveZapProgressBar(
    epg: EpgNowNext?,
    offsetSec: Int?,
    modifier: Modifier = Modifier,
) {
    val nowMs = System.currentTimeMillis()
    val currentProg = epg?.now
    val progress = when {
        currentProg != null -> programmeProgress(currentProg.startMs, currentProg.stopMs, nowMs)
        offsetSec != null && offsetSec > 1 -> offsetFrac(offsetSec)
        else -> 0f
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
        contentAlignment = Alignment.CenterStart,
    ) {
        MonoProgressBar(
            progress = progress,
            modifier = Modifier.fillMaxWidth(),
            height = BAR_HEIGHT_RESTING,
            alwaysLtr = true,
        )
    }
}

@Composable
private fun LiveStaticTimelineRow(
    startCap: String?,
    progress: Float,
    endCap: String,
    endCapIsTimer: Boolean,
    showThumb: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!startCap.isNullOrBlank()) TimelineCap(startCap)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(20.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
            contentAlignment = Alignment.CenterStart,
        ) {
            MonoProgressBar(
                progress = progress,
                modifier = Modifier.fillMaxWidth(),
                height = BAR_HEIGHT_RESTING,
                alwaysLtr = true,
            )
            if (showThumb) CinemaTimelineThumb(progress, focused = false)
        }
        if (endCapIsTimer) TimelineCap(endCap) else LiveNextCap(endCap)
    }
}

@Composable
private fun LiveCatchupTimeline(
    offsetSec: Int,
    programmes: List<LiveProgramme>,
    liveEdgeMs: Long,
    gaps: () -> List<LongRange>,
    onScrub: (Int) -> Unit,
    seekFocus: FocusRequester?,
    startCap: String?,
    endCap: String,
    endCapIsTimer: Boolean,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frac = offsetFrac(offsetSec)
    val clock = rememberSystemTimeFormatter()
    val here = remember(programmes, liveEdgeMs / 60_000L, offsetSec) { programmeAt(programmes, liveEdgeMs, offsetSec) }
    val ticks = remember(programmes, liveEdgeMs / 60_000L) { liveTicks(programmes, liveEdgeMs) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!startCap.isNullOrBlank()) TimelineCap(startCap)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f) }
                .then(if (seekFocus != null) Modifier.focusRequester(seekFocus) else Modifier)
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown) when (e.key) {
                        Key.DirectionLeft -> { onScrub(LIVE_SCRUB_STEP_SEC); true }
                        Key.DirectionRight -> { onScrub(-LIVE_SCRUB_STEP_SEC); true }
                        else -> false
                    } else false
                }
                .focusable(interactionSource = interaction),
            contentAlignment = Alignment.CenterStart,
        ) {
            MonoProgressBar(
                progress = frac,
                modifier = Modifier.fillMaxWidth(),
                height = if (focused) BAR_HEIGHT_FOCUSED else BAR_HEIGHT_RESTING,
                alwaysLtr = true,
            )
            LiveTimelineTicksAndGaps(ticks, gaps(), liveEdgeMs, focused)
            CinemaTimelineThumb(frac, focused)
            if (focused) {
                LiveScrubBubble(frac, clock, liveEdgeMs, offsetSec, here)
            }
        }
        if (endCapIsTimer) TimelineCap(endCap) else LiveNextCap(endCap)
    }
}

@Composable
private fun LiveTimelineTicksAndGaps(
    ticks: List<LiveTick>,
    gaps: List<LongRange>,
    liveEdgeMs: Long,
    focused: Boolean,
) {
    val palette = PlayerHudTheme.palette
    liveGapSpans(gaps, liveEdgeMs).forEach { span ->
        Box(Modifier.fillMaxWidth(span.endFrac), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .fillMaxWidth(((span.endFrac - span.startFrac) / span.endFrac).coerceIn(0f, 1f))
                    .height(if (focused) BAR_HEIGHT_FOCUSED else BAR_HEIGHT_RESTING)
                    .background(palette.scrimBase.copy(alpha = 0.80f)),
            )
        }
    }
    ticks.forEach { tick ->
        if (tick.startFrac <= 0f || tick.startFrac >= 1f) return@forEach
        Box(Modifier.fillMaxWidth(tick.startFrac), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.width(1.dp).height(if (focused) 10.dp else 7.dp).background(palette.ink.copy(alpha = 0.45f)))
        }
    }
}

@Composable
private fun LiveScrubBubble(
    frac: Float,
    clock: (Long) -> String,
    liveEdgeMs: Long,
    offsetSec: Int,
    here: LiveProgramme?,
) {
    val palette = PlayerHudTheme.palette
    val atClock = clock(liveEdgeMs - offsetSec.coerceAtLeast(0) * 1000L).westernDigits()
    val label = when {
        here != null -> stringResource(R.string.player_live_scrub_at, atClock, cleanEpgProgrammeTitle(here.title))
        offsetSec <= 1 -> stringResource(R.string.player_live)
        else -> stringResource(R.string.player_live_offset, mmss(offsetSec)).westernDigits()
    }
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .placeAtFraction(frac)
                .offset(y = (-38).dp)
                .clip(MonoThemeTokens.shapes.small)
                .background(palette.hudControlSurface)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            MonoText(
                text = label,
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 320.dp),
            )
        }
    }
}

@Composable
private fun CinemaTimelineThumb(fraction: Float, focused: Boolean) {
    val palette = PlayerHudTheme.palette
    val size = if (focused) THUMB_FOCUSED_SIZE else THUMB_RESTING_SIZE
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .placeAtFraction(fraction)
                .size(size)
                .clip(CircleShape)
                .background(palette.accent)
                .border(1.dp, palette.scrimBase.copy(alpha = 0.55f), CircleShape),
        )
    }
}

@Composable
private fun TimelineCap(text: String) {
    MonoText(
        text = text,
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
        color = PlayerHudTheme.palette.inkMuted,
        maxLines = 1,
        textDirection = TextDirection.Ltr,
    )
}

@Composable
private fun LiveNextCap(text: String) {
    MonoText(
        text = text.westernDigits(),
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
        color = PlayerHudTheme.palette.inkSubtle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 280.dp),
    )
}

/** Places an element centred at [fraction] of the parent's width, clamped inside bounds. */
private fun Modifier.placeAtFraction(fraction: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints())
    val width = constraints.maxWidth
    val x = (fraction * width - placeable.width / 2f).roundToInt()
        .coerceIn(0, (width - placeable.width).coerceAtLeast(0))
    layout(width, placeable.height) { placeable.place(x, 0) }
}
