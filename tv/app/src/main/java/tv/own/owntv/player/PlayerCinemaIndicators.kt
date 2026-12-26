package tv.own.owntv.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

internal const val QUICK_SEEK_SECONDS = 10
internal const val QUICK_SEEK_STEP_MS = QUICK_SEEK_SECONDS * 1_000L

private const val SPINNER_CYCLE_MS = 950
private const val LIVE_PULSE_CYCLE_MS = 1_500
private const val QUICK_SEEK_IN_MS = 110
private const val QUICK_SEEK_HOLD_MS = 460L
private const val QUICK_SEEK_OUT_MS = 200
private const val QUICK_SEEK_STATIC_MS = 750L

private val SPINNER_VIGNETTE_SIZE = 94.dp
private val SPINNER_RING_SIZE = 46.dp
private val SPINNER_STROKE = 2.75.dp
private val QUICK_SEEK_VIGNETTE_SIZE = 120.dp
private val QUICK_SEEK_ICON_SIZE = 64.dp
private val QUICK_SEEK_STROKE = 2.6.dp

/** Ephemeral HUD-less quick-seek trigger emitted by physical Left/Right taps. */
internal data class QuickSeekCue(
    val forward: Boolean,
    val tick: Int,
)

/**
 * Flagship cinema-grade buffering spinner: crisp thin rounded-cap white arc (`#F5F5F7`, 100° sweep)
 * smoothly rotating over a whisper-subtle track ring (`#26FFFFFF`), backed by a feathered dark
 * radial vignette with zero box/card and zero blur/RenderEffect.
 * Animates via [graphicsLayer] (zero layout shift) and renders statically when [animationsOn] is false.
 */
@Composable
internal fun CinemaLoadingSpinner(
    modifier: Modifier = Modifier,
    ringSize: Dp = SPINNER_RING_SIZE,
    strokeWidth: Dp = SPINNER_STROKE,
) {
    val palette = PlayerHudTheme.palette
    val angle = if (animationsOn) {
        val rotation by rememberInfiniteTransition().animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = SPINNER_CYCLE_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        )
        rotation
    } else {
        0f
    }

    Box(modifier = modifier.size(SPINNER_VIGNETTE_SIZE), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to palette.scrimBase.copy(alpha = 0.48f),
                        0.55f to palette.scrimBase.copy(alpha = 0.18f),
                        1.0f to Color.Transparent,
                    ),
                ),
            )
        }
        Canvas(
            modifier = Modifier
                .size(ringSize)
                .graphicsLayer { rotationZ = angle },
        ) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = palette.spinnerTrack,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx),
            )
            drawArc(
                color = palette.ink,
                startAngle = -90f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Zero-layout-shift pulsing red live dot (`#E50914` core + soft expanding/fading halo on a 1.5s cycle).
 * Renders a crisp static red dot when [animationsOn] is false; never hands `ownTvTween` to
 * `infiniteRepeatable`.
 */
@Composable
internal fun LivePulseDot(
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    val animated = animationsOn
    val pulse = if (animated) {
        val progress by rememberInfiniteTransition().animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = LIVE_PULSE_CYCLE_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
        )
        progress
    } else {
        0f
    }

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val maxRadius = this.size.minDimension / 2f
        val coreRadius = maxRadius * 0.52f
        if (animated) {
            val haloRadius = coreRadius + (maxRadius - coreRadius) * pulse
            val haloAlpha = (1f - pulse) * 0.60f
            if (haloAlpha > 0.01f) {
                drawCircle(
                    color = PlayerHudAccents.LivePulseRed.copy(alpha = haloAlpha),
                    radius = haloRadius,
                    center = center,
                )
            }
        }
        drawCircle(
            color = PlayerHudAccents.LivePulseRed,
            radius = coreRadius,
            center = center,
        )
    }
}

/**
 * Prime Video-style minimal floating `↺ 10` / `↻ 10` HUD-less quick-seek indicator.
 * Positioned strictly on the physical left (rewind) or physical right (forward) mid-third even
 * in RTL locales, over a soft feathered radial dark scrim with zero card/pill. Auto-fades cleanly
 * after ~750ms and resets/re-pops crisply on repeated taps.
 */
@Composable
internal fun CinemaQuickSeekOverlay(
    cue: QuickSeekCue?,
    onExpired: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (cue == null) return
    val animated = animationsOn
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(cue) {
        if (animated) {
            alpha.snapTo(0.2f)
            scale.snapTo(0.88f)
            val fadeIn = launch { alpha.animateTo(1f, tween(QUICK_SEEK_IN_MS, easing = FastOutSlowInEasing)) }
            val popIn = launch { scale.animateTo(1f, tween(QUICK_SEEK_IN_MS, easing = FastOutSlowInEasing)) }
            fadeIn.join()
            popIn.join()
            delay(QUICK_SEEK_HOLD_MS)
            alpha.animateTo(0f, tween(QUICK_SEEK_OUT_MS, easing = FastOutSlowInEasing))
        } else {
            alpha.snapTo(1f)
            scale.snapTo(1f)
            delay(QUICK_SEEK_STATIC_MS)
            alpha.snapTo(0f)
        }
        onExpired()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier = modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (!cue.forward) {
                    QuickSeekGlyph(
                        forward = false,
                        modifier = Modifier.graphicsLayer {
                            this.alpha = alpha.value
                            scaleX = scale.value
                            scaleY = scale.value
                        },
                    )
                }
            }
            Box(Modifier.weight(1f))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (cue.forward) {
                    QuickSeekGlyph(
                        forward = true,
                        modifier = Modifier.graphicsLayer {
                            this.alpha = alpha.value
                            scaleX = scale.value
                            scaleY = scale.value
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSeekGlyph(
    forward: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val label = remember { QUICK_SEEK_SECONDS.toString().westernDigits() }
    Box(modifier = modifier.size(QUICK_SEEK_VIGNETTE_SIZE), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to palette.scrimBase.copy(alpha = 0.54f),
                        0.55f to palette.scrimBase.copy(alpha = 0.22f),
                        1.0f to Color.Transparent,
                    ),
                ),
            )
        }
        Canvas(Modifier.size(QUICK_SEEK_ICON_SIZE)) {
            val strokePx = QUICK_SEEK_STROKE.toPx()
            val pad = strokePx * 1.6f
            val arcDiameter = size.minDimension - pad * 2f
            val radius = arcDiameter / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val topLeft = Offset(cx - radius, cy - radius)
            val arcSize = Size(arcDiameter, arcDiameter)

            // Open circular seek arrow: 295° arc ending near 12 o'clock with a crisp arrowhead
            // pointing into the gap in the travel direction (clockwise for +10, counter-clockwise for -10).
            val startDeg = if (forward) -20f else 200f
            val sweepDeg = if (forward) 295f else -295f
            drawArc(
                color = palette.ink,
                startAngle = startDeg,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            val tipDeg = startDeg + sweepDeg
            val tipRad = tipDeg * (PI / 180.0)
            val tipX = cx + (radius * cos(tipRad)).toFloat()
            val tipY = cy + (radius * sin(tipRad)).toFloat()
            val headLen = strokePx * 3.1f
            // Direction pointing backward from the travel tangent at the arc tip.
            val backDeg = if (forward) tipDeg + 270f else tipDeg + 90f
            val wing1 = (backDeg - 38f) * (PI / 180.0)
            val wing2 = (backDeg + 42f) * (PI / 180.0)
            val arrowPath = Path().apply {
                moveTo(tipX + (headLen * cos(wing1)).toFloat(), tipY + (headLen * sin(wing1)).toFloat())
                lineTo(tipX, tipY)
                lineTo(tipX + (headLen * cos(wing2)).toFloat(), tipY + (headLen * sin(wing2)).toFloat())
            }
            drawPath(
                path = arrowPath,
                color = palette.ink,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.title.copy(
                fontSize = 18.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = palette.ink,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
