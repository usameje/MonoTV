package tv.own.owntv.player

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.ui.theme.asAndroidTypeface

private const val SURFACE_LAYOUT_NUDGES = 30
private const val SURFACE_LAYOUT_NUDGE_MS = 100L

internal enum class SubtitleOverlayKind { NONE, TEXT, CUES }

/**
 * Decides which subtitle overlay, if any, is mounted over the video surface.
 *
 * Returning [SubtitleOverlayKind.NONE] mounts ZERO overlay view — crucial for 4K TV direct scan-out,
 * where even an empty `SubtitleView` over a `SurfaceView` knocks playback onto GPU composition.
 */
internal fun resolveSubtitleOverlayKind(
    output: SubtitleOutput,
    showSubtitles: Boolean,
): SubtitleOverlayKind {
    if (!showSubtitles) return SubtitleOverlayKind.NONE
    return when (output) {
        SubtitleOutput.None -> SubtitleOverlayKind.NONE
        is SubtitleOutput.Text -> SubtitleOverlayKind.TEXT
        is SubtitleOutput.Cues -> SubtitleOverlayKind.CUES
    }
}

private class PlayerSurfaceView(context: Context, private val engine: PlaybackEngine) :
    SurfaceView(context), SurfaceHolder.Callback {

    private var pendingFps = 0f

    init {
        holder.addCallback(this)
    }

    /** Ask the display to switch to a refresh rate matching the video (TVs that support it drop the
     *  3:2-pulldown judder of 24fps content on a fixed 60Hz panel). Re-applied on each fps change and
     *  on surface (re)create. No-op below Android 11, or where the panel can't switch (harmless). */
    fun applyVideoFrameRate(fps: Float) {
        if (fps == pendingFps) return
        pendingFps = fps
        val surface = holder.surface ?: return
        SurfaceFrameRate.apply(surface, fps, seamlessOnly = false) // a TV may do a real mode switch
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        engine.attachSurface(holder.surface)
        if (pendingFps > 0f) {
            val surface = holder.surface ?: return
            SurfaceFrameRate.apply(surface, pendingFps, seamlessOnly = false) // re-assert after a surface recreate
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        engine.setSurfaceSize(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        engine.detachSurface(holder.surface)
    }
}

/**
 * Unified video surface host for any [PlaybackEngine] (full-screen VOD/live, mini-player, live
 * previews, and Multiview tiles).
 *
 * The decoder always fills the surface edge-to-edge, so zoom/aspect is done entirely by **sizing the
 * view itself** — see [Modifier.videoZoom] and [Modifier.videoCenterCrop].
 *
 * [useTextureView] draws through a [TextureView] instead of a [SurfaceView]. A SurfaceView punches a
 * hardware video-plane hole (essential for 4K/HDR direct scan-out on one full-screen picture), whereas
 * a TextureView is GPU-composited so multiple Multiview tiles never compete for a single video plane.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerVideoSurface(
    engine: PlaybackEngine,
    modifier: Modifier = Modifier,
    keepAwake: Boolean = false,
    // Settings › Picture › Frame rate: one switch for films and series, one for Live TV.
    // Previews and Multiview keep both false so display modes never switch while browsing.
    autoFrameRateFilms: Boolean = false,
    autoFrameRateLive: Boolean = false,
    // Auto frame rate's two film extras (Settings › Picture › Frame rate). Ignored on live.
    afrMatchResolution: Boolean = false,
    afrHoldSecs: Int = 0,
    useTextureView: Boolean = false,
    centerCrop: Boolean = false,
    showSubtitles: Boolean = true,
    /** Shrinks text subtitles and insets for the docked mini-player; 1f = full screen. */
    subtitleSizeScale: Float = 1f,
) {
    val aspect by engine.videoAspect.collectAsStateWithLifecycle()
    val videoSize by engine.videoSize.collectAsStateWithLifecycle()
    val zoom by engine.zoomMode.collectAsStateWithLifecycle()
    val fps by engine.videoFps.collectAsStateWithLifecycle()

    // Auto frame rate: keep Media3's own Surface.setFrameRate strategy AND the window-level
    // FrameRateController aligned with the active setting, and never fire AFR during previews.
    val film = engine.takeIf { !engine.isLiveContent }
    val autoFrameRate = if (film != null) autoFrameRateFilms else autoFrameRateLive
    LaunchedEffect(engine, autoFrameRate) { engine.setAutoFrameRateEnabled(autoFrameRate) }
    AutoFrameRateEffect(
        fps = fps,
        enabled = autoFrameRate,
        film = film,
        videoSize = videoSize,
        matchResolution = afrMatchResolution,
        holdSecs = afrHoldSecs,
    )

    BoxWithConstraints(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val viewModifier = if (centerCrop) {
            Modifier.videoCenterCrop(aspect, maxWidth, maxHeight)
        } else {
            Modifier.videoZoom(zoom, aspect, videoSize, maxWidth, maxHeight)
        }
        // key(engine, surfaceResetToken): when the engine switches or bumps the token, this whole
        // AndroidView is disposed and recreated — destroying the old Surface and making a FRESH one.
        // Hardware decoders (e.g. Realtek 4K) need a pristine Surface for back-to-back 4K sessions.
        val surfaceResetToken by engine.surfaceResetToken.collectAsStateWithLifecycle()
        // The new SurfaceView gets its surface only once the window lays it out, and nothing else may ask
        // for a frame: zapped by deep link or autoplay with no key pressed, the screen sat idle and the
        // waiting load never started until the next remote press. Ask for layout until the surface comes.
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
        key(engine, surfaceResetToken) {
            if (useTextureView) {
                PlayerTextureAndroidView(engine = engine, keepAwake = keepAwake, modifier = viewModifier)
            } else {
                AndroidView(
                    modifier = viewModifier,
                    factory = { ctx -> PlayerSurfaceView(ctx, engine) },
                    // The surface-level hint is part of AFR too: disabled when AFR is off so Android 11+
                    // TVs never perform an HDMI handshake the user disabled AFR to avoid.
                    update = { view ->
                        view.keepScreenOn = keepAwake
                        view.applyVideoFrameRate(if (autoFrameRate) fps ?: 0f else 0f)
                    },
                )
            }
        }
        // Subtitle overlay — mounted ONLY when SubtitleOutput is non-None, so 4K playback keeps its
        // direct hardware-overlay / scan-out path without an empty view sitting over the SurfaceView.
        val subtitleOutput by engine.subtitleOutput.collectAsStateWithLifecycle()
        when (resolveSubtitleOverlayKind(subtitleOutput, showSubtitles)) {
            SubtitleOverlayKind.NONE -> Unit
            SubtitleOverlayKind.CUES -> {
                val cues = (subtitleOutput as SubtitleOutput.Cues).cues
                StyledSubtitleView(cues = cues, modifier = viewModifier)
            }
            SubtitleOverlayKind.TEXT -> {
                val line = (subtitleOutput as SubtitleOutput.Text).line
                SubtitleOverlayText(line = line, modifier = Modifier.fillMaxSize(), sizeScale = subtitleSizeScale)
            }
        }
        // Freeze-frame: the last frame shown over the surface during a backend swap so the decoder
        // switch doesn't flash black. Same geometry as the surface; cleared on the incoming first frame.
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

@Composable
private fun PlayerTextureAndroidView(
    engine: PlaybackEngine,
    keepAwake: Boolean,
    modifier: Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                // The Surface is ours to make and ours to release: a TextureView hands out
                // a SurfaceTexture, not a Surface, and leaking one keeps a decoder alive.
                var surface: Surface? = null
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        surface = Surface(texture).also {
                            engine.attachSurface(it)
                            engine.setSurfaceSize(width, height)
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        engine.setSurfaceSize(width, height)
                    }

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        surface?.let { engine.detachSurface(it); it.release() }
                        surface = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
        update = { it.keepScreenOn = keepAwake },
    )
}

/**
 * Media3's [androidx.media3.ui.SubtitleView] with the user's subtitle appearance applied —
 * shared by Live TV (the default live engine) and the VOD image-subtitle handoff, so a subtitle
 * looks the same on both.
 *
 * Every option is independent, and each one that's left on "Default" (or the whole thing while the
 * master toggle is off) leaves this the plain, unstyled view it has always been. In particular
 * `applyEmbeddedStyles` is only switched off once a color or a background transparency is actually
 * chosen: that discards broadcaster CEA-608/teletext styling, which is the only way an override can
 * take effect — and exactly what is wanted, since the opaque black box comes from the broadcaster.
 * Whichever of the two is still on "Default" falls back to [androidx.media3.ui.CaptionStyleCompat]'s
 * own value rather than to the (now discarded) embedded one.
 *
 * **Position** re-anchors each cue. `bottomPaddingFraction` can't do it: it only moves cues without
 * an explicit `line`, which is precisely what embedded live captions *do* carry. Bitmap cues
 * (PGS/VOBSUB/DVB) are passed through untouched — they're pre-rendered images whose placement is
 * part of the picture.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun StyledSubtitleView(cues: List<androidx.media3.common.text.Cue>, modifier: Modifier = Modifier) {
    val settings = org.koin.compose.koinInject<SettingsRepository>()
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    // Media3 cues, so this is the ExoPlayer size — both the live ExoPlayer path and the VOD
    // image-subtitle handoff render through here.
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val font by settings.subtitleFont.collectAsStateWithLifecycle(initialValue = null)
    val colorHex by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val position by settings.subtitlePosition.collectAsStateWithLifecycle(initialValue = SubtitleStyle.Position.DEFAULT)
    val bgOpacity by settings.subtitleBgOpacity.collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)

    val customColor = styleOn && SubtitleStyle.hasColor(colorHex)
    val customBackground = styleOn && SubtitleStyle.hasOpacity(bgOpacity)
    val customFont = styleOn && font != null
    val customPosition = if (styleOn) position else SubtitleStyle.Position.DEFAULT
    val textScale = if (styleOn) scale else SubtitleStyle.SCALE_DEFAULT

    AndroidView(
        modifier = modifier,
        factory = { ctx -> androidx.media3.ui.SubtitleView(ctx) },
        update = { view ->
            val stock = androidx.media3.ui.CaptionStyleCompat.DEFAULT
            if (customColor || customBackground || customFont) {
                view.setApplyEmbeddedStyles(false)
                view.setStyle(
                    androidx.media3.ui.CaptionStyleCompat(
                        if (customColor) SubtitleStyle.colorArgb(colorHex) else stock.foregroundColor,
                        if (customBackground) SubtitleStyle.backgroundArgb(bgOpacity) else stock.backgroundColor,
                        android.graphics.Color.TRANSPARENT,
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        if (customFont) font?.asAndroidTypeface(view.context) else null,
                    ),
                )
            } else {
                view.setApplyEmbeddedStyles(true)
                view.setStyle(stock)
            }
            view.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * textScale)
            view.setCues(
                if (customPosition == SubtitleStyle.Position.DEFAULT) cues else cues.map { anchor(it, customPosition) },
            )
        },
    )
}

/** Re-anchor a text cue to one of the six fixed screen positions; bitmap cues pass through as-is. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun anchor(cue: androidx.media3.common.text.Cue, position: SubtitleStyle.Position): androidx.media3.common.text.Cue {
    if (cue.bitmap != null) return cue
    return cue.buildUpon()
        .setLine(SubtitleStyle.lineFraction(position), androidx.media3.common.text.Cue.LINE_TYPE_FRACTION)
        .setLineAnchor(
            if (position.isTop) androidx.media3.common.text.Cue.ANCHOR_TYPE_START
            else androidx.media3.common.text.Cue.ANCHOR_TYPE_END,
        )
        .setPosition(SubtitleStyle.positionFraction(position))
        .setPositionAnchor(
            when {
                position.isLeft -> androidx.media3.common.text.Cue.ANCHOR_TYPE_START
                position.isRight -> androidx.media3.common.text.Cue.ANCHOR_TYPE_END
                else -> androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE
            },
        )
        // Let the box wrap its text: a cue carrying an explicit width would otherwise still span the
        // screen, and left/right would look identical to center.
        .setSize(androidx.media3.common.text.Cue.DIMEN_UNSET)
        .setTextAlignment(
            when {
                position.isLeft -> android.text.Layout.Alignment.ALIGN_NORMAL
                position.isRight -> android.text.Layout.Alignment.ALIGN_OPPOSITE
                else -> android.text.Layout.Alignment.ALIGN_CENTER
            },
        )
        .build()
}
