package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PREVIEW_WIDTH = 196.dp
private val PREVIEW_HEIGHT = 110.dp
private val THUMB_FOCUSED_SIZE = 12.dp
private val THUMB_RESTING_SIZE = 9.dp
private val BAR_HEIGHT_RESTING = 3.dp
private val BAR_HEIGHT_FOCUSED = 6.dp

/**
 * Razor-thin VOD timeline in a strictly LTR row (even in Arabic/RTL locales) with Western digits
 * (`14:32` left, `-32:44` right), crisp white fill + white circular thumb, and floating 16:9
 * seek preview thumbnail + timestamp when focused/scrubbing.
 */
@Composable
internal fun VodMonoTimeline(
    player: PlaybackEngine,
    position: () -> Long,
    duration: Long,
    previewArtworkUrl: String?,
    seekFocus: FocusRequester?,
    upFocus: FocusRequester?,
) {
    val seekStep by player.seekStepMs.collectAsStateWithLifecycle()
    val buffered by player.bufferedMs.collectAsStateWithLifecycle()
    val pos = position()
    val played = if (duration > 0L) (pos.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val bufferedFrac = if (duration > 0L) (buffered.toFloat() / duration).coerceIn(played, 1f) else played
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                    .then(if (upFocus != null) Modifier.focusProperties { up = upFocus } else Modifier)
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
                    height = if (focused) BAR_HEIGHT_FOCUSED else BAR_HEIGHT_RESTING,
                    alwaysLtr = true,
                    buffered = bufferedFrac,
                )
                CinemaTimelineThumb(played, focused)
                if (focused) {
                    VodSeekPreview(
                        fraction = played,
                        timestamp = formatTime(pos).westernDigits(),
                        artworkUrl = previewArtworkUrl,
                    )
                }
            }
            val remaining = stringResource(R.string.player_time_remaining, formatTime((duration - pos).coerceAtLeast(0L)))
            TimelineCap(remaining.westernDigits())
        }
    }
}

/** Floating 16:9 seek preview thumbnail + borderless timestamp pill above the thumb, clamped inside bar bounds. */
@Composable
private fun VodSeekPreview(fraction: Float, timestamp: String, artworkUrl: String?) {
    val palette = PlayerHudTheme.palette
    Box(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.placeAtFraction(fraction).offset(y = (-144).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(PREVIEW_WIDTH, PREVIEW_HEIGHT)
                    .clip(MonoThemeTokens.shapes.medium)
                    .background(palette.hudControlSurface),
                contentAlignment = Alignment.Center,
            ) {
                if (!artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    OwnTVIcon(OwnTVIcon.VIDEO, tint = palette.inkMuted, modifier = Modifier.size(28.dp))
                }
            }
            VodSeekTimestampPill(timestamp = timestamp)
        }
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
 * - Live TV with EPG shows elapsed time, theme-accent programme progress, and `Next: <programme>`.
 * - Live TV without EPG still renders the theme-colored progress track filled to the live edge
 *   (or timeshift position if active) so the HUD layout stays consistent above the action row.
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
    val nextProg = epg?.next
    val elapsedCap = currentProg?.let { formatTime((nowMs - it.startMs).coerceAtLeast(0L)).westernDigits() }
    val endCap = nextProg?.let { stringResource(R.string.player_next_up_inline, cleanEpgProgrammeTitle(it.title)) }
        ?: stringResource(R.string.player_live)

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
        )
    } else {
        val progress = when {
            currentProg != null -> programmeProgress(currentProg.startMs, currentProg.stopMs, nowMs)
            offsetSec != null && offsetSec > 1 -> offsetFrac(offsetSec)
            else -> 1f
        }
        LiveStaticTimelineRow(startCap = elapsedCap, progress = progress, endCap = endCap)
    }
}

@Composable
private fun LiveStaticTimelineRow(
    startCap: String?,
    progress: Float,
    endCap: String,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                CinemaTimelineThumb(progress, focused = false)
            }
            LiveNextCap(endCap)
        }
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
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frac = offsetFrac(offsetSec)
    val clock = rememberSystemTimeFormatter()
    val here = remember(programmes, liveEdgeMs / 60_000L, offsetSec) { programmeAt(programmes, liveEdgeMs, offsetSec) }
    val ticks = remember(programmes, liveEdgeMs / 60_000L) { liveTicks(programmes, liveEdgeMs) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
            LiveNextCap(endCap)
        }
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
                textDirection = TextDirection.Content,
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
        text = text,
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
        color = PlayerHudTheme.palette.inkSubtle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textDirection = TextDirection.Content,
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
