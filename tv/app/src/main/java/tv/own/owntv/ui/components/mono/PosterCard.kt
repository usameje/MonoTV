package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A title's 2:3 poster with its name, year and rating underneath, for grids. In focus a name too long for
 * its line scrolls.
 */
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
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.cardTitle
    val shape = MonoThemeTokens.shapes.card
    FocusableCard(
        onClick = onClick,
        width = CardSizes.posterWidth,
        artworkHeight = CardSizes.posterHeight,
        modifier = modifier,
        onLongClick = onLongClick,
        caption = { focused ->
            Spacer(Modifier.height(spacing.md))
            TitleText(
                title,
                focused = focused,
                style = style,
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
            )
            Spacer(Modifier.height(spacing.xs))
            RatingLabel(year, rating, ratingSource)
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
