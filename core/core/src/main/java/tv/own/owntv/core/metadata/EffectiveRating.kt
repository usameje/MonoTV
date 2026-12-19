package tv.own.owntv.core.metadata

import kotlin.math.roundToInt

enum class EffectiveRatingSource {
    IMDB,
    TMDB,
    PROVIDER,
    NONE,
}

data class EffectiveRating(
    val ratingX10: Int?,
    val source: EffectiveRatingSource,
)

/** The shared rating precedence used by both persisted browse ratings and displayed metadata. */
fun resolveEffectiveRating(
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    mode: MetadataMode,
): EffectiveRating {
    val imdb = localImdbRating.toRatingX10()
    val provider = providerRating.toRatingX10()
    val tmdb = tmdbRating.toRatingX10().takeIf { mode.enrich }

    return when {
        imdb != null -> EffectiveRating(imdb, EffectiveRatingSource.IMDB)
        mode.tmdbWins && tmdb != null -> EffectiveRating(tmdb, EffectiveRatingSource.TMDB)
        provider != null -> EffectiveRating(provider, EffectiveRatingSource.PROVIDER)
        tmdb != null -> EffectiveRating(tmdb, EffectiveRatingSource.TMDB)
        else -> EffectiveRating(null, EffectiveRatingSource.NONE)
    }
}

private fun Double?.toRatingX10(): Int? =
    this?.takeIf { it.isFinite() && it > 0.0 && it <= 10.0 }?.times(10.0)?.roundToInt()
