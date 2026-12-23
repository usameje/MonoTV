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

/**
 * The rating every screen shows for a title: the stored one (what [resolveEffectiveRating] gave when it was
 * last calculated, and what lists are sorted by), so that a title never shows two scores in two places or
 * changes under the eyes. Only a title without a stored one is worked out from what is known now, by the
 * same rule. [storedSource] is an [EffectiveRatingSource] name.
 */
fun displayedRating(
    storedRatingX10: Int?,
    storedSource: String,
    localImdbRating: Double?,
    providerRating: Double?,
    tmdbRating: Double?,
    mode: MetadataMode,
): EffectiveRating {
    val stored = storedRatingX10?.takeIf { it in 1..100 }
        ?: return resolveEffectiveRating(localImdbRating, providerRating, tmdbRating, mode)
    val source = EffectiveRatingSource.entries.firstOrNull { it.name == storedSource && it != EffectiveRatingSource.NONE }
    return EffectiveRating(stored, source ?: EffectiveRatingSource.PROVIDER)
}

private fun Double?.toRatingX10(): Int? =
    this?.takeIf { it.isFinite() && it > 0.0 && it <= 10.0 }?.times(10.0)?.roundToInt()
