package tv.own.owntv.core.parser

import android.util.JsonReader
import android.util.JsonToken
import java.util.Calendar
import java.util.Locale

/**
 * What a vod or series list row can say about the title itself, read without ever throwing and without
 * ever keeping a value that is not what it claims to be. Every field is null when the panel sends
 * nothing, an empty string, `0`, an array where a scalar belongs, or text that is not that kind of value.
 *
 * Panels disagree on types (`"year": "2019"`, `"year": 2019`, `"year": "2019-05-01"`, `"year": ""`), so each
 * reader takes a string or a number. `get_vod_info` is deliberately not used: these come from the list
 * rows the sync already downloads.
 */
data class XtProviderFields(
    val year: Int? = null,
    /** `yyyy-MM-dd` only; a bare year or a day-first date is not guessed at. */
    val releaseDate: String? = null,
    /** Positive TMDB id, as the provider sent it. Stored only; nothing matches on it yet. */
    val tmdbId: Int? = null,
    /** Numeric IMDb suffix from the provider's `imdb` or `imdb_id` field. */
    val imdbId: Long? = null,
    /** An absolute http(s) URL. */
    val backdropUrl: String? = null,
    val originalName: String? = null,
)

/**
 * Collects the fields of [XtProviderFields] and the container extension while a list row's keys go by.
 * [accept] consumes the value of a key it knows and returns true; for any other key it leaves the reader
 * untouched and returns false, so the caller's own `when` stays in charge of the rest.
 */
internal class XtreamFieldCollector {
    private var year: Int? = null
    private var releaseDate: String? = null
    private var tmdbId: Int? = null
    private var imdbId: Long? = null
    private var backdrop: String? = null
    private var originalName: String? = null
    var containerExt: String? = null
        private set

    fun accept(key: String, reader: JsonReader): Boolean {
        when (key) {
            "year" -> year = XtreamCatalogReader.year(reader.scalarText())
            "releasedate", "releaseDate", "release_date" ->
                XtreamCatalogReader.releaseDate(reader.scalarText())?.let { releaseDate = it }
            "tmdb", "tmdb_id" -> XtreamCatalogReader.tmdbId(reader.scalarText())?.let { tmdbId = it }
            "imdb", "imdb_id" -> XtreamCatalogReader.imdbId(reader.scalarText())?.let { imdbId = it }
            "backdrop_path" -> backdrop = XtreamCatalogReader.backdrop(reader)
            "o_name" -> originalName = reader.scalarText()?.trim()?.takeIf { it.isNotEmpty() }
            "container_extension" -> containerExt = XtreamCatalogReader.container(reader.scalarText())
            else -> return false
        }
        return true
    }

    /** The year falls back to the release date's year when the panel sent no usable `year`. */
    fun build() = XtProviderFields(
        year = year ?: releaseDate?.take(4)?.toIntOrNull(),
        releaseDate = releaseDate,
        tmdbId = tmdbId,
        imdbId = imdbId,
        backdropUrl = backdrop,
        originalName = originalName,
    )
}

/** The value rules, separate from the JSON walking so each can be tested on plain strings. */
internal object XtreamCatalogReader {
    private const val FIRST_YEAR = 1888 // the first film
    private val LEADING_YEAR = Regex("""^(\d{4})(?!\d)""")
    private val DATE = Regex("""^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?!\d)""")
    private val EXTENSION = Regex("""[A-Za-z0-9]{1,8}""")

    private fun latestYear() = Calendar.getInstance().get(Calendar.YEAR) + 5

    /** `2019`, `2019.0`, `"2019"`, `"2019-05-01"`, `"2019/2020"` → 2019; `0`, `""`, `"n/a"`, 99999 → null. */
    fun year(text: String?): Int? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        val value = t.toIntOrNull()
            ?: t.toDoubleOrNull()?.takeIf { it == Math.floor(it) && it in 0.0..10_000.0 }?.toInt()
            ?: LEADING_YEAR.find(t)?.groupValues?.get(1)?.toIntOrNull()
        return value?.takeIf { it in FIRST_YEAR..latestYear() }
    }

    /** A real calendar date as `yyyy-MM-dd`; anything else (also `0000-00-00`, `2019-02-30`) → null. */
    fun releaseDate(text: String?): String? {
        val m = DATE.find(text?.trim().orEmpty()) ?: return null
        val y = m.groupValues[1].toInt()
        val mo = m.groupValues[2].toInt()
        val d = m.groupValues[3].toInt()
        if (y !in FIRST_YEAR..latestYear() || mo !in 1..12) return null
        val days = Calendar.getInstance().apply { clear(); set(y, mo - 1, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
        if (d !in 1..days) return null
        return "%04d-%02d-%02d".format(Locale.ROOT, y, mo, d)
    }

    /** A positive whole number: `603`, `"603"`, `603.0`. `0`, negative, `"tt0133093"`, `"abc"`, overflow → null. */
    fun tmdbId(text: String?): Int? {
        val t = text?.trim().orEmpty()
        val value = t.toIntOrNull()
            ?: t.toDoubleOrNull()?.takeIf { it == Math.floor(it) && it <= Int.MAX_VALUE }?.toInt()
        return value?.takeIf { it > 0 }
    }

    /** `tt0111161` or `0111161` → `111161`; nonnumeric or overflowing ids are ignored. */
    fun imdbId(text: String?): Long? {
        val digits = text?.trim()?.removePrefix("tt")?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: return null
        return digits.toLongOrNull()?.takeIf { it > 0 }
    }

    /** `mp4`, `.mkv` → `mp4`, `mkv`; blank or anything that is not a file extension → null (the URL then uses its default). */
    fun container(text: String?): String? =
        text?.trim()?.removePrefix(".")?.takeIf { EXTENSION.matches(it) }?.lowercase()

    /** A string, or the first usable entry of an array of strings; only absolute http(s) URLs are kept. */
    fun backdrop(reader: JsonReader): String? {
        val candidate = when (reader.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                var first: String? = null
                reader.beginArray()
                while (reader.hasNext()) {
                    val one = reader.scalarText()?.trim()
                    if (first == null && isUrl(one)) first = one
                }
                reader.endArray()
                first
            }
            else -> reader.scalarText()?.trim()
        }
        return candidate?.takeIf { isUrl(it) }
    }

    private fun isUrl(text: String?): Boolean =
        text != null && (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true))
}

/** A string or number as text; null for null, booleans, arrays and objects (all skipped). */
internal fun JsonReader.scalarText(): String? = when (peek()) {
    JsonToken.STRING, JsonToken.NUMBER -> nextString()
    JsonToken.NULL -> { nextNull(); null }
    else -> { skipValue(); null }
}
