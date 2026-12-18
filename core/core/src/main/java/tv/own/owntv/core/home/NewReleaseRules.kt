package tv.own.owntv.core.home

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

const val MAX_NEW_ROW_ITEMS = 20
const val NEW_CANDIDATES_PER_SOURCE = 1_000

private val RELEASE_YEAR_PREFIX = Regex("""^(\d{4})\b""")
private val VALID_YEAR_RANGE = 1900..2100

/** An item in the combined "New Arabic" row (movies and series together). */
@Immutable
sealed interface NewArabicItem {
    val stableKey: String
    val addedAt: Long?
    val sortOrder: Int
    val id: Long
    val releaseYear: Int?

    data class Movie(val movie: MovieEntity, override val releaseYear: Int?) : NewArabicItem {
        override val stableKey: String = "movie:${movie.id}"
        override val addedAt: Long? = movie.addedAt
        override val sortOrder: Int = movie.sortOrder
        override val id: Long = movie.id
    }

    data class Series(val series: SeriesEntity, override val releaseYear: Int?) : NewArabicItem {
        override val stableKey: String = "series:${series.id}"
        override val addedAt: Long? = series.addedAt
        override val sortOrder: Int = series.sortOrder
        override val id: Long = series.id
    }
}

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

/**
 * True when [providerLanguage] is "AR" or [canonicalTitle] (falling back to [rawName] if blank)
 * is written mainly in Arabic-script letters.
 */
fun isArabicTitle(providerLanguage: String?, canonicalTitle: String, rawName: String = ""): Boolean {
    if (providerLanguage?.trim()?.equals("AR", ignoreCase = true) == true) return true
    val text = canonicalTitle.ifBlank { rawName }
    var totalLetters = 0
    var arabicLetters = 0
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        i += Character.charCount(cp)
        if (Character.isLetter(cp)) {
            totalLetters++
            if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.ARABIC) {
                arabicLetters++
            }
        }
    }
    return arabicLetters > 0 && arabicLetters * 2 > totalLetters
}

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

/** Filters and orders new-release Arabic movies and series together, max [limit]. */
fun selectNewArabic(
    movies: List<MovieEntity>,
    series: List<SeriesEntity>,
    currentYear: Int,
    limit: Int = MAX_NEW_ROW_ITEMS,
): List<NewArabicItem> {
    val items = buildList {
        for (m in movies) {
            val ry = effectiveReleaseYear(m.year, m.releaseDate, m.parsedYear)
            if (isNewRelease(ry, currentYear) && isArabicTitle(m.providerLanguage, m.canonicalTitle, m.name)) {
                add(NewArabicItem.Movie(m, ry))
            }
        }
        for (s in series) {
            val ry = effectiveReleaseYear(s.year, s.releaseDate, s.parsedYear)
            if (isNewRelease(ry, currentYear) && isArabicTitle(s.providerLanguage, s.canonicalTitle, s.name)) {
                add(NewArabicItem.Series(s, ry))
            }
        }
    }
    return items.sortedWith(
        compareByDescending<NewArabicItem> { it.releaseYear ?: Int.MIN_VALUE }
            .thenByDescending { it.addedAt ?: Long.MIN_VALUE }
            .thenByDescending { it.sortOrder }
            .thenByDescending { it.id },
    ).take(limit)
}
