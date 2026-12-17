package tv.own.owntv.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the parser reads out of a provider's title. The parser runs each pattern only when the title
 * holds the text that pattern needs, so these cover each pattern's own spellings: a gate that is too
 * narrow shows up here as a tag that is no longer found.
 */
class ProviderCatalogMetadataParserTest {

    private fun parse(title: String) = ProviderCatalogMetadataParser.parse(title, null)

    @Test
    fun `language prefix, HDR10+ and Atmos are all found`() {
        val p = parse("EN| Show HDR10+ ATMOS 7.1")
        assertEquals("Show", p.canonicalTitle)
        assertEquals("EN", p.language)
        assertEquals("HDR10+ • Dolby Atmos", p.capabilities)
    }

    @Test
    fun `bracketed language, lower-case resolution and Dolby Vision`() {
        val p = parse("[FR] Film 2160p DV")
        assertEquals("FR", p.language)
        assertEquals(4, p.qualityRank)
        assertEquals("Dolby Vision", p.capabilities)
        assertEquals("Film", p.canonicalTitle)
    }

    @Test
    fun `every audio spelling counts, underscore and space included`() {
        assertEquals("5.1 Audio", parse("Film DDP 5_1").capabilities)
        assertEquals("2.0 Audio", parse("Film 2 0").capabilities)
        assertEquals("7.1 Audio", parse("Film 7.1").capabilities)
    }

    @Test
    fun `trailing language and the year`() {
        assertEquals("EN", parse("Show EN").language)
        val p = parse("The Movie (2020)")
        assertEquals("The Movie", p.canonicalTitle)
        assertEquals(2020, p.parsedYear)
    }

    @Test
    fun `quality ranks`() {
        assertEquals(5, parse("Movie 8K").qualityRank)
        assertEquals(3, parse("Movie FHD").qualityRank)
        assertEquals(2, parse("Movie hd").qualityRank)
        assertEquals(1, parse("Movie SD").qualityRank)
    }

    @Test
    fun `a title without any tag is left as it is`() {
        val p = parse("Nothing Here")
        assertEquals("Nothing Here", p.canonicalTitle)
        assertEquals(null, p.language)
        assertEquals(0, p.qualityRank)
        assertEquals(null, p.capabilities)
    }

    @Test
    fun `the tag words fill language, audio kind and subtitle language`() {
        val sub = parse("AR| الجوكر (2019) مترجم")
        assertEquals("الجوكر", sub.canonicalTitle)
        assertEquals("AR", sub.language)
        assertEquals("SUBTITLED", sub.audioKind)
        assertEquals("AR", sub.subtitleLang)
        assertEquals("DUBBED", parse("TR| Esaretin Bedeli (1994) Türkçe Dublaj").audioKind)
        assertEquals("DE", parse("Fack ju Göthe 3 (2017) GERMAN").language)
        assertEquals(null, parse("Nothing Here").audioKind)
    }

    @Test
    fun `numbers that are titles keep their title and signature`() {
        val p = parse("1917")
        assertEquals("1917", p.canonicalTitle)
        assertEquals("1917", p.titleSignature)
        assertEquals(null, p.parsedYear)
        assertEquals("bladerunner2049", parse("Blade Runner 2049").titleSignature)
        assertEquals(2017, parse("Blade Runner 2049 (2017) [4K]").parsedYear)
        assertEquals(2017, ProviderCatalogMetadataParser.parse("Blade Runner 2049", 2017).parsedYear)
    }

    @Test
    fun `colon titles and IT stay whole, the pipe tag is still a tag`() {
        assertEquals("NCIS: Origins", parse("NCIS: Origins").canonicalTitle)
        assertEquals("IT: Chapter Two", parse("IT: Chapter Two").canonicalTitle)
        assertEquals("IT", parse("IT (2017)").canonicalTitle)
        assertEquals(null, parse("IT (2017)").language)
        val padrino = parse("IT| Il Padrino (1972)")
        assertEquals("IT", padrino.language)
        assertEquals("Il Padrino", padrino.canonicalTitle)
    }

    @Test
    fun `the prefix survives its quality tag`() {
        assertEquals("Gangs of London", parse("4K-NF - Gangs of London (2020)").canonicalTitle)
        assertEquals(4, parse("4K-NF - Gangs of London (2020)").qualityRank)
    }

    @Test
    fun `the match key folds spellings and never shows`() {
        assertEquals(parse("أفاتار").matchKey, parse("افاتار").matchKey)
        assertEquals(parse("الجوكر").matchKey, parse("الـــجوكر").matchKey)
        assertEquals("kis uykusu", parse("TR| Kış Uykusu (2014) Altyazılı").matchKey)
        assertEquals("أفاتار", parse("أفاتار").canonicalTitle)
    }

    @Test
    fun `entities carry matchKey, audioKind and subtitleLang after the parse`() {
        val movie = tv.own.owntv.core.database.entity.MovieEntity(sourceId = 1, name = "TR| Kış Uykusu (2014) Altyazılı", streamUrl = "u")
            .withProviderCatalogMetadata()
        assertEquals("kis uykusu", movie.matchKey)
        assertEquals("SUBTITLED", movie.audioKind)
        assertEquals(ProviderCatalogMetadataParser.NORM_VERSION, movie.normVersion)
        val series = tv.own.owntv.core.database.entity.SeriesEntity(sourceId = 1, name = "TR| Kış Uykusu Türkçe Dublaj")
            .withProviderCatalogMetadata()
        assertEquals("DUBBED", series.audioKind)
        assertEquals("kis uykusu", series.matchKey)
    }
}
