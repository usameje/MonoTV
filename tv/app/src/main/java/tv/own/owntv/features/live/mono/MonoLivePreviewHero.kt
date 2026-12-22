package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Fullscreen full-bleed ExoPlayer live preview layer (`Modifier.fillMaxSize()`, center-cropped
 * with zero black pillarboxes/letterbox edges) plus directional dark scrims fading smoothly into
 * `MonoThemeTokens.colors.background` over the lower EPG grid and behind the start-side rail.
 */
@Composable
internal fun MonoLivePreviewHero(
    channel: ChannelEntity?,
    previewEngine: LivePreviewEngine,
    showVideo: Boolean,
    topBarVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewState by previewEngine.state.collectAsStateWithLifecycle()
    val playing = showVideo &&
        previewState != LivePreviewEngine.State.IDLE &&
        previewState != LivePreviewEngine.State.ERROR
    LaunchedEffect(previewState) { if (previewState == LivePreviewEngine.State.PLAYING) LivePerf.previewPlaying() }
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(modifier.fillMaxSize().background(colors.background)) {
        if (playing) {
            ExoPreviewSurface(
                engine = previewEngine,
                centerCrop = true,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (channel != null) {
            Box(
                Modifier.fillMaxSize().padding(bottom = 260.dp),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogoTile(
                    logoUrl = channel.displayLogoUrl,
                    modifier = Modifier.size(96.dp, 64.dp),
                    fill = Color.Transparent,
                    surface = colors.background,
                ) {
                    OwnTVIcon(
                        OwnTVIcon.LIVE_TV,
                        tint = colors.onSurfaceMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        MonoPreviewScrims(background = colors.background, rtl = rtl, topBarVisible = topBarVisible)
    }
}

@Composable
private fun MonoPreviewScrims(
    background: Color,
    rtl: Boolean,
    topBarVisible: Boolean,
) {
    // Keep the top ~36–38% bright and edge-to-edge, then fade smoothly into Mono background over the EPG area.
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.00f to if (topBarVisible) background.copy(alpha = 0.72f) else background.copy(alpha = 0.14f),
                    0.12f to Color.Transparent,
                    0.30f to background.copy(alpha = 0.18f),
                    0.42f to background.copy(alpha = 0.80f),
                    0.54f to background.copy(alpha = 0.96f),
                    1.00f to background,
                ),
            ),
    )
    // Start-edge directional scrim (mirrored automatically in RTL) behind the 216dp category rail.
    val horizontalStops = if (rtl) {
        arrayOf(
            0.64f to Color.Transparent,
            0.84f to background.copy(alpha = 0.45f),
            1.00f to background.copy(alpha = 0.78f),
        )
    } else {
        arrayOf(
            0.00f to background.copy(alpha = 0.78f),
            0.16f to background.copy(alpha = 0.45f),
            0.36f to Color.Transparent,
        )
    }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(*horizontalStops)))
}
