package tv.own.owntv.core.home

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

const val MAX_NEW_ROW_ITEMS = 20

/** One more than a New row shows, so that the row knows whether there are more. */
const val NEW_ROW_READ = MAX_NEW_ROW_ITEMS + 1
const val NEW_CANDIDATES_PER_SOURCE = 1_000

private val RELEASE_YEAR_PREFIX = Regex("""^(\d{4})\b""")
private val VALID_YEAR_RANGE = 1900..2100

/**
 * Release year for "New" selection: explicit [year], else the leading year of [releaseDate],
 * else [parsedYear] extracted from the title.
 */
fun effectiveReleaseYear(year: Int?, releaseDate: String?, parsedYear: Int?): Int? {
    year?.takeIf { it in VALID_YEAR_RANGE }?.let { return it }
    val fromDate = releaseDate?.trim()?.let { RELEASE_YEAR_PREFIX.find(it)?.groupValues?.get(1)?.toIntOrNull() }
    if (fromDate != null && fromDate in VALID_YEAR_RANGE) return fromDate
    return parsedYear?.takeIf { it in VALID_YEAR_RANGE }
}

/** True when [releaseYear] is [currentYear] or [currentYear] - 1. */
fun isNewRelease(releaseYear: Int?, currentYear: Int): Boolean =
    releaseYear != null && releaseYear in (currentYear - 1)..currentYear

/** Filters and orders new-release movies: releaseYear DESC, then addedAt DESC, max [limit]. */
fun selectNewMovies(
    candidates: List<MovieEntity>,
    currentYear: Int,
    limit: Int = MAX_NEW_ROW_ITEMS,
): List<MovieEntity> = candidates
    .mapNotNull { movie ->
        val ry = effectiveReleaseYear(movie.year, movie.releaseDate, movie.parsedYear)
        if (isNewRelease(ry, currentYear)) movie to ry!! else null
    }
    .sortedWith(
        compareByDescending<Pair<MovieEntity, Int>> { it.second }
            .thenByDescending { it.first.addedAt ?: Long.MIN_VALUE }
            .thenByDescending { it.first.sortOrder }
            .thenByDescending { it.first.id },
    )
    .take(limit)
    .map { it.first }

/** Filters and orders new-release series: releaseYear DESC, then addedAt DESC, max [limit]. */
fun selectNewSeries(
    candidates: List<SeriesEntity>,
    currentYear: Int,
    limit: Int = MAX_NEW_ROW_ITEMS,
): List<SeriesEntity> = candidates
    .mapNotNull { series ->
        val ry = effectiveReleaseYear(series.year, series.releaseDate, series.parsedYear)
        if (isNewRelease(ry, currentYear)) series to ry!! else null
    }
    .sortedWith(
        compareByDescending<Pair<SeriesEntity, Int>> { it.second }
            .thenByDescending { it.first.addedAt ?: Long.MIN_VALUE }
            .thenByDescending { it.first.sortOrder }
            .thenByDescending { it.first.id },
    )
    .take(limit)
    .map { it.first }
