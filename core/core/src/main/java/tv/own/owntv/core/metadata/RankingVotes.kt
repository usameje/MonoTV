package tv.own.owntv.core.metadata

/** Fewest IMDb votes a title needs to be ranked ("Top rated" and the hero slides). */
const val MIN_IMDB_VOTES_FOR_RANKING = 1_000

/** Fewest TMDB votes for a title that has no IMDb rating. Provider-only ratings are never ranked. */
const val MIN_TMDB_VOTES_FOR_RANKING = 100
