package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import tv.own.owntv.ui.shared.components.RatingBadge
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A title's 2:3 poster with its name, year and rating underneath. */
@Composable
fun PosterCard(
    title: String,
    image: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    year: String? = null,
    rating: Double? = null,
    ratingSource: RatingSource = RatingSource.IMDB,
    onLongClick: (() -> Unit)? = null,
) = MediaCard(
    title, image, onClick, CardSizes.posterWidth, CardSizes.posterHeight,
    modifier, year, rating, ratingSource, onLongClick,
)

@Composable
internal fun MediaCard(
    title: String,
    image: Any?,
    onClick: () -> Unit,
    width: Dp,
    height: Dp,
    modifier: Modifier,
    year: String?,
    rating: Double?,
    ratingSource: RatingSource,
    onLongClick: (() -> Unit)?,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.label
    val shape = MonoThemeTokens.shapes.card
    // Held even when empty, so every card in a row is the same height.
    val metaHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    FocusableCard(
        onClick = onClick,
        width = width,
        artworkHeight = height,
        modifier = modifier,
        onLongClick = onLongClick,
        caption = { focused ->
            Spacer(Modifier.height(spacing.md))
            MonoText(
                title,
                Modifier.fillMaxWidth(),
                style = style,
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                Modifier.heightIn(min = metaHeight),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (year != null) MonoText(year, style = style, color = colors.onSurfaceMuted, maxLines = 1)
                if (rating != null) RatingBadge(rating, ratingSource)
            }
        },
    ) {
        AsyncImage(
            model = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(shape),
        )
    }
}
