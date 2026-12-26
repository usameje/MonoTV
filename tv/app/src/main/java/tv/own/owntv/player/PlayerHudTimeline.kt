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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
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
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PREVIEW_WIDTH = 196.dp
private val PREVIEW_HEIGHT = 110.dp
private val THUMB_DOT_SIZE = 14.dp
private val LIVE_RED_MONO_COLORS = PlayerCinemaColors.monoColors.copy(accent = PlayerCinemaColors.LiveTimelineRed)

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
                    height = if (focused) 6.dp else 3.dp,
                    alwaysLtr = true,
                    buffered = bufferedFrac,
                )
                VodWhiteThumb(played, focused)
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

/** Floating 16:9 seek preview thumbnail + timestamp above the thumb, clamped inside bar bounds. */
@Composable
private fun VodSeekPreview(fraction: Float, timestamp: String, artworkUrl: String?) {
    Box(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.placeAtFraction(fraction).offset(y = (-136).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(PREVIEW_WIDTH, PREVIEW_HEIGHT)
                    .clip(MonoThemeTokens.shapes.medium)
                    .background(PlayerCinemaColors.CardSurface)
                    .border(1.dp, PlayerCinemaColors.PanelBorder, MonoThemeTokens.shapes.medium),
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
                    OwnTVIcon(OwnTVIcon.VIDEO, tint = PlayerCinemaColors.InkMuted, modifier = Modifier.size(28.dp))
                }
            }
            MonoText(
                text = timestamp,
                style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
                color = PlayerCinemaColors.Ink,
                maxLines = 1,
            )
        }
    }
}

/**
 * Razor-thin strictly LTR cinema-red (`#E50914`) Live TV timeline:
 * - Elapsed time on left (`06:53`), red progress fill with white-ring thumb, and `Next: <programme>` at right.
 * - Catch-up/timeshift channels get a focusable red scrub bar with ticks, gaps, and scrub bubble.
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
    val endCap = nextProg?.let { stringResource(R.string.player_next_up_inline, it.title) }
        ?: stringResource(R.string.player_live)

    CompositionLocalProvider(LocalMonoColors provides LIVE_RED_MONO_COLORS) {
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
        } else if (currentProg != null) {
            val progress = programmeProgress(currentProg.startMs, currentProg.stopMs, nowMs)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TimelineCap(elapsedCap.orEmpty())
                    Box(Modifier.weight(1f).height(20.dp), contentAlignment = Alignment.CenterStart) {
                        MonoProgressBar(
                            progress = progress,
                            modifier = Modifier.fillMaxWidth(),
                            height = 4.dp,
                            alwaysLtr = true,
                        )
                        LiveWhiteRingThumb(progress, focused = false)
                    }
                    LiveNextCap(endCap)
                }
            }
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
                    height = if (focused) 6.dp else 4.dp,
                    alwaysLtr = true,
                )
                LiveTimelineTicksAndGaps(ticks, gaps(), liveEdgeMs, focused)
                LiveWhiteRingThumb(frac, focused)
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
    liveGapSpans(gaps, liveEdgeMs).forEach { span ->
        Box(Modifier.fillMaxWidth(span.endFrac), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .fillMaxWidth(((span.endFrac - span.startFrac) / span.endFrac).coerceIn(0f, 1f))
                    .height(if (focused) 6.dp else 4.dp)
                    .background(Color.Black.copy(alpha = 0.8f)),
            )
        }
    }
    ticks.forEach { tick ->
        if (tick.startFrac <= 0f || tick.startFrac >= 1f) return@forEach
        Box(Modifier.fillMaxWidth(tick.startFrac), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.width(1.dp).height(if (focused) 10.dp else 7.dp).background(PlayerCinemaColors.Ink.copy(alpha = 0.45f)))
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
    val atClock = clock(liveEdgeMs - offsetSec.coerceAtLeast(0) * 1000L).westernDigits()
    val label = when {
        here != null -> stringResource(R.string.player_live_scrub_at, atClock, here.title)
        offsetSec <= 1 -> stringResource(R.string.player_live)
        else -> stringResource(R.string.player_live_offset, mmss(offsetSec)).westernDigits()
    }
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .placeAtFraction(frac)
                .offset(y = (-38).dp)
                .clip(MonoThemeTokens.shapes.small)
                .background(PlayerCinemaColors.PanelSurface)
                .border(1.dp, PlayerCinemaColors.PanelBorder, MonoThemeTokens.shapes.small)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            MonoText(
                text = label,
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = PlayerCinemaColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                modifier = Modifier.widthIn(max = 320.dp),
            )
        }
    }
}

@Composable
private fun VodWhiteThumb(fraction: Float, focused: Boolean) {
    val size = if (focused) THUMB_DOT_SIZE else 10.dp
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .placeAtFraction(fraction)
                .size(size)
                .clip(CircleShape)
                .background(PlayerCinemaColors.VodTimelineFill),
        )
    }
}

@Composable
private fun LiveWhiteRingThumb(fraction: Float, focused: Boolean) {
    val size = if (focused) 15.dp else 12.dp
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .placeAtFraction(fraction)
                .size(size)
                .clip(CircleShape)
                .background(PlayerCinemaColors.LiveTimelineRed)
                .border(2.dp, PlayerCinemaColors.Ink, CircleShape),
        )
    }
}

@Composable
private fun TimelineCap(text: String) {
    MonoText(
        text = text,
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
        color = PlayerCinemaColors.InkMuted,
        maxLines = 1,
        textDirection = TextDirection.Ltr,
    )
}

@Composable
private fun LiveNextCap(text: String) {
    MonoText(
        text = text,
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
        color = PlayerCinemaColors.InkSubtle,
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
