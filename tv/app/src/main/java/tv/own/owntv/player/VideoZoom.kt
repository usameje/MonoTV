package tv.own.owntv.player

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Zoom/aspect sizing shared by every video surface via [PlayerVideoSurface]. The video engine always
 * fills its surface edge-to-edge, so zoom / letterbox / crop is done entirely by **sizing the surface
 * view itself** inside a clipped black box (the approach ExoPlayer/YouTube use). Identical math for
 * every backend ⇒ identical zoom behavior across live and VOD playback.
 *
 * Must be called inside a [androidx.compose.foundation.layout.BoxWithConstraints] scope so the caller can
 * pass the incoming [maxWidth]/[maxHeight] (the on-screen container).
 *
 * - [aspect] is the video's display aspect ratio (w/h, PAR-corrected). null/≤0 ⇒ no dimensions yet → fill.
 * - [videoSize] is the video's native pixel (w, h); used only by ORIGINAL (1:1) to render at true size.
 */
private const val ZOOM_CROP_FACTOR = 1.2f

internal sealed interface VideoBoxSpec {
    data object FillMax : VideoBoxSpec
    data class Aspect(val ratio: Float) : VideoBoxSpec
    data class RequiredPx(val widthPx: Int, val heightPx: Int) : VideoBoxSpec
    data class RequiredDp(val widthDp: Float, val heightDp: Float) : VideoBoxSpec
    data class ClampedDp(val widthDp: Float, val heightDp: Float) : VideoBoxSpec
}

internal fun computeVideoZoomSpec(
    zoom: ZoomMode,
    aspect: Float?,
    videoSize: Pair<Int, Int>?,
    maxWidthDp: Float,
    maxHeightDp: Float,
): VideoBoxSpec {
    if (aspect == null || aspect <= 0f) {
        // No video dimensions yet — just fill the slot.
        return VideoBoxSpec.FillMax
    }
    val containerAspect = maxWidthDp / maxHeightDp
    return when (zoom) {
        ZoomMode.STRETCH -> VideoBoxSpec.FillMax
        ZoomMode.ORIGINAL -> {
            if (videoSize != null && videoSize.first > 0 && videoSize.second > 0) {
                VideoBoxSpec.RequiredPx(videoSize.first, videoSize.second)
            } else {
                VideoBoxSpec.Aspect(aspect)
            }
        }
        ZoomMode.FILL -> {
            val fitWidthDriven = aspect >= containerAspect
            val fitW = if (fitWidthDriven) maxWidthDp else maxHeightDp * aspect
            val fitH = if (fitWidthDriven) maxWidthDp / aspect else maxHeightDp
            VideoBoxSpec.RequiredDp(fitW * ZOOM_CROP_FACTOR, fitH * ZOOM_CROP_FACTOR)
        }
        else -> {
            val targetAspect = zoom.forcedAspect ?: aspect // FIT keeps the video aspect
            val widthDriven = targetAspect >= containerAspect
            if (widthDriven) {
                VideoBoxSpec.ClampedDp(maxWidthDp, maxWidthDp / targetAspect)
            } else {
                VideoBoxSpec.ClampedDp(maxHeightDp * targetAspect, maxHeightDp)
            }
        }
    }
}

internal fun computeVideoCenterCropSpec(
    aspect: Float?,
    maxWidthDp: Float,
    maxHeightDp: Float,
): VideoBoxSpec {
    if (aspect == null || aspect <= 0f || maxWidthDp <= 0f || maxHeightDp <= 0f) {
        return VideoBoxSpec.FillMax
    }
    val containerAspect = maxWidthDp / maxHeightDp
    return if (aspect >= containerAspect) {
        VideoBoxSpec.RequiredDp(maxHeightDp * aspect, maxHeightDp)
    } else {
        VideoBoxSpec.RequiredDp(maxWidthDp, maxWidthDp / aspect)
    }
}

@Composable
fun Modifier.videoZoom(
    zoom: ZoomMode,
    aspect: Float?,
    videoSize: Pair<Int, Int>?,
    maxWidth: Dp,
    maxHeight: Dp,
): Modifier = applyVideoBoxSpec(computeVideoZoomSpec(zoom, aspect, videoSize, maxWidth.value, maxHeight.value))

/**
 * True full-bleed center-crop (`RESIZE_MODE_ZOOM` equivalent) that guarantees zero black
 * pillarboxes or letterbox edges for any stream aspect ratio inside a clipped container.
 */
@Composable
fun Modifier.videoCenterCrop(
    aspect: Float?,
    maxWidth: Dp,
    maxHeight: Dp,
): Modifier = applyVideoBoxSpec(computeVideoCenterCropSpec(aspect, maxWidth.value, maxHeight.value))

@Composable
private fun Modifier.applyVideoBoxSpec(spec: VideoBoxSpec): Modifier = when (spec) {
    VideoBoxSpec.FillMax -> fillMaxSize()
    is VideoBoxSpec.Aspect -> aspectRatio(spec.ratio)
    is VideoBoxSpec.RequiredPx -> {
        // requiredSize (not size): native pixel dims can exceed the container (e.g. a 4K frame on
        // a smaller output), and a plain size()/width()/height() modifier is clamped back down to
        // the incoming BoxWithConstraints max — it can shrink a box but never grow one past the
        // container. requiredSize ignores that ceiling so the view genuinely overflows and the
        // parent's clipToBounds() does the cropping.
        val density = LocalDensity.current
        with(density) { requiredSize(spec.widthPx.toDp(), spec.heightPx.toDp()) }
    }
    is VideoBoxSpec.RequiredDp -> requiredWidth(spec.widthDp.dp).requiredHeight(spec.heightDp.dp)
    is VideoBoxSpec.ClampedDp -> width(spec.widthDp.dp).height(spec.heightDp.dp)
}
