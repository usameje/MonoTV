package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.WatchedProgress
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.components.RatingSource

/** A card on screen this long is worth a TMDB lookup; one scrolled past is not. */
private const val ARTWORK_REQUEST_DELAY_MS = 300L

/** Asks for [item]'s TMDB pictures while its card is on screen and [needed]. */
@Composable
internal fun <T : Any> MonoArtworkRequest(cards: MonoCardTraits<T>, item: T, needed: Boolean) {
    CardFactsRequest(cards.id(item), needed) { cards.requestArtwork(item) }
}

/** Runs [request] once the card of title [id] has been on screen long enough, while [needed]. */
@Composable
internal fun CardFactsRequest(id: Long, needed: Boolean, request: () -> Unit) {
    LaunchedEffect(id, needed) {
        if (!needed) return@LaunchedEffect
        delay(ARTWORK_REQUEST_DELAY_MS)
        request()
    }
}

/** What one poster card says, worked out once per title. */
private class CardFacts(
    val title: String,
    val year: String?,
    val rating: Pair<Double?, RatingSource>,
)

/**
 * The 2:3 poster card of the hub rows and the Level 2 grid: the home size (the grid stretches it), no caption (the hero above
 * describes the focused title). One card, so both pages look the same.
 */
@Composable
internal fun <T : Any> MonoVodPosterCard(
    cards: MonoCardTraits<T>,
    item: T,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The hub's size; the grid stretches it to fill its columns, same 2:3 shape. */
    width: Dp = CardSizes.homePosterWidth,
    height: Dp = CardSizes.homePosterHeight,
    /** The bar of a started or finished title, on the grid's posters. */
    showMark: Boolean = false,
    /** What OK and Hold OK do. */
    hint: MonoHint = MonoHint.DETAILS,
) {
    val facts = VodPerf.card { remember(cards, item) { CardFacts(cards.title(item), cards.year(item), cards.rating(item)) } }
    val (rating, ratingSource) = facts.rating
    // Only this title's own pictures redraw the card.
    val poster by remember(cards, item) { derivedStateOf { cards.poster(item) } }
    val fallback by remember(cards, item) { derivedStateOf { cards.posterFallback(item) } }
    MonoArtworkRequest(cards, item, needed = poster == null)
    PosterCard(
        title = facts.title,
        image = poster,
        fallbackImage = fallback,
        // With a fallback to show nothing is missing; asked for only when no picture is left.
        onImageError = { if (fallback == null) cards.requestArtwork(item) },
        year = facts.year,
        rating = rating,
        ratingSource = ratingSource,
        showCaption = false,
        width = width,
        height = height,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.keyHint(hint),
        mark = if (showMark) ({ PosterBar(cards, item) }) else null,
    )
}

/** Apart from the card: a position that is saved redraws this bar alone. */
@Composable
private fun <T : Any> PosterBar(cards: MonoCardTraits<T>, item: T) {
    val mark by remember(cards, item) { derivedStateOf { cards.mark(item) } }
    mark?.let { WatchedProgress(it.finished, it.progress) }
}
