package tv.own.owntv.features.details

import tv.own.owntv.core.metadata.EffectiveRatingSource
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.resolveEffectiveRating
import tv.own.owntv.ui.shared.components.RatingSource

internal fun resolveRatingForDisplay(
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    mode: MetadataMode,
): Pair<Double?, RatingSource> {
    val effective = resolveEffectiveRating(localImdbRating, providerRating, tmdbRating, mode)
    val source = when (effective.source) {
        EffectiveRatingSource.IMDB -> RatingSource.IMDB
        EffectiveRatingSource.TMDB -> RatingSource.TMDB
        EffectiveRatingSource.PROVIDER, EffectiveRatingSource.NONE -> RatingSource.PROVIDER
    }
    val rating = when (effective.source) {
        EffectiveRatingSource.IMDB -> localImdbRating
        EffectiveRatingSource.TMDB -> tmdbRating
        EffectiveRatingSource.PROVIDER -> providerRating
        EffectiveRatingSource.NONE -> null
    }
    return rating to source
}

internal fun resolveRatingForDisplay(
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    tmdbWins: Boolean,
): Pair<Double?, RatingSource> = resolveRatingForDisplay(
    localImdbRating,
    providerRating,
    tmdbRating,
    if (tmdbWins) MetadataMode.TMDB_ONLY else MetadataMode.PROVIDER_PLUS_TMDB,
)
