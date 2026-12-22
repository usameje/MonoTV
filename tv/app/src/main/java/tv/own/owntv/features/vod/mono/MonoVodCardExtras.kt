package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A card on screen this long is worth a TMDB lookup; one scrolled past is not. */
private const val ARTWORK_REQUEST_DELAY_MS = 300L

/** Asks for [item]'s TMDB pictures while its card is on screen and [needed]. */
@Composable
internal fun <T : Any> MonoArtworkRequest(cards: MonoCardTraits<T>, item: T, needed: Boolean) {
    val id = cards.id(item)
    LaunchedEffect(id, needed) {
        if (!needed) return@LaunchedEffect
        delay(ARTWORK_REQUEST_DELAY_MS)
        cards.requestArtwork(item)
    }
}

/** "Hold OK for more options" over the first card ever focused, for as long as it keeps the focus. */
@Composable
internal fun MonoHoldHint(focused: Boolean, claim: () -> Boolean, modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { show = focused && claim() }
    if (!show) return
    Box(
        modifier
            .padding(6.dp)
            .background(MonoThemeTokens.colors.popupSurface, MonoThemeTokens.shapes.small)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        MonoText(
            text = stringResource(R.string.browse_hold_ok_hint),
            style = MonoThemeTokens.typography.meta,
            color = MonoThemeTokens.colors.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 3,
        )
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
 * describes the focused title), the hold hint over it. One card, so both pages look the same.
 */
@Composable
internal fun <T : Any> MonoVodPosterCard(
    cards: MonoCardTraits<T>,
    item: T,
    focused: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The hub's size; the grid stretches it to fill its columns, same 2:3 shape. */
    width: Dp = CardSizes.homePosterWidth,
    height: Dp = CardSizes.homePosterHeight,
) {
    val facts = VodPerf.card { remember(cards, item) { CardFacts(cards.title(item), cards.year(item), cards.rating(item)) } }
    val (rating, ratingSource) = facts.rating
    // Only this title's own pictures redraw the card.
    val poster by remember(cards, item) { derivedStateOf { cards.poster(item) } }
    val fallback by remember(cards, item) { derivedStateOf { cards.posterFallback(item) } }
    MonoArtworkRequest(cards, item, needed = poster == null)
    Box {
        PosterCard(
            title = facts.title,
            image = poster,
            fallbackImage = fallback,
            onImageError = { cards.requestArtwork(item) },
            year = facts.year,
            rating = rating,
            ratingSource = ratingSource,
            showCaption = false,
            width = width,
            height = height,
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier,
        )
        MonoHoldHint(focused, cards.claimHint, Modifier.align(Alignment.TopCenter))
    }
}
