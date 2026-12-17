package tv.own.owntv.core.catalog

import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao

/** One random catalogue row: the provider's raw name and its category's name. Nothing else leaves the database. */
data class SampleNameRow(val name: String, val categoryName: String?, val year: Int?)

/** How many rows of one table carry what the normalization rules can use. */
data class SampleCounts(val total: Int, val withYear: Int, val withParsedYear: Int, val withTmdbId: Int, val emptyYear: Int)

data class CatalogSample(
    val movieCounts: SampleCounts,
    val seriesCounts: SampleCounts,
    val movies: List<SampleNameRow>,
    val series: List<SampleNameRow>,
)

/**
 * The debug-only "export sample" of the normalization plan: random raw names with their category names,
 * and counts of rows with a year, a parsed year, a provider TMDB id and no year, read from the app's own
 * database so the owner can check the rules against their own playlist.
 *
 * What it never reads: source names or addresses, logins, stream URLs or any other column. A name or a
 * category that itself contains a URL (some providers put one in a title) is replaced by [REDACTED].
 * The only entry points are debug-build activities; nothing in a release build calls this.
 */
object CatalogSampleExport {
    const val SAMPLE_SIZE = 400
    const val REDACTED = "[redacted]"
    const val FILE_NAME = "norm-sample.txt"

    suspend fun collect(movieDao: MovieDao, seriesDao: SeriesDao, size: Int = SAMPLE_SIZE): CatalogSample {
        val movieShare = size / 2
        return CatalogSample(
            movieCounts = movieDao.sampleCounts(),
            seriesCounts = seriesDao.sampleCounts(),
            movies = movieDao.randomSample(movieShare),
            series = seriesDao.randomSample(size - movieShare),
        )
    }

    /**
     * Reads the sample, renders it and writes [FILE_NAME] into [dir]. Refuses to write (and writes
     * nothing) if the text still holds anything shaped like an address.
     */
    suspend fun writeTo(dir: java.io.File, movieDao: MovieDao, seriesDao: SeriesDao): java.io.File {
        val text = render(collect(movieDao, seriesDao))
        check(!containsAddress(text)) { "sample holds an address" }
        return java.io.File(dir, FILE_NAME).also { it.writeText(text) }
    }

    /** [writeTo] on the app's own database, for the debug activities (which have no Room on their classpath). */
    suspend fun writeTo(dir: java.io.File): java.io.File {
        val db = org.koin.core.context.GlobalContext.get().get<tv.own.owntv.core.database.OwnTVDatabase>()
        return writeTo(dir, db.movieDao(), db.seriesDao())
    }

    /** Tab-separated: `kind`, category, provider year, raw name (names contain `|`, so tab is the separator). */
    fun render(sample: CatalogSample): String = buildString {
        appendLine("# MonoTV normalization sample (debug export). No source address, login or stream URL.")
        appendLine("# counts: kind, total, withYear, withParsedYear, withProviderTmdbId, emptyYear")
        appendCounts("movie", sample.movieCounts)
        appendCounts("series", sample.seriesCounts)
        appendLine("# names: kind, category, providerYear, rawName")
        sample.movies.forEach { appendName("movie", it) }
        sample.series.forEach { appendName("series", it) }
    }

    /** True when [text] holds anything shaped like an address; the activities refuse to write such a file. */
    fun containsAddress(text: String): Boolean = ADDRESS.containsMatchIn(text)

    private fun StringBuilder.appendCounts(kind: String, c: SampleCounts) {
        appendLine(listOf(kind, c.total, c.withYear, c.withParsedYear, c.withTmdbId, c.emptyYear).joinToString(TAB))
    }

    private fun StringBuilder.appendName(kind: String, row: SampleNameRow) {
        appendLine(listOf(kind, clean(row.categoryName.orEmpty()), row.year ?: NO_VALUE, clean(row.name)).joinToString(TAB))
    }

    private fun clean(text: String): String {
        val oneLine = text.replace(WHITESPACE, " ").trim()
        return if (ADDRESS.containsMatchIn(oneLine)) REDACTED else oneLine
    }

    private const val TAB = "\t"
    private const val NO_VALUE = "-"
    private val WHITESPACE = Regex("""[\t\r\n]+""")
    private val ADDRESS = Regex("""(?i)(https?|rtmps?|rtsp|udp|file|content)://|://|www\.""")
}
