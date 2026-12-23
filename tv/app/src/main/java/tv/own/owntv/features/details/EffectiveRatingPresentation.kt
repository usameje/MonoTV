package tv.own.owntv.features.details

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.EffectiveRatingSource
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.displayedRating
import tv.own.owntv.ui.shared.components.RatingSource

/** A title's score and its source name, as core decides them for every screen ([displayedRating]). */
internal fun titleRating(
    storedRatingX10: Int?,
    storedSource: String,
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    mode: MetadataMode,
): Pair<Double?, RatingSource> {
    val shown = displayedRating(storedRatingX10, storedSource, localImdbRating, providerRating, tmdbRating, mode)
    val source = when (shown.source) {
        EffectiveRatingSource.IMDB -> RatingSource.IMDB
        EffectiveRatingSource.TMDB -> RatingSource.TMDB
        EffectiveRatingSource.PROVIDER, EffectiveRatingSource.NONE -> RatingSource.PROVIDER
    }
    return shown.ratingX10?.div(10.0) to source
}

internal fun MovieEntity.displayRating(localImdbRating: Double?, tmdbRating: Double?, mode: MetadataMode) =
    titleRating(effectiveRatingX10, ratingSource, localImdbRating, rating, tmdbRating, mode)

internal fun SeriesEntity.displayRating(localImdbRating: Double?, tmdbRating: Double?, mode: MetadataMode) =
    titleRating(effectiveRatingX10, ratingSource, localImdbRating, rating, tmdbRating, mode)
