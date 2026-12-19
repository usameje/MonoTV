package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Full-bleed top live video preview (~36–38% viewport height) with drawn gradient scrims fading
 * smoothly into `MonoThemeTokens.colors.background` (zero floating box, zero blur, zero giant badges).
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
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(modifier.background(colors.background)) {
        if (!playing && channel != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ChannelLogoTile(
                    logoUrl = channel.displayLogoUrl,
                    modifier = Modifier.size(96.dp, 64.dp),
                    fill = Color.Transparent,
                    surface = colors.background,
                ) {
                    OwnTVIcon(OwnTVIcon.LIVE_TV, tint = colors.onSurfaceMuted.copy(alpha = 0.45f), modifier = Modifier.size(32.dp))
                }
            }
        }
        if (playing) {
            ExoPreviewSurface(engine = previewEngine, modifier = Modifier.fillMaxSize())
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
    // Seamless bottom fade into the Mono background so the category rail and EPG grid merge cleanly.
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to if (topBarVisible) background.copy(alpha = 0.72f) else Color.Transparent,
                    0.26f to Color.Transparent,
                    0.56f to background.copy(alpha = 0.42f),
                    0.86f to background.copy(alpha = 0.92f),
                    1.0f to background,
                ),
            ),
    )
    // Start-edge directional scrim (mirrored automatically in RTL).
    val horizontalStops = if (rtl) {
        arrayOf(
            0.55f to Color.Transparent,
            0.84f to background.copy(alpha = 0.55f),
            1.0f to background.copy(alpha = 0.88f),
        )
    } else {
        arrayOf(
            0.0f to background.copy(alpha = 0.88f),
            0.16f to background.copy(alpha = 0.55f),
            0.45f to Color.Transparent,
        )
    }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(*horizontalStops)))
}
