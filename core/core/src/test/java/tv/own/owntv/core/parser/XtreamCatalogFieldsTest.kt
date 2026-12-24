package tv.own.owntv.core.parser

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.computeContentHash
import tv.own.owntv.core.network.HttpClient
import java.util.Calendar
import java.util.Locale

/**
 * The year, release date, TMDB id, backdrop, original name and container of Xtream vod and series list
 * rows, in the styles different panels use. Bad values must become null, never throw and never turn into
 * a wrong value.
 */
class XtreamCatalogFieldsTest {

    private val client = XtreamClient(HttpClient(OkHttpClient()))
    private fun vod(json: String) = client.readVodRows("[$json]".byteInputStream()).single()
    private fun series(json: String) = client.readSeriesRows("[$json]".byteInputStream()).single()
    private fun row(extra: String) = """{"stream_id":7,"name":"Film",$extra}"""

    @Test
    fun `year as string, number, date, range, float`() {
        assertEquals(2019, vod(row(""""year":"2019"""")).fields.year)
        assertEquals(2019, vod(row(""""year":2019""")).fields.year)
        assertEquals(2019, vod(row(""""year":2019.0""")).fields.year)
        assertEquals(2019, vod(row(""""year":"2019-05-01"""")).fields.year)
        assertEquals(2019, vod(row(""""year":"2019/2020"""")).fields.year)
        assertEquals(2019, vod(row(""""year":" 2019 """")).fields.year)
    }

    @Test
    fun `empty, zero, missing, null and junk years are null`() {
        for (extra in listOf(""""year":""""", """"year":"0"""", """"year":0""", """"year":null""", """"year":"n/a"""",
            """"year":"19"""", """"year":99999""", """"year":-2019""", """"year":[2019]""", """"year":{"a":1}""", """"year":true""", """"x":1""")) {
            assertNull(extra, vod(row(extra)).fields.year)
        }
    }

    @Test
    fun `release date accepts real dates only and feeds a missing year`() {
        assertEquals("2019-05-01", vod(row(""""releasedate":"2019-05-01"""")).fields.releaseDate)
        assertEquals("2019-05-01", vod(row(""""releaseDate":"2019-05-01 00:00:00"""")).fields.releaseDate)
        assertEquals("2019-05-01", vod(row(""""release_date":"2019/5/1"""")).fields.releaseDate)
        assertEquals(2019, vod(row(""""releasedate":"2019-05-01"""")).fields.year)
        // An explicit year wins over the date's.
        assertEquals(2018, vod(row(""""year":"2018","releasedate":"2019-05-01"""")).fields.year)
        for (bad in listOf("", "0", "0000-00-00", "2019", "2019-13-01", "2019-02-30", "01-05-2019", "soon")) {
            assertNull(bad, vod(row(""""releasedate":"$bad"""")).fields.releaseDate)
        }
        assertNull(vod(row(""""releasedate":20190501""")).fields.releaseDate)
        assertNull(vod(row(""""releasedate":null""")).fields.releaseDate)
    }

    @Test
    fun `release date uses ASCII digits under an Arabic format locale`() {
        val previous = Locale.getDefault(Locale.Category.FORMAT)
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("2019-05-01", vod(row(""""releasedate":"2019-05-01"""")).fields.releaseDate)
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, previous)
        }
    }

    @Test
    fun `tmdb id from string or number, invalid ones are null`() {
        assertEquals(603, vod(row(""""tmdb":"603"""")).fields.tmdbId)
        assertEquals(603, vod(row(""""tmdb":603""")).fields.tmdbId)
        assertEquals(603, vod(row(""""tmdb_id":"603"""")).fields.tmdbId)
        assertEquals(603, vod(row(""""tmdb":603.0""")).fields.tmdbId)
        for (bad in listOf("\"0\"", "0", "\"-5\"", "-5", "\"tt0133093\"", "\"abc\"", "\"\"", "null", "[603]",
            "\"99999999999\"", "1.5", "true")) {
            assertNull(bad, vod(row("\"tmdb\":$bad")).fields.tmdbId)
        }
        assertEquals(1396, series("""{"series_id":"1","name":"S","tmdb":"1396"}""").fields.tmdbId)
    }

    @Test
    fun `backdrop from a string or the first url of an array`() {
        assertEquals("https://i.test/b.jpg", vod(row(""""backdrop_path":["https://i.test/b.jpg","https://i.test/c.jpg"]""")).fields.backdropUrl)
        assertEquals("https://i.test/b.jpg", vod(row(""""backdrop_path":["","junk","https://i.test/b.jpg"]""")).fields.backdropUrl)
        assertEquals("http://i.test/b.jpg", vod(row(""""backdrop_path":"http://i.test/b.jpg"""")).fields.backdropUrl)
        for (bad in listOf("[]", "\"\"", "\" \"", "null", "\"/relative/b.jpg\"", "[null]", "{}", "5", "[[1]]")) {
            assertNull(bad, vod(row("\"backdrop_path\":$bad")).fields.backdropUrl)
        }
    }

    @Test
    fun `original name and container`() {
        assertEquals("The Matrix", vod(row(""""o_name":" The Matrix """")).fields.originalName)
        assertNull(vod(row(""""o_name":""""")).fields.originalName)
        assertNull(vod(row(""""o_name":null""")).fields.originalName)
        assertEquals("mkv", vod(row(""""container_extension":"mkv"""")).containerExt)
        assertEquals("mkv", vod(row(""""container_extension":".mkv"""")).containerExt)
        for (bad in listOf("\"\"", "\" \"", "null", "\".\"", "\"mp4/../x\"", "\"a b\"", "[\"mp4\"]")) {
            assertNull(bad, vod(row("\"container_extension\":$bad")).containerExt)
        }
        assertNull(vod(row(""""x":1""")).containerExt)
    }

    @Test
    fun `series rows read the same fields and keep year as before`() {
        val s = series(
            """{"series_id":"9","name":"Show","year":"2019-05-01","release_date":"2019-05-01","tmdb":"1396",
               "backdrop_path":["https://i.test/b.jpg"],"o_name":"Show Original","cover":"c","last_modified":"1600000000"}""",
        )
        assertEquals(2019, s.year)
        assertEquals("2019-05-01", s.fields.releaseDate)
        assertEquals(1396, s.fields.tmdbId)
        assertEquals("https://i.test/b.jpg", s.fields.backdropUrl)
        assertEquals("Show Original", s.fields.originalName)
        assertEquals(1600000000L, s.lastModified)
        assertNull(series("""{"series_id":"9","name":"Show","year":""}""").year)
    }

    @Test
    fun `a row of any other shape never breaks the rest of the list`() {
        val rows = client.readVodRows(
            """[{"stream_id":1,"name":"A","year":"2001","tmdb":[1],"backdrop_path":{"x":1},"o_name":5},
                 "junk", null,
                 {"stream_id":2,"name":"B","year":{"y":1},"added":"1600000000"}]""".byteInputStream(),
        )
        assertEquals(listOf("1", "2"), rows.map { it.streamId })
        assertEquals(2001, rows[0].fields.year)
        assertNull(rows[0].fields.tmdbId)
        assertEquals("5", rows[0].fields.originalName) // a number is text, not a crash
        assertNull(rows[1].fields.year)
        assertEquals(1600000000L, rows[1].added)
    }

    @Test
    fun `release year too far ahead is not kept`() {
        val now = Calendar.getInstance().get(Calendar.YEAR)
        assertEquals(now + 1, vod(row(""""year":${now + 1}""")).fields.year)
        assertNull(vod(row(""""year":${now + 6}""")).fields.year)
    }

    @Test
    fun `hash is unchanged without the new fields and changes when a row gains one`() {
        val movie = MovieEntity(sourceId = 1, name = "A", streamUrl = "u", remoteId = "1")
        val series = SeriesEntity(sourceId = 1, name = "A", remoteId = "1")
        // Reference values computed by the previous formula (no provider fields).
        assertEquals(
            java.util.Objects.hash(1L, null, "A", null, null, null, null, null, null, "u", null, "1", null),
            movie.computeContentHash(),
        )
        assertEquals(
            java.util.Objects.hash(1L, null, "A", null, null, null, null, null, "1", null),
            series.computeContentHash(),
        )
        assertNotEquals(movie.computeContentHash(), movie.copy(providerTmdbId = 5).computeContentHash())
        assertNotEquals(movie.computeContentHash(), movie.copy(providerOriginalTitle = "O").computeContentHash())
        assertNotEquals(movie.computeContentHash(), movie.copy(releaseDate = "2019-05-01").computeContentHash())
        assertNotEquals(series.computeContentHash(), series.copy(providerTmdbId = 5).computeContentHash())
        assertNotEquals(series.computeContentHash(), series.copy(releaseDate = "2019-05-01").computeContentHash())
        // Not part of the hash: derived fields stay out so a rule bump never rewrites the catalogue.
        assertEquals(movie.computeContentHash(), movie.copy(matchKey = "a", normVersion = 3).computeContentHash())
    }
}
