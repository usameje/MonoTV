package tv.own.owntv.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the parser gives for every name of the plan's test table (docs/normalization-plan.md, section 7).
 * Task 24a pinned the rules as they were; Task 24b changed them (and bumped `NORM_VERSION`), so this table
 * holds the new results. The names whose result changed, old → new, are listed in the 24b report; a change
 * to any output is a failing test, not a silent rewrite of 170,000 stored rows.
 */
class ProviderCatalogNormGoldenTest {
    private data class Golden(
        val raw: String,
        val title: String,
        val signature: String,
        val year: Int?,
        val language: String?,
        val quality: Int,
        val capabilities: String?,
        val audio: String? = null,
        val subtitleLang: String? = null,
    )

    private val golden = listOf(
        Golden("1917", "1917", "1917", null, null, 0, null),
        Golden("1917 (2019)", "1917", "1917", 2019, null, 0, null),
        Golden("2012 (2009)", "2012", "2012", 2009, null, 0, null),
        Golden("300 (2006)", "300", "300", 2006, null, 0, null),
        Golden("Blade Runner 2049", "Blade Runner 2049", "bladerunner2049", null, null, 0, null),
        Golden("Blade Runner 2049 (2017) [4K]", "Blade Runner 2049", "bladerunner2049", 2017, null, 4, null),
        Golden("Se7en (1995)", "Se7en", "se7en", 1995, null, 0, null),
        Golden("Ocean's 8 (2018)", "Ocean's 8", "oceans8", 2018, null, 0, null),
        Golden("Area 51 (2015) 5.1", "Area 51", "area51", 2015, null, 0, "5.1 Audio"),
        Golden("IT (2017)", "IT", "it", 2017, null, 0, null),
        Golden("US (2019)", "US", "us", 2019, null, 0, null),
        Golden("FROM (2022)", "FROM", "from", 2022, null, 0, null),
        Golden("Stephen King's IT", "Stephen King's IT", "stephenkingsit", null, null, 0, null),
        Golden("IT| Il Padrino (1972)", "Il Padrino", "ilpadrino", 1972, "IT", 0, null),
        Golden("NCIS: Origins", "NCIS: Origins", "ncisorigins", null, null, 0, null),
        Golden("CSI: Miami", "CSI: Miami", "csimiami", null, null, 0, null),
        Golden("EN| Dune: Part Two (2024) [4K]", "Dune: Part Two", "duneparttwo", 2024, "EN", 4, null),
        Golden("Dune.Part.Two.2024.1080p.WEB-DL.x265", "Dune Part Two", "duneparttwo", 2024, null, 3, null),
        Golden("4K-NF - Gangs of London (2020)", "Gangs of London", "gangsoflondon", 2020, null, 4, null),
        Golden("MAD MAX - Fury Road (2015)", "MAD MAX - Fury Road", "madmaxfuryroad", 2015, null, 0, null),
        Golden("The Movie Name (2021) [HD] (MULTI-SUB)", "The Movie Name", "themoviename", 2021, null, 2, null, "SUBTITLED"),
        Golden("Breaking Bad S05", "Breaking Bad", "breakingbad", null, null, 0, null),
        Golden("Dark Staffel 1", "Dark", "dark", null, null, 0, null),
        Golden("AR| الجوكر (2019) مترجم", "الجوكر", "الجوكر", 2019, "AR", 0, null, "SUBTITLED", "AR"),
        Golden("AR| الجوكر مدبلج", "الجوكر", "الجوكر", null, "AR", 0, null, "DUBBED"),
        Golden("أفاتار", "أفاتار", "افاتار", null, null, 0, null),
        Golden("افاتار", "افاتار", "افاتار", null, null, 0, null),
        Golden("المدرسة", "المدرسة", "المدرسه", null, null, 0, null),
        Golden("المدرسه", "المدرسه", "المدرسه", null, null, 0, null),
        Golden("الـــجوكر", "الـــجوكر", "الجوكر", null, null, 0, null),
        Golden("الجُوكر", "الجُوكر", "الجوكر", null, null, 0, null),
        Golden("الجوكر", "الجوكر", "الجوكر", null, null, 0, null),
        Golden("DE| Der Pate (1972) [FHD]", "Der Pate", "derpate", 1972, "DE", 3, null),
        Golden("Fack ju Göthe 3 (2017) GERMAN", "Fack ju Göthe 3", "fackjugothe3", 2017, "DE", 0, null),
        Golden("DE| Matrix (1999) OmU", "Matrix", "matrix", 1999, "DE", 0, null, "SUBTITLED", "DE"),
        Golden("TR| Kış Uykusu (2014) Altyazılı", "Kış Uykusu", "kisuykusu", 2014, "TR", 0, null, "SUBTITLED", "TR"),
        Golden("TR| Esaretin Bedeli (1994) Türkçe Dublaj", "Esaretin Bedeli", "esaretinbedeli", 1994, "TR", 0, null, "DUBBED"),
        Golden("ISPARTA", "ISPARTA", "isparta", null, null, 0, null),
        Golden("Isparta", "Isparta", "isparta", null, null, 0, null),
        Golden("ısparta", "ısparta", "isparta", null, null, 0, null),
        Golden("Dr. No (1962)", "Dr. No", "drno", 1962, null, 0, null),
    )

    @Test
    fun everyNameOfThePlansTable_givesTheExpectedResult() {
        for (g in golden) {
            val p = ProviderCatalogMetadataParser.parse(g.raw, null)
            assertEquals("title of ${g.raw}", g.title, p.canonicalTitle)
            assertEquals("signature of ${g.raw}", g.signature, p.titleSignature)
            assertEquals("year of ${g.raw}", g.year, p.parsedYear)
            assertEquals("language of ${g.raw}", g.language, p.language)
            assertEquals("quality of ${g.raw}", g.quality, p.qualityRank)
            assertEquals("capabilities of ${g.raw}", g.capabilities, p.capabilities)
            assertEquals("audio of ${g.raw}", g.audio, p.audioKind)
            assertEquals("subtitle language of ${g.raw}", g.subtitleLang, p.subtitleLang)
        }
    }

    @Test
    fun spellingsOfOneArabicTitle_shareOneMatchKey() {
        fun key(raw: String) = ProviderCatalogMetadataParser.parse(raw, null).matchKey
        assertEquals(key("أفاتار"), key("افاتار"))
        assertEquals(key("المدرسة"), key("المدرسه"))
        assertEquals(key("الجوكر"), key("الـــجوكر"))
        assertEquals(key("الجوكر"), key("الجُوكر"))
        assertEquals(key("ISPARTA"), key("ısparta"))
        assertEquals(key("Isparta"), key("ısparta"))
    }

    @Test
    fun theProviderYear_stillWinsOverTheTitlesYear() {
        assertEquals(2001, ProviderCatalogMetadataParser.parse("Some Movie (2019)", 2001).parsedYear)
    }

    @Test
    fun theRuleVersionIsSix_afterTheBarLookalikes() {
        assertEquals(6, ProviderCatalogMetadataParser.NORM_VERSION)
    }
}
