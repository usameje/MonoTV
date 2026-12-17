package tv.own.owntv.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSampleExportTest {
    private val counts = SampleCounts(total = 10, withYear = 4, withParsedYear = 7, withTmdbId = 0, emptyYear = 6)

    private fun sample(movies: List<SampleNameRow>, series: List<SampleNameRow> = emptyList()) =
        CatalogSample(counts, counts, movies, series)

    @Test
    fun namesCategoriesAndCountsAreWritten_oneTabSeparatedRecordPerLine() {
        val text = CatalogSampleExport.render(
            sample(
                movies = listOf(SampleNameRow("IT| Il Padrino (1972)", "Italia | Film", 1972)),
                series = listOf(SampleNameRow("NCIS: Origins", null, null)),
            ),
        )
        val lines = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(lines.contains("movie\t10\t4\t7\t0\t6"))
        assertTrue(lines.contains("series\t10\t4\t7\t0\t6"))
        assertTrue(lines.contains("movie\tItalia | Film\t1972\tIT| Il Padrino (1972)"))
        assertTrue(lines.contains("series\t\t-\tNCIS: Origins"))
    }

    @Test
    fun aNameOrCategoryHoldingAnAddress_isReplaced_andNoAddressReachesTheFile() {
        val addresses = listOf(
            "Movie http://example.test:8080/movie/user/pass/1.mp4",
            "see HTTPS://example.test/x",
            "rtmp://example.test/live",
            "example://x",
            "www.example.test Movie",
        )
        val text = CatalogSampleExport.render(
            sample(
                movies = addresses.map { SampleNameRow(it, "Category $it", 2020) } +
                    SampleNameRow("Plain Movie (2020)", "Plain", 2020),
            ),
        )
        assertFalse(CatalogSampleExport.containsAddress(text))
        assertFalse(text.contains("example.test", ignoreCase = true))
        assertFalse(Regex("(?i)https?://").containsMatchIn(text))
        assertEquals(addresses.size, text.lines().count { it.endsWith("\t${CatalogSampleExport.REDACTED}") })
        assertTrue(text.contains("Plain Movie (2020)"))
    }

    @Test
    fun tabsAndNewlinesInANameCannotBreakARecord() {
        val text = CatalogSampleExport.render(sample(listOf(SampleNameRow("A\tB\nC", "X\r\nY", null))))
        assertTrue(text.contains("movie\tX Y\t-\tA B C"))
    }

    @Test
    fun theOutputCarriesNoColumnOtherThanTheFourItReads() {
        val row = SampleNameRow("N", "C", 1999)
        val record = CatalogSampleExport.render(sample(listOf(row))).lines().first { it.startsWith("movie\tC") }
        assertEquals(4, record.split("\t").size)
    }

    @Test
    fun parsedMetadataIsStampedWithTheCurrentVersion() {
        val movie = tv.own.owntv.core.database.entity.MovieEntity(sourceId = 1, name = "EN| Dune: Part Two (2024) [4K]", streamUrl = "u")
            .withProviderCatalogMetadata()
        val parsed = ProviderCatalogMetadataParser.parse("EN| Dune: Part Two (2024) [4K]", null)
        assertEquals(ProviderCatalogMetadataParser.NORM_VERSION, movie.normVersion)
        assertEquals(parsed.canonicalTitle, movie.canonicalTitle)
        assertEquals(parsed.titleSignature, movie.titleSignature)
        val series = tv.own.owntv.core.database.entity.SeriesEntity(sourceId = 1, name = "Dark Staffel 1").withProviderCatalogMetadata()
        assertEquals(ProviderCatalogMetadataParser.NORM_VERSION, series.normVersion)
    }
}
