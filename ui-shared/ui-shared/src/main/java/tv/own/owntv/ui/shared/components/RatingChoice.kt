package tv.own.owntv.ui.shared.components

/** A score is shown only when it is a finite number in (0, 10]. */
fun validRatingOrNull(rating: Double?): Double? = rating?.takeIf { it.isFinite() && it > 0.0 && it <= 10.0 }

/**
 * The one rating to show for a title: IMDb, then TMDB, then the provider's own. [tmdbWins] (the
 * "TMDB wins" setting) swaps the first two. Scores that are missing or not in (0, 10] are skipped;
 * with none left the result is `null` with [RatingSource.PROVIDER].
 */
fun chooseRating(
    imdb: Double?,
    tmdb: Double?,
    provider: Double?,
    tmdbWins: Boolean = false,
): Pair<Double?, RatingSource> {
    val imdbPick = validRatingOrNull(imdb)?.let { it to RatingSource.IMDB }
    val tmdbPick = validRatingOrNull(tmdb)?.let { it to RatingSource.TMDB }
    val providerPick = validRatingOrNull(provider)?.let { it to RatingSource.PROVIDER }
    val ordered = if (tmdbWins) listOf(tmdbPick, imdbPick, providerPick) else listOf(imdbPick, tmdbPick, providerPick)
    return ordered.firstNotNullOfOrNull { it } ?: (null to RatingSource.PROVIDER)
}
