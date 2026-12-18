package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.catalog.PlaylistColonPrefixStore

class ColonPrefixDetectorTest {

    @Test
    fun thresholdBoundary_14Ignored_15Detected() {
        val below = (1..14).map { "NF: Movie $it" } + (1..80).map { "Plain Movie $it" }
        assertEquals(emptySet<String>(), ColonPrefixDetector.detect(below))

        val atThreshold = (1..15).map { "NF: Movie $it" } + (1..80).map { "Plain Movie $it" }
        assertEquals(setOf("NF"), ColonPrefixDetector.detect(atThreshold))
    }

    @Test
    fun smallPlaylists_protectTinyRealLists_andDetectHighShareAboveFloor() {
        val tiny = listOf("IT: Chapter One", "IT: Chapter Two", "Dune: Part Two", "NCIS: Origins")
        assertEquals(emptySet<String>(), ColonPrefixDetector.detect(tiny))

        val smallWithRealTitles = (1..5).map { "CSI: Episode $it" } + (1..15).map { "Normal $it" }
        assertEquals(emptySet<String>(), ColonPrefixDetector.detect(smallWithRealTitles))

        val smallWithProviderPrefix = (1..8).map { "NF: Movie $it" } + (1..12).map { "Normal $it" }
        assertEquals(setOf("NF"), ColonPrefixDetector.detect(smallWithProviderPrefix))
    }

    @Test
    fun belowThresholdRealTitlesAndDigitsOnlyStayUntouched() {
        val titles = buildList {
            add("IT: Chapter Two")
            add("IT: Welcome to Derry")
            repeat(5) { add("NCIS: Origins $it") }
            repeat(5) { add("CSI: Miami $it") }
            repeat(3) { add("FBI: Most Wanted $it") }
            repeat(2) { add("DUNE: PART TWO $it") }
            repeat(20) { add("2001: A Space Odyssey $it") }
            repeat(20) { add("9-1-1: Lone Star $it") }
            repeat(50) { add("Regular Movie $it") }
        }
        assertEquals(emptySet<String>(), ColonPrefixDetector.detect(titles))
    }

    @Test
    fun recurringProviderAndItalianPrefixesAreDetected() {
        val titles = buildList {
            repeat(20) { add("NF: Movie $it") }
            repeat(18) { add("AMZ: Show $it") }
            repeat(15) { add("XYZ: Unknown $it") }
            repeat(50) { add("IT: Film Italiano $it") }
            repeat(100) { add("Regular Movie $it") }
        }
        assertEquals(setOf("NF", "AMZ", "XYZ", "IT"), ColonPrefixDetector.detect(titles))
    }

    @Test
    fun excludedFranchisePrefixesAreNeverDetected() {
        val titles = buildList {
            for (tag in ColonPrefixDetector.EXCLUDED_PREFIXES) {
                repeat(25) { add("$tag: Event $it") }
            }
            repeat(20) { add("SHD: Real Prefix $it") }
        }
        val detected = ColonPrefixDetector.detect(titles)
        assertEquals(setOf("SHD"), detected)
        for (tag in ColonPrefixDetector.EXCLUDED_PREFIXES) {
            assertFalse("$tag should remain excluded", tag in detected)
        }
    }

    @Test
    fun knownColonTagsAreSkipped_andStackedTagsStillDetectUnknownSuffix() {
        val titles = buildList {
            repeat(20) { add("DE: Film $it") }
            repeat(20) { add("4K: Movie $it") }
            repeat(20) { add("VIP: Title $it") }
            repeat(20) { add("AR-ST: فيلم $it") }
            repeat(15) { add("EN| NF: Stacked One $it") }
            repeat(15) { add("4K: AMZ: Stacked Two $it") }
        }
        assertEquals(setOf("NF", "AMZ"), ColonPrefixDetector.detect(titles))
    }

    @Test
    fun extractCandidate_rejectsMalformedAndEmptyAfterColon() {
        assertNull(ColonPrefixDetector.extractCandidate("-AR: Something"))
        assertNull(ColonPrefixDetector.extractCandidate("AR-: Something"))
        assertNull(ColonPrefixDetector.extractCandidate("NF:"))
        assertNull(ColonPrefixDetector.extractCandidate("NF:   "))
        assertNull(ColonPrefixDetector.extractCandidate("Lower: Title"))
    }

    @Test
    fun compoundTagsAndTitleNormalizerIntegration() {
        val compounds = (1..15).map { "AMZ-PRIME: Show $it" } + (1..65).map { "Plain $it" }
        assertEquals(setOf("AMZ-PRIME"), ColonPrefixDetector.detect(compounds))

        val nfParsed = TitleNormalizer.parse("NF: Inception (2010)", extraColonTags = setOf("NF"))
        assertEquals("Inception", nfParsed.title)
        assertEquals(2010, nfParsed.year)
        assertNull(nfParsed.language)

        val itParsed = TitleNormalizer.parse("IT: Il Padrino (1972)", extraColonTags = setOf("IT"))
        assertEquals("Il Padrino", itParsed.title)
        assertEquals(1972, itParsed.year)
        assertEquals("IT", itParsed.language)

        val compoundStripped = TitleNormalizer.parse("NF-ORIG: Stranger Things", extraColonTags = setOf("NF"))
        assertEquals("Stranger Things", compoundStripped.title)

        // Without extraColonTags, IT: Chapter Two stays intact.
        assertEquals("IT: Chapter Two", TitleNormalizer.normalize("IT: Chapter Two").query)
    }

    @Test
    fun playlistColonPrefixStoreJsonRoundTrip_distinguishesMissingFromEmpty() {
        val encoded = PlaylistColonPrefixStore.serializeJson(
            mapOf(
                1L to setOf("NF", "AMZ"),
                2L to emptySet(),
            ),
        )
        val decoded = PlaylistColonPrefixStore.parseJson(encoded)
        assertEquals(setOf("NF", "AMZ"), decoded[1L])
        assertEquals(emptySet<String>(), decoded[2L])
        assertTrue(decoded.containsKey(2L))
        assertNull(decoded[3L])
    }
}
