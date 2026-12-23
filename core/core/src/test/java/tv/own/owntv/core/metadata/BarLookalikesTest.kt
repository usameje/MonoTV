package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.catalog.ProviderCatalogMetadataParser
import tv.own.owntv.core.live.CategoryLabels
import tv.own.owntv.core.live.CategoryNameSource
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.core.live.ProviderTags

/** Every bar providers write reads as "|", for titles, channels and categories. All names are invented. */
class BarLookalikesTest {
    private val bars = BarLookalikes.ALL.map(Char::toString) + "|"

    @Test
    fun everyBarEndsATitlesPrefix() = bars.forEach { bar ->
        for (raw in listOf("DE$bar A New Dawn", "DE $bar A New Dawn", "${bar}DE$bar A New Dawn", "DE${bar}A New Dawn")) {
            val parsed = TitleNormalizer.parse(raw)
            assertEquals(raw, "A New Dawn", parsed.title)
            assertEquals(raw, "DE", parsed.language)
        }
    }

    @Test
    fun stackedTagsComeOffAlsoWithMixedBars() = bars.forEach { bar ->
        val parsed = ProviderCatalogMetadataParser.parse("DE$bar 4K$bar VIP| A New Dawn (2021) ${bar}FR$bar", null)
        assertEquals("A New Dawn", parsed.canonicalTitle)
        assertEquals("DE", parsed.language)
        assertEquals(2021, parsed.parsedYear)
        assertEquals(4, parsed.qualityRank)
    }

    @Test
    fun aPlaylistsOwnColonPrefixIsFoundBehindEveryBar() = bars.forEach { bar ->
        assertEquals(bar, "XYZ", ColonPrefixDetector.extractCandidate("DE$bar XYZ: A New Dawn"))
    }

    @Test
    fun everyBarEndsAChannelsCountryAndTag() = bars.forEach { bar ->
        val name = LiveNames.read("DE$bar 4K $bar North 1 HD")
        assertEquals(bar, "North 1", name.name)
        assertEquals(bar, listOf("DE"), name.countries)
        assertEquals(bar, listOf("4K", "HD"), name.tags)
        assertEquals(bar, "North News", ProviderTags.parse("DE$bar North News").name)
        assertEquals(bar, "DE", ProviderTags.parse("DE $bar North News").country)
        assertEquals(bar, "North News", ProviderTags.withoutCountryPrefix("DE$bar North News"))
    }

    @Test
    fun everyBarEndsACategorysCountry() = bars.forEach { bar ->
        val labels = CategoryLabels.of(listOf("DE$bar Drama", "FR$bar Drama").map { CategoryNameSource(it, false, null) })
        assertEquals(bar, listOf("Drama" to "DE", "Drama" to "FR"), labels.map { it.name to it.detail })
    }

    @Test
    fun realTitlesStayAsTheyAre() {
        for (title in listOf("IT", "I, Robot", "Ill Wind", "l'Avventura", "1917", "MAD MAX - Fury Road", "NCIS: Origins", "أفاتار", "الجوكر", "एक था राजा।", "丨 Ching", "İyi Günler")) {
            assertSame(title, BarLookalikes.fold(title))
            assertEquals(title, title, TitleNormalizer.parse(title).title)
        }
    }

    @Test
    fun aNameWithoutACountryKeepsItsOwnBar() = assertEquals("North │ South", ProviderTags.parse("North │ South").name)
}
