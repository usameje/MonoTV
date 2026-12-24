package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.ui.shared.components.MonoRatingBadge
import tv.own.owntv.ui.shared.components.RatingBadgeSize
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A title's 2:3 poster. When [showCaption] is true (for grids), its name, year and rating appear below
 * and long names scroll in focus. When [showCaption] is false (for Home rows), there is no text below;
 * a missing or failed poster falls back to the title on `surfaceVariant` inside the card.
 */
@Composable
fun PosterCard(
    title: String,
    image: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    year: String? = null,
    rating: Double? = null,
    ratingSource: RatingSource = RatingSource.PROVIDER,
    showCaption: Boolean = true,
    width: Dp = if (showCaption) CardSizes.posterWidth else CardSizes.homePosterWidth,
    height: Dp = if (showCaption) CardSizes.posterHeight else CardSizes.homePosterHeight,
    onLongClick: (() -> Unit)? = null,
    /** Shown when [image] does not load. */
    fallbackImage: Any? = null,
    onImageError: (() -> Unit)? = null,
    /** Drawn over the picture, inside its corners. */
    mark: (@Composable () -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.cardTitle
    val shape = MonoThemeTokens.shapes.medium
    var imageFailed by remember(image) { mutableStateOf(false) }
    var fallbackFailed by remember(fallbackImage) { mutableStateOf(false) }
    val shown = when {
        image != null && !imageFailed -> image
        fallbackImage != null && fallbackImage != image && !fallbackFailed -> fallbackImage
        else -> null
    }
    val hasPoster = shown != null
    FocusableCard(
        onClick = onClick,
        width = width,
        artworkHeight = height,
        modifier = modifier,
        onLongClick = onLongClick,
        caption = { focused ->
            if (showCaption) {
                Spacer(Modifier.height(spacing.md))
                TitleText(
                    title,
                    focused = focused,
                    style = style,
                    color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                )
                Spacer(Modifier.height(spacing.xs))
                PosterMeta(year, rating, ratingSource, if (focused) colors.onBackground else colors.onSurfaceMuted)
            }
        },
    ) {
        PosterArtwork(title, shown, hasPoster, style, shape, onError = {
            if (shown == image) {
                imageFailed = true
                onImageError?.invoke()
            } else {
                fallbackFailed = true
            }
        })
        if (mark != null) Box(Modifier.fillMaxSize().clip(shape)) { mark() }
    }
}

@Composable
private fun PosterArtwork(
    title: String,
    image: Any?,
    hasPoster: Boolean,
    style: TextStyle,
    shape: Shape,
    onError: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val picture = rememberFirstScreenPicture(if (hasPoster) image else null)
    Box(Modifier.fillMaxSize().clip(shape)) {
        if (hasPoster) {
            AsyncImage(
                model = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { picture?.done() },
                onError = {
                    picture?.done()
                    onError()
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(colors.surfaceVariant).padding(spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                MonoText(
                    title,
                    style = style,
                    color = colors.onBackground,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Year and the small rating badge under a card; the row keeps its height without either. */
@Composable
private fun PosterMeta(year: String?, rating: Double?, source: RatingSource, ink: Color) {
    val style = MonoThemeTokens.typography.meta
    Row(
        Modifier.heightIn(min = ratingLineHeight()),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (year != null) MonoText(year.westernDigits(), style = style, color = ink, maxLines = 1)
        MonoRatingBadge(rating, source, size = RatingBadgeSize.CARD, scoreColor = ink)
    }
}
