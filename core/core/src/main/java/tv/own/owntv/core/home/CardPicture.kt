package tv.own.owntv.core.home

import androidx.compose.runtime.Immutable

/** What a landscape Home card shows: wide backdrop, portrait poster beside title, or title only. */
@Immutable
sealed interface CardPicture {
    data class Wide(val url: String) : CardPicture
    data class Poster(val url: String) : CardPicture
    data object TitleOnly : CardPicture
}

/**
 * Chooses the artwork for a landscape Home card in priority order:
 * 1. Cached TMDB backdrop
 * 2. Provider backdropUrl
 * 3. Portrait poster (shown beside the title)
 * 4. Title only
 */
fun chooseCardPicture(
    tmdbBackdropUrl: String?,
    providerBackdropUrl: String?,
    posterUrl: String?,
): CardPicture {
    tmdbBackdropUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return CardPicture.Wide(it) }
    providerBackdropUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return CardPicture.Wide(it) }
    posterUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return CardPicture.Poster(it) }
    return CardPicture.TitleOnly
}
