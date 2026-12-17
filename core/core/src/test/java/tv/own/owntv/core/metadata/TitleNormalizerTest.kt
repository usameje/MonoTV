package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleNormalizerTest {

    private fun q(raw: String) = TitleNormalizer.normalize(raw).query
    private fun y(raw: String) = TitleNormalizer.normalize(raw).year

    @Test
    fun stripsProviderTagsBracketsAndYear() {
        val n = TitleNormalizer.normalize("EN| The Movie Name (2021) [HD] (MULTI-SUB)")
        assertEquals("The Movie Name", n.query)
        assertEquals(2021, n.year)
    }

    @Test
    fun stripsStackedPrefixesAndQualityMarkers() {
        assertEquals("Gangs of London", q("4K-OSN+ - Gangs of London"))
        assertEquals("The Batman", q("EN| 4K| The Batman WEB-DL x265"))
    }

    @Test
    fun stripsAudioAndReleaseNoise() {
        assertEquals("Lupin", q("Lupin VOSTFR"))
        assertEquals("Intouchables", q("Intouchables TRUEFRENCH HDLight"))
        assertEquals("The Raid", q("The Raid DUBBED AC3 5.1"))
        assertEquals("Old Movie", q("Old Movie HDCAM"))
    }

    @Test
    fun stripsTrailingCamReleaseTags() {
        // How some Stalker portals label a cinema recording: " - CAM" after the title.
        assertEquals("Tum Mere Ho", q("Tum Mere Ho - CAM"))
        assertEquals("Jailer 2", q("Jailer 2 - CAM (Hindi)"))
        assertEquals("Drishyam 3", q("Drishyam 3 - HDTS"))
        assertEquals("Some Film", q("Some Film - PRE-DVD"))
        // Only the upper-case tag at the very end: real titles keep the word.
        assertEquals("Cam", q("Cam"))
        assertEquals("Cam Girl", q("Cam Girl"))
        assertEquals("Webcam - Live", q("Webcam - Live"))
    }

    @Test
    fun stripsTrailingSeasonEpisodeTails() {
        assertEquals("Breaking Bad", q("Breaking Bad S05"))
        assertEquals("Loki", q("Loki Season 2"))
        assertEquals("Dark", q("Dark Staffel 1"))
        assertEquals("La Casa de Papel", q("La Casa de Papel Temporada 3"))
        assertEquals("The Office", q("The Office S02E04"))
    }

    @Test
    fun stripsTrailingUppercaseLanguageTags() {
        assertEquals("The Crown", q("The Crown FR"))
        assertEquals("Peaky Blinders", q("Peaky Blinders S01 LAT"))
    }

    @Test
    fun preservesRealTitles() {
        assertEquals("MAD MAX - Fury Road", q("MAD MAX - Fury Road"))
        assertEquals("Ocean's 8", q("Ocean's 8"))
        assertEquals("Se7en", q("Se7en"))
        assertEquals("Mission: Impossible", q("Mission: Impossible"))
        // Title-case words that look like tags stay intact.
        assertEquals("Sub Rosa", q("Sub Rosa"))
        // A title that is only a number stays that number and has no year.
        assertEquals("2012", q("2012"))
        assertEquals(null, y("2012"))
    }

    @Test
    fun seasonTailNeverEmptiesTheQuery() {
        assertEquals("S01E01", q("S01E01"))
    }

    @Test
    fun stripsHyphenatedColonAndPipePrefixes() {
        assertEquals(TitleNormalizer.Normalized("ظرف طارق", null), TitleNormalizer.normalize("AR-ST: ظرف طارق"))
        assertEquals(TitleNormalizer.Normalized("وقت اضافي", null), TitleNormalizer.normalize("AR-EG: وقت اضافي"))
        assertEquals(
            TitleNormalizer.Normalized("Avatar the Last Airbender", 2024),
            TitleNormalizer.normalize("4K-AR: Avatar the Last Airbender (2024)"),
        )
        assertEquals(
            TitleNormalizer.Normalized("The Movie", 2025),
            TitleNormalizer.normalize("EN| 4K-OSN+: The Movie (2025)"),
        )
    }

    @Test
    fun preservesTitleCaseHyphenatedColons() {
        assertEquals(
            TitleNormalizer.Normalized("Spider-Man: No Way Home", 2021),
            TitleNormalizer.normalize("Spider-Man: No Way Home (2021)"),
        )
        assertEquals(
            TitleNormalizer.Normalized("X-Men: Days of Future Past", 2014),
            TitleNormalizer.normalize("X-Men: Days of Future Past (2014)"),
        )
    }

    @Test
    fun doesNotStripMalformedHyphenatedPrefixes() {
        assertEquals(TitleNormalizer.Normalized("AR: Something", null), TitleNormalizer.normalize("-AR: Something"))
        assertEquals(TitleNormalizer.Normalized("AR-: Something", null), TitleNormalizer.normalize("AR-: Something"))
    }

    private fun p(raw: String, providerYear: Int? = null) = TitleNormalizer.parse(raw, providerYear)

    @Test
    fun numbersThatAreTitlesSurvive() {
        for ((raw, title, year) in listOf(
            Triple("1917", "1917", null),
            Triple("1917 (2019)", "1917", 2019),
            Triple("2012 (2009)", "2012", 2009),
            Triple("300 (2006)", "300", 2006),
            Triple("Blade Runner 2049", "Blade Runner 2049", null),
            Triple("Blade Runner 2049 (2017) [4K]", "Blade Runner 2049", 2017),
            Triple("(2019)", "2019", null),
        )) {
            assertEquals(raw, TitleNormalizer.Normalized(title, year), TitleNormalizer.normalize(raw))
        }
    }

    @Test
    fun aBareTrailingYear_capFollowsTheCurrentYear() {
        val now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        // Announced titles of the next two years still count as a release year...
        assertEquals(now + 2, p("Some Film ${now + 2}", now + 2).year)
        // ...later numbers are part of the title, with or without a provider year ("Blade Runner 2049").
        assertEquals("Some Film ${now + 3}", p("Some Film ${now + 3}").title)
        assertEquals(null, p("Some Film ${now + 3}").year)
        assertEquals("Blade Runner 2049", p("Blade Runner 2049", 2017).title)
    }

    @Test
    fun aBareTrailingYear_needsAnotherWordAndAnAgreeingProviderYear() {
        assertEquals(2024, p("Dune Part Two 2024").year)
        assertEquals("Dune Part Two", p("Dune Part Two 2024").title)
        // The provider says another year: the number is part of the title.
        assertEquals("Dune Part Two 2024", p("Dune Part Two 2024", providerYear = 2021).title)
        assertEquals(null, p("Dune Part Two 2024", providerYear = 2021).year)
        assertEquals(2024, p("Dune Part Two 2024", providerYear = 2024).year)
        // A dotted release name is a release: its year is a year.
        assertEquals(TitleNormalizer.Normalized("Dune Part Two", 2024), TitleNormalizer.normalize("Dune.Part.Two.2024.1080p.WEB-DL.x265"))
    }

    @Test
    fun colonTags_areStrippedOnlyForKnownCodes() {
        assertEquals("NCIS: Origins", q("NCIS: Origins"))
        assertEquals("CSI: Miami", q("CSI: Miami"))
        assertEquals("FBI: Most Wanted", q("FBI: Most Wanted"))
        assertEquals("IT: Chapter Two", q("IT: Chapter Two"))
        assertEquals("9-1-1: Lone Star", q("9-1-1: Lone Star"))
        assertEquals("2001: A Space Odyssey", q("2001: A Space Odyssey"))
        assertEquals("Der Pate", q("DE: Der Pate"))
        // A pipe tag is a tag, IT included.
        assertEquals("Il Padrino", q("IT| Il Padrino (1972)"))
        assertEquals("IT", p("IT| Il Padrino").language)
    }

    @Test
    fun itAndUs_areTitles() {
        assertEquals(TitleNormalizer.Normalized("IT", 2017), TitleNormalizer.normalize("IT (2017)"))
        assertEquals(TitleNormalizer.Normalized("US", 2019), TitleNormalizer.normalize("US (2019)"))
        assertEquals("Stephen King's IT", q("Stephen King's IT"))
        assertEquals("IT - Welcome to Derry", q("IT - Welcome to Derry"))
        assertEquals("FROM", q("FROM (2022)"))
        // A language code in brackets is a tag, in capitals.
        assertEquals("Film", q("Film [IT]"))
        assertEquals("IT", p("Film [IT]").language)
        assertEquals(null, p("Film (no)").language)
    }

    @Test
    fun arabicTags_areReadAtTheEnd() {
        val sub = p("AR| الجوكر (2019) مترجم")
        assertEquals("الجوكر", sub.title)
        assertEquals(2019, sub.year)
        assertEquals("AR", sub.language)
        assertEquals("SUBTITLED", sub.audioKind)
        assertEquals("AR", sub.subtitleLang)
        assertEquals("DUBBED", p("AR| الجوكر مدبلج").audioKind)
        val both = p("الجوكر مترجم عربي")
        assertEquals("الجوكر", both.title)
        assertEquals("AR", both.language)
        assertEquals("SUBTITLED", both.audioKind)
        assertEquals("الجوكر", q("الجوكر اجنبي"))
        // Only at the end: a title that merely holds the word keeps it.
        assertEquals("مترجم الأحلام", q("مترجم الأحلام"))
    }

    @Test
    fun turkishAndGermanTags() {
        val tr = p("TR| Kış Uykusu (2014) Altyazılı")
        assertEquals("Kış Uykusu", tr.title)
        assertEquals("SUBTITLED", tr.audioKind)
        assertEquals("TR", tr.subtitleLang)
        val dub = p("TR| Esaretin Bedeli (1994) Türkçe Dublaj")
        assertEquals("Esaretin Bedeli", dub.title)
        assertEquals("DUBBED", dub.audioKind)
        val omu = p("DE| Matrix (1999) OmU")
        assertEquals("Matrix", omu.title)
        assertEquals("DE", omu.language)
        assertEquals("SUBTITLED", omu.audioKind)
        val german = p("Fack ju Göthe 3 (2017) GERMAN")
        assertEquals("Fack ju Göthe 3", german.title)
        assertEquals("DE", german.language)
        assertEquals("Der Pate", p("Der Pate Synchronisiert").title)
        assertEquals("DUBBED", p("Der Pate Synchronisiert").audioKind)
    }

    @Test
    fun providerPrefixesAndDots() {
        assertEquals("Gangs of London", q("4K-NF - Gangs of London (2020)"))
        assertEquals("Dr. No", q("Dr. No (1962)"))
        assertEquals("Dune Part Two", q("Dune.Part.Two.2024.1080p.WEB-DL.x265"))
        assertEquals("S.W.A.T", q("S.W.A.T."))
        assertEquals("MAD MAX - Fury Road", q("MAD MAX - Fury Road (2015)"))
        assertEquals("1917 - The Movie", q("1917 - The Movie"))
    }

    @Test
    fun audioKindOfTheEnglishTags() {
        assertEquals("SUBTITLED", p("The Movie Name (2021) [HD] (MULTI-SUB)").audioKind)
        assertEquals("DUBBED", p("The Raid DUBBED AC3 5.1").audioKind)
        assertEquals(null, p("The Movie Name (2021)").audioKind)
    }
}
