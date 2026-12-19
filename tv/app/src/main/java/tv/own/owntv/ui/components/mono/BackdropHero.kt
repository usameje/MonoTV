package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Animatable
import tv.own.owntv.ui.shared.format.westernDigits
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.unit.min
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.BoxWithConstraints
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
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn
import tv.own.owntv.ui.theme.ownTvTween

private const val IMAGE_FADE_MS = 250

/** Half of a text change: out, then in. */
private const val TEXT_FADE_MS = 125
private val TEXT_MAX_WIDTH = 440.dp
private const val TEXT_SCREEN_FRACTION = 0.45f

/**
 * How much of the page colour lies over the picture where text sits on it. `HeroScrimContrastTest` holds
 * these to a contrast of 4.5 against the worst picture a theme can meet.
 */
internal object HeroScrim {
    /** Behind the top bar. */
    const val TOP = 0.88f

    /** Behind the title and the lines under it. */
    const val SIDE = 0.90f

    /** Behind the row's title and the card titles. */
    const val BOTTOM = 0.88f
}

/** The text column: at most 45% of the screen's width. */
internal fun heroTextWidth(screen: Dp): Dp = min(TEXT_MAX_WIDTH, screen * TEXT_SCREEN_FRACTION)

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
    /** Optional title logo art (shown in place of the text title when loaded). */
    val logo: Any? = null,
)

/** A backdrop, or the lack of one. */
private data class Picture(val image: Any?)

/**
 * The full screen behind a home page: a title's backdrop with, over it, the title's name, facts and
 * description, ending [textBottom] above the lower edge.
 *
 * A new [content] shows once its picture has loaded. The pictures crossfade; the words fade out before
 * the new ones fade in, so the two are never on screen together. No more than two pictures are held,
 * each decoded at screen size. [rowTop] is where the row under the text begins, for the bottom gradient.
 * [footer] is given what is on screen at that moment.
 */
@Composable
fun BackdropHero(
    content: HeroContent,
    textBottom: Dp,
    rowTop: Dp,
    titleLines: Int,
    descriptionLines: Int,
    modifier: Modifier = Modifier,
    showProgress: Boolean = false,
    /** The focused hero's trailer, behind the text and above the row. */
    trailer: @Composable BoxScope.() -> Unit = {},
    footer: @Composable BoxScope.(shown: HeroContent) -> Unit = {},
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var picture by remember { mutableStateOf(Picture(content.backdrop)) }
    var incoming by remember { mutableStateOf<Picture?>(null) }
    var loaded by remember { mutableStateOf<Picture?>(null) }
    var words by remember { mutableStateOf(content) }
    val pictureAlpha = remember { Animatable(0f) }
    val wordsAlpha = remember { Animatable(1f) }
    val animate = animationsOn
    val pictureFade = ownTvTween<Float>(IMAGE_FADE_MS)
    val wordsFade = ownTvTween<Float>(TEXT_FADE_MS)
    LaunchedEffect(content) {
        val next = Picture(content.backdrop)
        if (next == picture) {
            incoming = null
        } else {
            pictureAlpha.snapTo(0f)
            loaded = null
            incoming = next
            if (next.image != null) snapshotFlow { loaded }.first { it == next }
        }
        coroutineScope {
            if (incoming != null) {
                launch {
                    if (animate) pictureAlpha.animateTo(1f, pictureFade)
                    picture = next
                    incoming = null
                }
            }
            if (words != content) {
                if (animate) wordsAlpha.animateTo(0f, wordsFade)
                words = content
            }
            if (animate) wordsAlpha.animateTo(1f, wordsFade) else wordsAlpha.snapTo(1f)
        }
    }
    // Alpha on each drawing, not on a buffer of the node's size: Arabic reaches below the last line.
    val fading = Modifier.graphicsLayer {
        alpha = wordsAlpha.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val textWidth = heroTextWidth(maxWidth)
        listOfNotNull(picture, incoming).distinct().forEach { layer ->
            key(layer) {
                // Opaque, so one fading in over the other is a crossfade.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (layer == picture) 1f else pictureAlpha.value }
                        .background(colors.background),
                ) {
                    if (layer.image != null) {
                        Backdrop(layer.image, colors.background, textWidth, rowTop) { loaded = layer }
                    }
                }
            }
        }
        trailer()
        HeroText(
            words,
            titleLines,
            descriptionLines,
            logoMaxWidth = textWidth * 0.75f,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = textBottom)
                .width(textWidth)
                .then(fading),
        )
        val progress = words.progress
        if (showProgress && progress != null) {
            HeroProgress(
                progress,
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = spacing.tvSafeHorizontal, bottom = textBottom - spacing.sm - HERO_PROGRESS_HEIGHT)
                    .then(fading),
            )
        }
        footer(words)
    }
}

/** Subtle feathered GPU radial glow behind TMDB PNG title logos so dark-ink marks stay legible. */
internal fun Modifier.monoLogoContrastHalo(glowColor: Color): Modifier = drawBehind {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = maxOf(size.width, size.height) * 0.58f
    if (radius > 0f) {
        scale(scaleX = 1.45f, scaleY = 1.7f, pivot = center) {
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to glowColor.copy(alpha = 0.26f),
                    0.42f to glowColor.copy(alpha = 0.14f),
                    0.74f to glowColor.copy(alpha = 0.04f),
                    1.0f to Color.Transparent,
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}

@Composable
private fun HeroText(
    content: HeroContent,
    titleLines: Int,
    descriptionLines: Int,
    logoMaxWidth: Dp,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    var logoFailed by remember(content.logo) { mutableStateOf(false) }
    val logoMaxHeight = with(LocalDensity.current) { typography.title.lineHeight.toDp() } * titleLines
    val hasLogo = content.logo != null && (content.logo as? String)?.isBlank() != true && !logoFailed
    Column(modifier) {
        if (hasLogo) {
            Box(
                modifier = Modifier.monoLogoContrastHalo(colors.onBackground),
                contentAlignment = Alignment.CenterStart,
            ) {
                AsyncImage(
                    model = content.logo,
                    contentDescription = content.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .widthIn(max = logoMaxWidth)
                        .heightIn(max = logoMaxHeight),
                )
            }
        } else {
            MonoText(
                content.title,
                style = typography.title,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        MetadataLine(content)
        if (descriptionLines > 0) {
            Spacer(Modifier.height(spacing.md))
            MonoText(
                content.description.orEmpty(),
                style = typography.body,
                color = colors.onSurfaceMuted,
                maxLines = descriptionLines,
                minLines = descriptionLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeroProgress(progress: Float, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.width(240.dp).height(HERO_PROGRESS_HEIGHT).drawBehind {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(colors.surfaceVariant, cornerRadius = radius)
            val done = size.width * progress.coerceIn(0f, 1f)
            drawRoundRect(colors.accent, Offset(if (rtl) size.width - done else 0f, 0f), Size(done, size.height), radius)
        },
    )
}

/** "2025 · IMDb 8.9 · 1h 52m · Drama", with only the parts there are. */
@Composable
private fun MetadataLine(content: HeroContent) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.meta
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    val validRating = positiveRatingOrNull(content.rating)
    val rated = content.year != null || validRating != null
    // Parts, not one string, so that each keeps its own direction.
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        // Holds the line's height when there is nothing to say.
        RatingLabel(content.year, validRating, content.ratingSource)
        content.details.forEachIndexed { index, detail ->
            if (rated || index > 0) MonoText(dot, style = style, color = colors.onSurfaceMuted, maxLines = 1)
            MonoText(detail.westernDigits(), style = style, color = colors.onSurfaceMuted, maxLines = 1)
        }
    }
}

/** The picture, with the page colour laid softly over its text side and its lower part. */
@Composable
private fun Backdrop(image: Any, page: Color, textWidth: Dp, rowTop: Dp, onLoaded: () -> Unit) {
    val context = LocalContext.current
    val safe = MonoThemeTokens.spacing.tvSafeHorizontal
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
            val textEnd = ((safe + textWidth).toPx() / size.width).coerceAtMost(1f)
            // The fade takes what is left of the width when a high UI Zoom leaves little.
            val step = ((1f - textEnd) / 4f).coerceAtMost(0.08f)
            // Eased out: a straight ramp shows a line where it ends.
            val side = Brush.horizontalGradient(
                0f to page.copy(alpha = 0.95f),
                textEnd to page.copy(alpha = HeroScrim.SIDE),
                textEnd + step to page.copy(alpha = 0.62f),
                textEnd + step * 2 to page.copy(alpha = 0.32f),
                textEnd + step * 3 to page.copy(alpha = 0.10f),
                textEnd + step * 4 to page.copy(alpha = 0f),
                startX = if (rtl) size.width else 0f,
                endX = if (rtl) 0f else size.width,
            )
            // Full strength from the row's title down.
            val row = (rowTop.toPx() / size.height).coerceIn(0.25f, 0.9f)
            val bottom = Brush.verticalGradient(
                row - 0.22f to page.copy(alpha = 0f),
                row - 0.14f to page.copy(alpha = 0.25f),
                row - 0.07f to page.copy(alpha = 0.62f),
                row to page.copy(alpha = HeroScrim.BOTTOM),
                1f to page.copy(alpha = 0.95f),
            )
            onDrawWithContent {
                drawContent()
                drawRect(side)
                drawRect(bottom)
            }
        },
    )
}
