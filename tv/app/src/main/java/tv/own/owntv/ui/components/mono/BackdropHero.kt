package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn
import tv.own.owntv.ui.theme.ownTvTween

private const val FADE_MS = 300
internal val HERO_TEXT_WIDTH = 440.dp

/**
 * How much of the page colour lies over the picture where text sits on it. `HeroScrimContrastTest` holds
 * these to a contrast of 4.5 against the worst picture a theme can meet.
 */
internal object HeroScrim {
    /** Behind the top bar. */
    const val TOP = 0.88f

    /** Behind the title and the lines under it. */
    const val SIDE = 0.90f
}

/** What the hero shows: one title's, or one channel's, artwork and facts. */
@Immutable
data class HeroContent(
    val title: String,
    /** A wide picture. Never a portrait poster: without one the page colour shows. */
    val backdrop: Any?,
    val description: String? = null,
    val year: String? = null,
    val rating: Double? = null,
    val ratingSource: RatingSource = RatingSource.IMDB,
    /** What follows the rating: duration, genre, times, time left. Only what is known. */
    val details: List<String> = emptyList(),
    /** 0 to 1, for what is partly watched or on air. */
    val progress: Float? = null,
)

/**
 * One title over its backdrop, which fades into the page at the bottom and behind the text.
 *
 * A new [content] crossfades in, picture and words together, once its picture has loaded. No more than two
 * pictures are held, each decoded at the size it is drawn. [footer] sits under the text, does not fade
 * with it, and is given what is on screen at that moment. The text ends [textBottom] above the lower edge.
 */
@Composable
fun BackdropHero(
    content: HeroContent,
    footerHeight: Dp,
    textBottom: Dp,
    titleLines: Int,
    descriptionLines: Int,
    modifier: Modifier = Modifier,
    footer: @Composable BoxScope.(shown: HeroContent) -> Unit = {},
) {
    val spacing = MonoThemeTokens.spacing
    var shown by remember { mutableStateOf(content) }
    var incoming by remember { mutableStateOf<HeroContent?>(null) }
    var loaded by remember { mutableStateOf<HeroContent?>(null) }
    val fade = remember { Animatable(0f) }
    val animate = animationsOn
    val spec = ownTvTween<Float>(FADE_MS)
    LaunchedEffect(content) {
        if (content == shown) {
            incoming = null
            return@LaunchedEffect
        }
        fade.snapTo(0f)
        loaded = null
        incoming = content
        if (content.backdrop != null) snapshotFlow { loaded }.first { it == content }
        if (animate) fade.animateTo(1f, spec)
        shown = content
        incoming = null
    }
    Box(modifier.fillMaxWidth()) {
        listOfNotNull(shown, incoming).distinct().forEach { layer ->
            key(layer) {
                HeroLayer(
                    layer,
                    textBottom = textBottom,
                    titleLines = titleLines,
                    descriptionLines = descriptionLines,
                    barBottom = spacing.tvSafeVertical + footerHeight,
                    onLoaded = { loaded = layer },
                    // Each layer is opaque, so one fading in over the other is a crossfade.
                    modifier = Modifier.graphicsLayer { alpha = if (layer == shown) 1f else fade.value },
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = spacing.md)
                .height(footerHeight),
            contentAlignment = Alignment.CenterStart,
        ) { footer(shown) }
    }
}

@Composable
private fun HeroLayer(
    content: HeroContent,
    textBottom: Dp,
    titleLines: Int,
    descriptionLines: Int,
    barBottom: Dp,
    onLoaded: () -> Unit,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Box(modifier.fillMaxSize().background(colors.background)) {
        if (content.backdrop != null) Backdrop(content.backdrop, colors.background, barBottom, onLoaded)
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = textBottom)
                .width(HERO_TEXT_WIDTH),
        ) {
            // Medium: above 500 this font's ellipsis on a cut Arabic line is measured too narrow and
            // loses dots.
            MonoText(
                content.title,
                style = typography.title.copy(fontWeight = FontWeight.Medium),
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            MetadataLine(content)
            if (descriptionLines > 0) {
                Spacer(Modifier.height(spacing.xs))
                MonoText(
                    content.description.orEmpty(),
                    style = typography.body,
                    maxLines = descriptionLines,
                    minLines = descriptionLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** "2025 · IMDb 8.9 · 1h 52m · Drama", with only the parts there are. */
@Composable
private fun MetadataLine(content: HeroContent) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.Normal)
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    val rated = content.year != null || content.rating != null
    // Parts, not one string, so that each keeps its own direction.
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        // Holds the line's height when there is nothing to say.
        RatingLabel(content.year, content.rating, content.ratingSource)
        content.details.forEachIndexed { index, detail ->
            if (rated || index > 0) MonoText(dot, style = style, color = colors.onSurfaceMuted, maxLines = 1)
            MonoText(detail, style = style, color = colors.onSurfaceMuted, maxLines = 1)
        }
    }
}

/** The picture, with the page colour laid over it where words sit on it and where it ends. */
@Composable
private fun Backdrop(image: Any, page: Color, barBottom: Dp, onLoaded: () -> Unit) {
    val context = LocalContext.current
    val request = remember(image, context) {
        ImageRequest.Builder(context)
            .data(image)
            .crossfade(false)
            .precision(Precision.EXACT)
            // Screen-sized pictures: only the ones on screen are kept.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { onLoaded() },
        onError = { onLoaded() },
        modifier = Modifier.fillMaxSize().drawWithCache {
            val rtl = layoutDirection == LayoutDirection.Rtl
            val textEnd = ((HERO_TEXT_WIDTH + 48.dp).toPx() / size.width).coerceAtMost(1f)
            // The fade takes what is left of the width when a high UI Zoom leaves little.
            val step = ((1f - textEnd) / 4f).coerceAtMost(0.10f)
            // Eased out: a straight ramp shows a line where it ends.
            val side = Brush.horizontalGradient(
                0f to page.copy(alpha = 0.96f),
                textEnd to page.copy(alpha = HeroScrim.SIDE),
                textEnd + step * 1 to page.copy(alpha = 0.62f),
                textEnd + step * 2 to page.copy(alpha = 0.32f),
                textEnd + step * 3 to page.copy(alpha = 0.10f),
                textEnd + step * 4 to page.copy(alpha = 0f),
                startX = if (rtl) size.width else 0f,
                endX = if (rtl) 0f else size.width,
            )
            // Full strength down to the bar's lower edge, however much of the picture that is.
            val bar = (barBottom.toPx() / size.height).coerceAtMost(0.7f)
            val top = Brush.verticalGradient(
                0f to page.copy(alpha = 0.92f),
                bar to page.copy(alpha = HeroScrim.TOP),
                bar + 0.08f to page.copy(alpha = 0.55f),
                bar + 0.16f to page.copy(alpha = 0.20f),
                bar + 0.24f to page.copy(alpha = 0f),
            )
            val bottom = Brush.verticalGradient(
                0.50f to page.copy(alpha = 0f),
                0.65f to page.copy(alpha = 0.18f),
                0.78f to page.copy(alpha = 0.50f),
                0.90f to page.copy(alpha = 0.85f),
                1f to page,
            )
            onDrawWithContent {
                drawContent()
                drawRect(side)
                drawRect(top)
                drawRect(bottom)
            }
        },
    )
}
