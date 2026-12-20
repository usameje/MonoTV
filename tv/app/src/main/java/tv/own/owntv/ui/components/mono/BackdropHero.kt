package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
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
private val DARK_CINEMATIC_SCRIM = Color(0xFF06070A)
private val HERO_PROGRESS_WIDTH = 200.dp
private val BROWSE_LOGO_MAX_HEIGHT = 56.dp
private const val FACTS_DESCRIPTION_LINES = 2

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
    val ratingSource: RatingSource = RatingSource.PROVIDER,
    /** What follows the rating: duration, genre, times, time left. Only what is known. */
    val details: List<String> = emptyList(),
    /** 0 to 1, for what is partly watched or on air. */
    val progress: Float? = null,
    /** Optional title logo art (shown in place of the text title when loaded). */
    val logo: Any? = null,
    /** Portrait poster fallback when [backdrop] is unavailable (drawn TopCenter under the scrim). */
    val posterFallback: Any? = null,
    /** Movies and Series: [details], then a two-line description, then the rating. */
    val factsFirst: Boolean = false,
)

/** A backdrop (or poster fallback), or the lack of one. */
private data class Picture(
    val image: Any?,
    val fallback: Any? = null,
    val topCrop: Boolean = false,
)

private fun HeroContent.toPicture(): Picture {
    val wide = backdrop?.takeUnless { (it as? String)?.isBlank() == true }
    val poster = posterFallback?.takeUnless { (it as? String)?.isBlank() == true }
    return if (wide != null) {
        Picture(image = wide, fallback = poster, topCrop = false)
    } else {
        Picture(image = poster, fallback = null, topCrop = poster != null)
    }
}

/**
 * The full screen behind a home page: a title's backdrop with, over it, the title's name, facts and
 * description, ending [textBottom] above the lower edge.
 *
 * A new [content] shows once its picture has loaded. The pictures crossfade; the words fade out before
 * the new ones fade in, so the two are never on screen together. No more than two pictures are held,
 * each decoded at screen size. [rowTop] is where the row under the text begins, for the bottom gradient.
 * [footer] is given what is on screen at that moment.
 */
private class BackdropTransitionState(
    initial: HeroContent,
) {
    var picture by mutableStateOf(initial.toPicture())
    var incoming by mutableStateOf<Picture?>(null)
    var loaded by mutableStateOf<Picture?>(null)
    var words by mutableStateOf(initial)
    val pictureAlpha = Animatable(0f)
    val wordsAlpha = Animatable(1f)
}

@Composable
private fun rememberBackdropTransition(content: HeroContent): BackdropTransitionState {
    val state = remember { BackdropTransitionState(content) }
    val animate = animationsOn
    val pictureFade = ownTvTween<Float>(IMAGE_FADE_MS)
    val wordsFade = ownTvTween<Float>(TEXT_FADE_MS)
    LaunchedEffect(content) {
        val next = content.toPicture()
        if (next == state.picture) {
            state.incoming = null
        } else {
            state.pictureAlpha.snapTo(0f)
            state.loaded = null
            state.incoming = next
            if (next.image != null) snapshotFlow { state.loaded }.first { it == next }
        }
        coroutineScope {
            if (state.incoming != null) {
                launch {
                    if (animate) state.pictureAlpha.animateTo(1f, pictureFade)
                    state.picture = next
                    state.incoming = null
                }
            }
            if (state.words != content) {
                if (animate) state.wordsAlpha.animateTo(0f, wordsFade)
                state.words = content
            }
            if (animate) state.wordsAlpha.animateTo(1f, wordsFade) else state.wordsAlpha.snapTo(1f)
        }
    }
    return state
}

@Composable
fun BackdropHero(
    content: HeroContent,
    textBottom: Dp,
    rowTop: Dp,
    titleLines: Int,
    descriptionLines: Int,
    modifier: Modifier = Modifier,
    textTop: Dp? = null,
    showProgress: Boolean = false,
    /** The focused hero's trailer, behind the still backdrop until its first frame renders. */
    trailer: @Composable BoxScope.(onVideoVisible: (Boolean) -> Unit) -> Unit = {},
    footer: @Composable BoxScope.(shown: HeroContent) -> Unit = {},
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val transition = rememberBackdropTransition(content)
    var trailerVisible by remember { mutableStateOf(false) }
    val stillAlpha by animateFloatAsState(
        targetValue = if (trailerVisible) 0f else 1f,
        animationSpec = ownTvTween(IMAGE_FADE_MS),
    )
    val fading = Modifier.graphicsLayer {
        alpha = transition.wordsAlpha.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val textWidth = heroTextWidth(maxWidth)
        trailer { trailerVisible = it }
        StillBackdropLayers(
            picture = transition.picture,
            incoming = transition.incoming,
            pictureAlpha = { transition.pictureAlpha.value },
            stillAlpha = { stillAlpha },
            background = colors.background,
            onLoaded = { transition.loaded = it },
        )
        Box(Modifier.fillMaxSize().heroBackdropScrim(colors.background, textWidth, rowTop))
        val textAnchor = if (textTop != null) {
            Modifier.align(Alignment.TopStart).padding(start = spacing.tvSafeHorizontal, top = textTop)
        } else {
            Modifier.align(Alignment.BottomStart).padding(start = spacing.tvSafeHorizontal, bottom = textBottom)
        }
        HeroText(
            content = transition.words,
            titleLines = titleLines,
            descriptionLines = descriptionLines,
            logoMaxWidth = textWidth * 0.75f,
            browseMode = textTop != null,
            progress = transition.words.progress.takeIf { showProgress },
            modifier = textAnchor.width(textWidth).then(fading),
        )
        footer(transition.words)
    }
}

@Composable
private fun StillBackdropLayers(
    picture: Picture,
    incoming: Picture?,
    pictureAlpha: () -> Float,
    stillAlpha: () -> Float,
    background: Color,
    onLoaded: (Picture) -> Unit,
) {
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = stillAlpha() }) {
        listOfNotNull(picture, incoming).distinct().forEach { layer ->
            key(layer) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (layer == picture) 1f else pictureAlpha() }
                        .background(background),
                ) {
                    if (layer.image != null) {
                        BackdropImage(
                            image = layer.image,
                            topCrop = layer.topCrop,
                            fallback = layer.fallback,
                            onLoaded = { onLoaded(layer) },
                        )
                    }
                }
            }
        }
    }
}

/** Subtle feathered GPU radial glow behind TMDB PNG title logos so dark-ink marks stay legible. */
fun Modifier.monoLogoContrastHalo(glowColor: Color): Modifier = drawBehind {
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
    browseMode: Boolean,
    progress: Float?,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    var logoFailed by remember(content.logo) { mutableStateOf(false) }
    val baseLogoHeight = with(LocalDensity.current) { typography.title.lineHeight.toDp() } * titleLines
    val logoMaxHeight = when {
        content.factsFirst -> BROWSE_LOGO_MAX_HEIGHT
        browseMode -> min(baseLogoHeight, BROWSE_LOGO_MAX_HEIGHT)
        else -> baseLogoHeight
    }
    // The facts hero keeps its synopsis in every state, and gives up a title line for it.
    val headingLines = if (content.factsFirst) 1 else titleLines
    val synopsisLines = if (content.factsFirst) FACTS_DESCRIPTION_LINES else descriptionLines
    // Collapse whitespace/newlines so MonoText's FSI/PDI isolate covers the whole 2-line synopsis.
    val synopsis = remember(content.description) { collapseWhitespace(content.description) }
    Column(modifier, horizontalAlignment = Alignment.Start) {
        HeroHeading(
            title = content.title,
            logo = content.logo.takeUnless { logoFailed },
            titleLines = headingLines,
            logoMaxWidth = logoMaxWidth,
            logoMaxHeight = logoMaxHeight,
            onLogoError = { logoFailed = true },
        )
        Spacer(Modifier.height(spacing.sm))
        if (content.factsFirst) FactsLine(content.details) else MetadataLine(content)
        if (synopsisLines > 0) {
            Spacer(Modifier.height(spacing.md))
            MonoText(
                synopsis,
                modifier = Modifier.fillMaxWidth(),
                style = typography.body,
                color = colors.onSurfaceMuted,
                maxLines = synopsisLines,
                minLines = synopsisLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (content.factsFirst) {
            Spacer(Modifier.height(spacing.sm))
            // Holds its height without a rating too.
            RatingLabel(null, positiveRatingOrNull(content.rating), content.ratingSource, contentColor = colors.onSurfaceMuted)
        }
        if (progress != null) {
            Spacer(Modifier.height(HERO_PROGRESS_TOP_GAP))
            HeroProgress(progress, Modifier)
        }
    }
}

@Composable
private fun HeroHeading(
    title: String,
    logo: Any?,
    titleLines: Int,
    logoMaxWidth: Dp,
    logoMaxHeight: Dp,
    onLogoError: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val hasLogo = logo != null && (logo as? String)?.isBlank() != true
    if (hasLogo) {
        Box(
            modifier = Modifier.monoLogoContrastHalo(colors.onBackground),
            contentAlignment = Alignment.CenterStart,
        ) {
            AsyncImage(
                model = logo,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { onLogoError() },
                modifier = Modifier
                    .widthIn(max = logoMaxWidth)
                    .heightIn(max = logoMaxHeight),
            )
        }
    } else {
        MonoText(
            title,
            modifier = Modifier.fillMaxWidth(),
            style = typography.title,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun collapseWhitespace(raw: String?): String {
    if (raw.isNullOrBlank()) return String()
    val out = StringBuilder(raw.length)
    var inSpace = true
    for (ch in raw) {
        if (ch.isWhitespace()) {
            if (!inSpace) {
                out.append(' ')
                inSpace = true
            }
        } else {
            out.append(ch)
            inSpace = false
        }
    }
    return out.toString().trimEnd()
}

@Composable
private fun HeroProgress(progress: Float, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.width(HERO_PROGRESS_WIDTH).height(HERO_PROGRESS_HEIGHT).drawBehind {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(colors.surfaceVariant, cornerRadius = radius)
            val done = size.width * progress.coerceIn(0f, 1f)
            drawRoundRect(colors.accent, Offset(if (rtl) size.width - done else 0f, 0f), Size(done, size.height), radius)
        },
    )
}

/** "Drama, Crime · 1h 52m · 2025 · R" */
@Composable
private fun FactsLine(facts: List<String>) {
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    MonoText(
        facts.joinToString("  $dot  ").westernDigits(),
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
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
        RatingLabel(content.year, validRating, content.ratingSource, contentColor = colors.onSurfaceMuted)
        content.details.forEachIndexed { index, detail ->
            if (rated || index > 0) MonoText(dot, style = style, color = colors.onSurfaceMuted, maxLines = 1)
            MonoText(detail.westernDigits(), style = style, color = colors.onSurfaceMuted, maxLines = 1)
        }
    }
}

/** The static backdrop image (or TopCenter-cropped poster fallback), decoded at screen size. */
@Composable
private fun BackdropImage(
    image: Any,
    topCrop: Boolean,
    fallback: Any?,
    onLoaded: () -> Unit,
) {
    val context = LocalContext.current
    var useFallback by remember(image, fallback) { mutableStateOf(false) }
    val activeImage = if (useFallback && fallback != null) fallback else image
    val activeTopCrop = topCrop || (useFallback && fallback != null)
    val request = remember(activeImage, context) {
        ImageRequest.Builder(context)
            .data(activeImage)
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
        alignment = if (activeTopCrop) Alignment.TopCenter else Alignment.Center,
        onSuccess = { onLoaded() },
        onError = {
            if (!useFallback && fallback != null) useFallback = true else onLoaded()
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * Crisp directional scrim drawn above both the static backdrop and the inline trailer. Keeps the
 * open artwork side vibrant (0% wash) while holding >= 4.5:1 contrast behind text and rows.
 */
@Composable
private fun Modifier.heroBackdropScrim(page: Color, textWidth: Dp, rowTop: Dp): Modifier {
    val safe = MonoThemeTokens.spacing.tvSafeHorizontal
    val scrimEdge = if (page.luminance() < 0.2f) DARK_CINEMATIC_SCRIM else page
    return drawWithCache {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val textMid = ((safe + textWidth * 0.45f).toPx() / size.width).coerceIn(0.18f, 0.55f)
        val textEnd = ((safe + textWidth).toPx() / size.width).coerceIn(textMid + 0.08f, 0.85f)
        val fadeEnd = (textEnd + ((1f - textEnd) * 0.40f).coerceAtMost(0.16f)).coerceAtMost(1f)
        val top = Brush.verticalGradient(
            0f to scrimEdge.copy(alpha = 0.55f),
            0.18f to scrimEdge.copy(alpha = 0f),
        )
        val side = Brush.horizontalGradient(
            0f to page.copy(alpha = 0.94f),
            textMid to scrimEdge.copy(alpha = HeroScrim.SIDE),
            textEnd to scrimEdge.copy(alpha = 0.46f),
            fadeEnd to scrimEdge.copy(alpha = 0f),
            startX = if (rtl) size.width else 0f,
            endX = if (rtl) 0f else size.width,
        )
        val row = (rowTop.toPx() / size.height).coerceIn(0.25f, 0.9f)
        val bottom = Brush.verticalGradient(
            (row - 0.14f).coerceAtLeast(0f) to scrimEdge.copy(alpha = 0f),
            (row - 0.06f).coerceAtLeast(0f) to scrimEdge.copy(alpha = 0.48f),
            row to page.copy(alpha = HeroScrim.BOTTOM),
            (row + 0.12f).coerceAtMost(1f) to page.copy(alpha = 0.96f),
            1f to page.copy(alpha = 0.98f),
        )
        onDrawBehind {
            drawRect(top)
            drawRect(side)
            drawRect(bottom)
        }
    }
}
