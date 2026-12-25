package tv.own.owntv.mobile.ui.player

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.mobile.ui.screens.live.LiveTuner
import tv.own.owntv.mobile.ui.theme.asComposeFamily
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.SubtitleOutput
import tv.own.owntv.player.SurfaceFrameRate
import tv.own.owntv.player.ZoomMode

private const val SURFACE_LAYOUT_NUDGES = 30
private const val SURFACE_LAYOUT_NUDGE_MS = 100L

internal enum class MobileSubtitleOverlayKind { NONE, TEXT, CUES }

/**
 * Decides which subtitle overlay, if any, is mounted over the video surface.
 *
 * Returning [MobileSubtitleOverlayKind.NONE] mounts ZERO overlay view — crucial for direct scan-out,
 * where even an empty `SubtitleView` over a `SurfaceView` knocks 4K playback onto GPU composition.
 */
internal fun resolveMobileSubtitleOverlayKind(output: SubtitleOutput): MobileSubtitleOverlayKind =
    when (output) {
        SubtitleOutput.None -> MobileSubtitleOverlayKind.NONE
        is SubtitleOutput.Text -> MobileSubtitleOverlayKind.TEXT
        is SubtitleOutput.Cues -> MobileSubtitleOverlayKind.CUES
    }

internal fun resolveVideoStageEngine(
    liveOnExo: Boolean,
    previewing: Boolean,
    exoEngine: PlaybackEngine,
    primaryEngine: PlaybackEngine,
): PlaybackEngine = if (liveOnExo || previewing) exoEngine else primaryEngine

/**
 * The picture: the engine's output surface, the zoom the user chose, and whichever subtitle layer the
 * engine is currently using.
 *
 * Used across Live TV's preview, the TV Guide preview, the fullscreen player, the docked mini player,
 * and the floating window — resolving the active engine in one place so every view always binds the
 * engine that holds the stream.
 */
@Composable
fun VideoStage(
    modifier: Modifier = Modifier,
    subtitleScale: Float = 1f,
    /**
     * Ignore the zoom the user chose and use this instead.
     *
     * The floating window passes FIT. A zoom is a choice about a *screen* — "crop this film to fill my
     * television" — and carrying it into a 176dp window is nonsense: ORIGINAL there means a 1920px
     * frame inside a 460px window, showing a quarter of the picture with no way to see it is cropped.
     */
    zoomOverride: ZoomMode? = null,
    /**
     * Settings → Auto frame rate, seamless switches only. Passed only by the full
     * screen player, as the setting's description says: the smaller views keep the screen's own rate,
     * and leaving full screen hands it back.
     */
    autoFrameRate: Boolean = false,
    tuner: LiveTuner = koinInject(),
) {
    // Which engine holds the picture. Resolved HERE rather than passed in, and that is the whole
    // point: this composable is used across Live TV's preview, the guide preview, full screen, the
    // docked mini player and the floating window — resolving once here ensures every view binds the
    // engine actually holding the stream.
    val liveOnExo by tuner.liveOnExo.collectAsStateWithLifecycle()
    // Live TV's preview pane is always ExoPlayer's (core's preview), before any tune says so.
    val previewing by tuner.previewing.collectAsStateWithLifecycle()
    val activeEngine = resolveVideoStageEngine(
        liveOnExo = liveOnExo,
        previewing = previewing,
        exoEngine = tuner.exoEngine,
        primaryEngine = tuner.player,
    )
    VideoStage(
        engine = activeEngine,
        modifier = modifier,
        subtitleScale = subtitleScale,
        zoomOverride = zoomOverride,
        autoFrameRate = autoFrameRate,
    )
}

/**
 * Unified video surface host for any [PlaybackEngine].
 *
 * Switches on [PlaybackEngine.surfaceResetToken], [PlaybackEngine.subtitleOutput], and
 * [PlaybackEngine.transitionFrame] with zero engine-type branching.
 */
@Composable
fun VideoStage(
    engine: PlaybackEngine,
    modifier: Modifier = Modifier,
    subtitleScale: Float = 1f,
    zoomOverride: ZoomMode? = null,
    autoFrameRate: Boolean = false,
) {
    val aspect by engine.videoAspect.collectAsStateWithLifecycle()
    val videoSize by engine.videoSize.collectAsStateWithLifecycle()
    val chosenZoom by engine.zoomMode.collectAsStateWithLifecycle()
    val zoom = zoomOverride ?: chosenZoom

    // Only the full-screen stage touches auto frame rate — a smaller stage still composed underneath
    // (the channel screen) must not switch it off in the middle of full screen.
    if (autoFrameRate) {
        DisposableEffect(engine) {
            engine.setAutoFrameRateEnabled(true)
            onDispose { engine.setAutoFrameRateEnabled(false) }
        }
    }

    // Keeping the screen awake is MainActivity's job, not this composable's: multiple stages exist and
    // they hand the stream to one another, so whichever one was disposed last won.

    BoxWithConstraints(
        modifier.background(Color.Black).clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val viewModifier = Modifier.videoZoom(zoom, aspect, videoSize, maxWidth, maxHeight)
        val surfaceResetToken by engine.surfaceResetToken.collectAsStateWithLifecycle()
        // The new SurfaceView gets its surface only once the window lays it out, and with nothing on screen
        // changing no frame may come: the waiting load would not start until the next touch. Ask for
        // layout until the surface arrives.
        val hostView = LocalView.current
        LaunchedEffect(engine, surfaceResetToken) {
            if (surfaceResetToken == 0) return@LaunchedEffect
            repeat(SURFACE_LAYOUT_NUDGES) {
                hostView.requestLayout()
                hostView.invalidate()
                delay(SURFACE_LAYOUT_NUDGE_MS)
                if (engine.hasAttachedSurface) return@LaunchedEffect
            }
        }
        val fps by engine.videoFps.collectAsStateWithLifecycle()
        // key(engine, surfaceResetToken): when the active engine changes or bumps the token, this
        // whole view is disposed and rebuilt, making a genuinely FRESH Surface. Some decoders only
        // recover on one.
        key(engine, surfaceResetToken) {
            AndroidView(
                modifier = viewModifier,
                factory = { ctx -> PlayerSurfaceView(ctx, engine) },
                update = { it.applyVideoFrameRate(if (autoFrameRate) fps ?: 0f else 0f) },
            )
        }
        // Mounted ONLY when SubtitleOutput is non-None: putting any view over the SurfaceView knocks
        // it off the hardware-overlay path, which turns 4K into a slideshow.
        val subtitleOutput by engine.subtitleOutput.collectAsStateWithLifecycle()
        when (resolveMobileSubtitleOverlayKind(subtitleOutput)) {
            MobileSubtitleOverlayKind.NONE -> Unit
            MobileSubtitleOverlayKind.CUES -> {
                val cues = (subtitleOutput as SubtitleOutput.Cues).cues
                StyledSubtitleView(cues = cues, modifier = viewModifier)
            }
            MobileSubtitleOverlayKind.TEXT -> {
                val line = (subtitleOutput as SubtitleOutput.Text).line
                SubtitleOverlayText(line = line, modifier = viewModifier, sizeScale = subtitleScale)
            }
        }
        // The last frame, held over the surface during a backend swap so the decoder change does not
        // flash black. Cleared on the incoming engine's first frame.
        val freeze by engine.transitionFrame.collectAsStateWithLifecycle()
        freeze?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                modifier = viewModifier,
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

private class PlayerSurfaceView(context: Context, private val engine: PlaybackEngine) :
    SurfaceView(context), SurfaceHolder.Callback {

    private var pendingFps = 0f

    init {
        holder.addCallback(this)
    }

    /** Seamless-only frame-rate hint; re-applied on each fps change and on a surface re-create. */
    fun applyVideoFrameRate(fps: Float) {
        if (fps == pendingFps) return
        pendingFps = fps
        val surface = holder.surface ?: return
        SurfaceFrameRate.apply(surface, fps, seamlessOnly = true)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        engine.attachSurface(holder.surface)
        if (pendingFps > 0f) {
            val surface = holder.surface ?: return
            SurfaceFrameRate.apply(surface, pendingFps, seamlessOnly = true)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
        engine.setSurfaceSize(width, height)

    // This app has multiple views of one stream, and the outgoing one is destroyed AFTER the incoming
    // one has attached — so the detach names its own surface and does nothing once it is stale.
    override fun surfaceDestroyed(holder: SurfaceHolder) = engine.detachSurface(holder.surface)
}

private const val ZOOM_CROP_FACTOR = 1.2f

/**
 * Zoom / aspect, done by **sizing the surface** inside a clipped black box rather than by asking the
 * engine to scale — the engine always fills its surface edge to edge. The same math as the TV app's,
 * so a channel zoomed on the phone and on the television look alike.
 *
 * Must be called inside a [BoxWithConstraints] so the container's [maxWidth]/[maxHeight] can be passed.
 */
@Composable
private fun Modifier.videoZoom(
    zoom: ZoomMode,
    aspect: Float?,
    videoSize: Pair<Int, Int>?,
    maxWidth: Dp,
    maxHeight: Dp,
): Modifier {
    if (aspect == null || aspect <= 0f) return fillMaxSize() // no dimensions yet
    val containerAspect = maxWidth.value / maxHeight.value
    return when (zoom) {
        ZoomMode.STRETCH -> fillMaxSize()
        ZoomMode.ORIGINAL -> {
            val vs = videoSize
            if (vs != null && vs.first > 0 && vs.second > 0) {
                // requiredSize, not size: a 4K frame on a smaller screen must be allowed to overflow
                // the container, and plain size() is clamped back to the incoming constraint.
                with(LocalDensity.current) { requiredSize(vs.first.toDp(), vs.second.toDp()) }
            } else {
                aspectRatio(aspect)
            }
        }
        ZoomMode.FILL -> {
            // Take the letterboxed fit box and scale it past the container on every side; the parent
            // clips the excess. Visible even when the video's aspect already matches the screen's.
            val fitWidthDriven = aspect >= containerAspect
            val fitW = if (fitWidthDriven) maxWidth.value else maxHeight.value * aspect
            val fitH = if (fitWidthDriven) maxWidth.value / aspect else maxHeight.value
            requiredWidth((fitW * ZOOM_CROP_FACTOR).dp).requiredHeight((fitH * ZOOM_CROP_FACTOR).dp)
        }
        else -> {
            val targetAspect = zoom.forcedAspect ?: aspect // FIT keeps the video's own shape
            if (targetAspect >= containerAspect) {
                width(maxWidth).height((maxWidth.value / targetAspect).dp)
            } else {
                height(maxHeight).width((maxHeight.value * targetAspect).dp)
            }
        }
    }
}

/**
 * Text subtitles on the direct-render path: the decoder owns the surface there, so mpv cannot draw
 * its own, and the player publishes the active line for the app to render instead.
 */
@Composable
private fun SubtitleOverlayText(line: String, modifier: Modifier = Modifier, sizeScale: Float = 1f) {
    val settings = koinInject<SettingsRepository>()
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scale by settings.subtitleScaleMpv.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val font by settings.subtitleFont.collectAsStateWithLifecycle(initialValue = null)
    val colorHex by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val position by settings.subtitlePosition
        .collectAsStateWithLifecycle(initialValue = SubtitleStyle.Position.DEFAULT)
    val bgOpacity by settings.subtitleBgOpacity
        .collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)

    val textScale = if (styleOn) scale else SubtitleStyle.SCALE_DEFAULT
    val textColor =
        if (styleOn && SubtitleStyle.hasColor(colorHex)) Color(SubtitleStyle.colorArgb(colorHex)) else Color.White
    val boxColor = if (styleOn && SubtitleStyle.hasOpacity(bgOpacity)) {
        Color(SubtitleStyle.backgroundArgb(bgOpacity))
    } else {
        Color.Black.copy(alpha = 0.45f)
    }
    val anchor = if (styleOn) position else SubtitleStyle.Position.DEFAULT
    val tallLines = styleOn && font?.needsTallLines == true
    val fontSizeSp = 18f * textScale * sizeScale
    val lineHeightSp = if (tallLines) fontSizeSp * 1.5f else 23f * textScale * sizeScale
    val baseVerticalPad = 4.dp * sizeScale
    val extraVerticalPad = if (boxColor.alpha > 0f && textScale > 1f) baseVerticalPad * (textScale - 1f) else 0.dp
    val innerVerticalPad = baseVerticalPad + extraVerticalPad
    val baseOuterVerticalPad = (if (anchor.isTop) 24.dp else 32.dp) * sizeScale
    val outerVerticalPad = (baseOuterVerticalPad - extraVerticalPad).coerceAtLeast(0.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                horizontal = 24.dp * sizeScale,
                vertical = outerVerticalPad,
            ),
        contentAlignment = anchor.alignment(),
    ) {
        Text(
            text = line,
            textAlign = anchor.textAlign(),
            overflow = TextOverflow.Visible,
            style = TextStyle(
                color = textColor,
                fontSize = fontSizeSp.sp,
                lineHeight = lineHeightSp.sp,
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Proportional,
                    trim = LineHeightStyle.Trim.Both,
                ),
                fontFamily = if (styleOn) font?.asComposeFamily() ?: FontFamily.SansSerif else FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                shadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 6f),
            ),
            modifier = Modifier
                .widthIn(max = 600.dp * sizeScale)
                .background(boxColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp * sizeScale, vertical = innerVerticalPad),
        )
    }
}

/** Media3's own subtitle view, with the user's appearance settings applied, for image subtitles. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StyledSubtitleView(cues: List<Cue>, modifier: Modifier = Modifier) {
    val settings = koinInject<SettingsRepository>()
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val colorHex by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val bgOpacity by settings.subtitleBgOpacity
        .collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)

    val customColor = styleOn && SubtitleStyle.hasColor(colorHex)
    val customBackground = styleOn && SubtitleStyle.hasOpacity(bgOpacity)
    val textScale = if (styleOn) scale else SubtitleStyle.SCALE_DEFAULT

    AndroidView(
        modifier = modifier,
        factory = { ctx -> SubtitleView(ctx) },
        update = { view ->
            val stock = CaptionStyleCompat.DEFAULT
            if (customColor || customBackground) {
                view.setApplyEmbeddedStyles(false)
                view.setStyle(
                    CaptionStyleCompat(
                        if (customColor) SubtitleStyle.colorArgb(colorHex) else stock.foregroundColor,
                        if (customBackground) SubtitleStyle.backgroundArgb(bgOpacity) else stock.backgroundColor,
                        android.graphics.Color.TRANSPARENT,
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        null,
                    ),
                )
            } else {
                view.setApplyEmbeddedStyles(true)
                view.setStyle(stock)
            }
            view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * textScale)
            view.setCues(cues)
        },
    )
}

private fun SubtitleStyle.Position.alignment(): Alignment = when {
    isTop && isLeft -> Alignment.TopStart
    isTop && isRight -> Alignment.TopEnd
    isTop -> Alignment.TopCenter
    isLeft -> Alignment.BottomStart
    isRight -> Alignment.BottomEnd
    else -> Alignment.BottomCenter
}

private fun SubtitleStyle.Position.textAlign(): TextAlign = when {
    isLeft -> TextAlign.Start
    isRight -> TextAlign.End
    else -> TextAlign.Center
}
