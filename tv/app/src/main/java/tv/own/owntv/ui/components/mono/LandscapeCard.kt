package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import tv.own.owntv.ui.shared.components.RatingSource

/** A 16:9 still with its name, year and rating underneath. */
@Composable
fun LandscapeCard(
    title: String,
    image: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    year: String? = null,
    rating: Double? = null,
    ratingSource: RatingSource = RatingSource.IMDB,
    onLongClick: (() -> Unit)? = null,
) = MediaCard(
    title, image, onClick, CardSizes.landscapeWidth, CardSizes.landscapeHeight,
    modifier, year, rating, ratingSource, onLongClick,
)
