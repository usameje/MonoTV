package tv.own.owntv.features.vod.mono

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import kotlinx.coroutines.delay
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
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

/**
 * Debounced top info strip above the rail & grid: shows category eyebrow + item count alongside
 * the focused movie/series title (or TMDB logo), year, monochrome rating, details, and 2-line plot.
 */
@Composable
internal fun MonoVodHeroStrip(
    hero: MonoVodHeroInfo?,
    categoryLabel: String,
    countText: String,
    topPadding: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableStateOf(hero) }
    LaunchedEffect(hero) {
        if (hero == null) {
            shown = null
        } else if (shown == null || shown?.id == hero.id) {
            shown = hero
        } else {
            delay(MonoBrowseMetrics.HeroDebounceMs)
            shown = hero
        }
    }
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val active = shown

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .padding(
                start = spacing.tvSafeHorizontal,
                end = spacing.tvSafeHorizontal,
                top = topPadding,
                bottom = spacing.sm,
            ),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            MonoVodEyebrow(categoryLabel, countText)
            Spacer(Modifier.height(spacing.xs))
            if (active != null) {
                MonoVodTitleOrLogo(active.title, active.logoUrl)
                Spacer(Modifier.height(4.dp))
                MonoVodMetaRow(active)
                val plot = active.overview?.trim()?.takeIf { it.isNotEmpty() }
                if (plot != null) {
                    Spacer(Modifier.height(4.dp))
                    MonoText(
                        text = plot,
                        style = typography.body,
                        color = colors.onSurfaceMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Content,
                        textAlign = TextAlign.Start,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonoVodEyebrow(
    categoryLabel: String,
    countText: String,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = categoryLabel,
            style = typography.meta,
            color = colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (countText.isNotBlank()) {
            MonoText(
                text = "·  ${countText.westernDigits()}",
                style = typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MonoVodTitleOrLogo(
    title: String,
    logoUrl: String?,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    val showLogo = !logoUrl.isNullOrBlank() && !logoFailed
    if (showLogo) {
        AsyncImage(
            model = logoUrl,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onError = { logoFailed = true },
            modifier = Modifier.heightIn(max = HERO_LOGO_MAX_HEIGHT).widthIn(max = HERO_LOGO_MAX_WIDTH),
        )
    } else {
        MonoText(
            text = title,
            style = typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
    }
}

@Composable
private fun MonoVodMetaRow(info: MonoVodHeroInfo) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val trailing = remember(info.details) {
        info.details.filter { it.isNotBlank() }.joinToString("  ·  ").westernDigits()
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!info.year.isNullOrBlank() || (info.rating != null && info.rating > 0.0)) {
            RatingLabel(
                year = info.year,
                rating = info.rating,
                source = info.ratingSource,
                contentColor = colors.onBackground,
            )
        }
        if (trailing.isNotBlank()) {
            MonoText(
                text = trailing,
                style = typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
    }
}
