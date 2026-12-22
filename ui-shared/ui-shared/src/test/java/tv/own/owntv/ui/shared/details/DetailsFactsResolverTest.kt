package tv.own.owntv.ui.shared.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.components.TechBadgeTone

class DetailsFactsResolverTest {
    private fun resolve(input: DetailsFactsInput) = DetailsFactsResolver.resolve(input)
    private fun base(name: String = "Movie 2024") = DetailsFactsInput(rawName = name, tmdbWins = true)

    @Test fun runtimeFallsBackToTmdbMinutes() {
        assertEquals(5400, resolve(base().copy(providerRuntimeSecs = 5400, tmdbRuntimeMin = 100)).runtimeSecs)
        assertEquals(6000, resolve(base().copy(providerRuntimeSecs = 0, tmdbRuntimeMin = 100)).runtimeSecs)
        assertEquals(6000, resolve(base().copy(tmdbRuntimeMin = 100)).runtimeSecs)
        assertNull(resolve(base().copy(tmdbRuntimeMin = 0)).runtimeSecs)
    }

    @Test fun overviewFollowsTheMetadataMode() {
        val both = base().copy(providerPlot = "provider", tmdbPlot = "tmdb")
        assertEquals("tmdb", resolve(both).overview)
        assertEquals("provider", resolve(both.copy(tmdbWins = false)).overview)
        assertEquals("tmdb", resolve(both.copy(tmdbWins = false, providerPlot = " ")).overview)
        assertNull(resolve(base()).overview)
    }

    @Test fun qualityLadder() {
        assertEquals("8K", DetailsFactsResolver.qualityBadge(5, null))
        assertEquals("4K", DetailsFactsResolver.qualityBadge(4, null))
        assertEquals("FHD", DetailsFactsResolver.qualityBadge(3, null))
        assertEquals("HD", DetailsFactsResolver.qualityBadge(2, null))
        assertNull(DetailsFactsResolver.qualityBadge(1, null))
        assertNull(DetailsFactsResolver.qualityBadge(0, null))
        assertNull(DetailsFactsResolver.qualityBadge(3, ReleaseRip.CAM))
    }

    @Test fun badgesInOrderWithWarning() {
        val facts = resolve(
            base("Dune HDCAM 1080p").copy(
                certification = "PG-13",
                qualityRank = 3,
                advertisedCapabilities = "Dolby Vision • Dolby Atmos",
                subtitleLang = "ar",
            ),
        )
        assertEquals(
            listOf(
                TechBadge("+12", ageTier = 12),
                TechBadge("CAM", TechBadgeTone.Warning),
                TechBadge("Dolby Vision"),
                TechBadge("Atmos"),
                TechBadge(SUBTITLES_BADGE),
            ),
            facts.badges,
        )
        assertEquals(ReleaseRip.CAM, facts.rip)
        assertEquals("+12", facts.ageRating)
    }

    @Test fun aCodeWithoutAnAgeGivesNoAgeBadge() {
        val facts = resolve(base().copy(certification = "NR", qualityRank = 4))
        assertNull(facts.ageRating)
        assertEquals(listOf(TechBadge("4K")), facts.badges)
    }

    @Test fun capabilityNames() {
        assertEquals(listOf("HDR10+", "5.1"), DetailsFactsResolver.capabilityBadges("HDR10+ • 5.1 Audio"))
        assertEquals(emptyList<String>(), DetailsFactsResolver.capabilityBadges(null))
        assertEquals(emptyList<String>(), DetailsFactsResolver.capabilityBadges(" • "))
    }

    @Test fun providerOnlyTitleHasOnlyProviderBadgesAndSections() {
        val facts = resolve(
            base("4K: Movie 2024").copy(qualityRank = 4, releaseDate = "2024-03-01", sourceName = "My IPTV", categoryName = "Action"),
        )
        assertEquals(listOf(TechBadge("4K")), facts.badges)
        assertNull(facts.ageRating)
        assertTrue(facts.castLine.isEmpty())
        assertEquals(
            listOf(DetailsSection.ReleaseDate("2024-03-01"), DetailsSection.Provider(listOf("My IPTV", "Action"))),
            facts.sections,
        )
    }

    @Test fun castSplitsIntoStarringAndSupporting() {
        val names = (1..25).map { "Actor $it" } + "Actor 1"
        val facts = resolve(base().copy(cast = names))
        assertEquals(names.take(DETAILS_STARRING_COUNT), facts.castLine)
        val starring = facts.sections.filterIsInstance<DetailsSection.Starring>().single()
        val supporting = facts.sections.filterIsInstance<DetailsSection.SupportingCast>().single()
        assertEquals(names.take(DETAILS_STARRING_COUNT), starring.names)
        assertEquals(names.drop(DETAILS_STARRING_COUNT).take(DETAILS_SUPPORTING_MAX), supporting.names)
    }

    @Test fun shortCastHasNoSupportingSection() {
        val facts = resolve(base().copy(cast = listOf("A", "B")))
        assertTrue(facts.sections.none { it is DetailsSection.SupportingCast })
    }

    @Test fun audioOnlyWhenTheTagsSaySo() {
        assertEquals(
            DetailsSection.Audio(DetailsAudio("ar", dubbed = true)),
            resolve(base().copy(audioKind = "DUBBED", providerLanguage = "ar")).sections.first(),
        )
        assertEquals(
            DetailsSection.Audio(DetailsAudio("ko", dubbed = false)),
            resolve(base().copy(audioKind = "SUBTITLED", originalLanguage = "ko", subtitleLang = "ar")).sections.first(),
        )
        assertTrue(resolve(base().copy(originalLanguage = "ko")).sections.none { it is DetailsSection.Audio })
    }

    @Test fun subtitlesMergeTagsAndDownloads() {
        val facts = resolve(base().copy(subtitleLang = "ar", downloadedSubtitleLangs = listOf("AR", "en", " ")))
        assertEquals(DetailsSection.Subtitles(listOf("ar", "en")), facts.sections.single())
    }

    @Test fun originalTitleAndDateRules() {
        val facts = resolve(base().copy(providerOriginalTitle = "Movie", displayTitle = "movie", releaseDate = "2024"))
        assertTrue(facts.sections.isEmpty())
        val other = resolve(base().copy(providerOriginalTitle = "Le Film", displayTitle = "The Film"))
        assertEquals(listOf(DetailsSection.OriginalTitle("Le Film")), other.sections)
    }
}
