package tv.own.owntv.features.details

import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.chooseRating

/** The one rating to show: see [chooseRating]. TMDB scores are ignored when the mode has no TMDB. */
internal fun resolveRatingForDisplay(
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    mode: MetadataMode,
): Pair<Double?, RatingSource> =
    chooseRating(localImdbRating, tmdbRating.takeIf { mode.enrich }, providerRating, mode.tmdbWins)

internal fun resolveRatingForDisplay(
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    tmdbWins: Boolean,
): Pair<Double?, RatingSource> = chooseRating(localImdbRating, tmdbRating, providerRating, tmdbWins)
