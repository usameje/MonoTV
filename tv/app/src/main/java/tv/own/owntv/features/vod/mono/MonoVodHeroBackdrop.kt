package tv.own.owntv.features.vod.mono

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val BACKDROP_FADE_MS = 240
private val HERO_LOGO_MAX_HEIGHT = 44.dp
private val HERO_LOGO_MAX_WIDTH = 280.dp

/**
 * Full-bleed static backdrop with directional + bottom scrims (zero blur, <= 2 decoded pictures),
 * matching `ForYouScreen` and `MonoLivePreviewHero`.
 */
@Composable
internal fun MonoVodHeroBackdrop(
    hero: MonoVodHeroInfo?,
    topBarVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val picture = remember(hero?.backdropUrl, hero?.posterFallbackUrl) {
        val wide = hero?.backdropUrl?.takeIf { it.isNotBlank() }
        val poster = hero?.posterFallbackUrl?.takeIf { it.isNotBlank() }
        if (wide != null) wide to false else poster to (poster != null)
    }
    Box(modifier.fillMaxSize().background(colors.background)) {
        Crossfade(
            targetState = picture,
            animationSpec = ownTvTween(BACKDROP_FADE_MS),
            label = "mono_vod_backdrop",
        ) { (url, topCrop) ->
            if (url != null) {
                val context = LocalContext.current
                val request = remember(url, context) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .precision(Precision.INEXACT)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = if (topCrop) Alignment.TopCenter else Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        MonoVodScrims(background = colors.background, rtl = rtl, topBarVisible = topBarVisible)
    }
}

@Composable
private fun MonoVodScrims(
    background: Color,
    rtl: Boolean,
    topBarVisible: Boolean,
) {
    // Keep upper ~34% bright so the focused title's backdrop shines, then fade into background over the grid.
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.00f to if (topBarVisible) background.copy(alpha = 0.78f) else background.copy(alpha = 0.24f),
                    0.12f to background.copy(alpha = 0.16f),
                    0.28f to background.copy(alpha = 0.34f),
                    0.42f to background.copy(alpha = 0.86f),
                    0.54f to background.copy(alpha = 0.97f),
                    1.00f to background,
                ),
            ),
    )
    val horizontalStops = if (rtl) {
        arrayOf(
            0.46f to Color.Transparent,
            0.72f to background.copy(alpha = 0.56f),
            1.00f to background.copy(alpha = 0.88f),
        )
    } else {
        arrayOf(
            0.00f to background.copy(alpha = 0.88f),
            0.28f to background.copy(alpha = 0.56f),
            0.54f to Color.Transparent,
        )
    }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(*horizontalStops)))
}
