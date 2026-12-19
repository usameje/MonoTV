package tv.own.owntv.ui.shared.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsFormatterTest {

    @Test
    fun `cleanDisplayProviderTitle strips provider prefixes but keeps franchise colons`() {
        assertEquals("Al Hayba", cleanDisplayProviderTitle(null, "AR-SHAM: Al Hayba"))
        assertEquals("Morocco Film", cleanDisplayProviderTitle(null, "AR-MA: Morocco Film"))
        assertEquals("Turkish Show", cleanDisplayProviderTitle(null, "AR-TR-S: Turkish Show"))
        assertEquals("Four Part", cleanDisplayProviderTitle(null, "AR-TR-S-HD: Four Part"))
        assertEquals("Best Movie", cleanDisplayProviderTitle(null, "TOP: Best Movie"))
        assertEquals("Stacked Film", cleanDisplayProviderTitle(null, "TOP: AR-MA: Stacked Film"))
        assertEquals("Premium Show", cleanDisplayProviderTitle(null, "VIP: Premium Show"))
        assertEquals("Dune", cleanDisplayProviderTitle("4K-OSN+: Dune", "4K-OSN+: Dune"))
        assertEquals("الهيبة", cleanDisplayProviderTitle(null, "AR-ST: الهيبة"))
        assertEquals("Inception", cleanDisplayProviderTitle(null, "|EN| |4K| Inception"))
        assertEquals("NCIS: Los Angeles", cleanDisplayProviderTitle("NCIS: Los Angeles", "EN| NCIS: Los Angeles"))
        assertEquals("CSI: Miami", cleanDisplayProviderTitle(null, "CSI: Miami"))
        assertEquals("FBI: Most Wanted", cleanDisplayProviderTitle(null, "FBI: Most Wanted"))
        assertEquals("IT: Chapter Two", cleanDisplayProviderTitle(null, "IT: Chapter Two"))
        assertEquals("Top: Gunner", cleanDisplayProviderTitle(null, "Top: Gunner"))
    }

    @Test
    fun `cleanDisplayProviderTitle retains original if stripping leaves too little`() {
        assertEquals("AR-1: X", cleanDisplayProviderTitle(null, "AR-1: X"))
    }

    @Test
    fun `resolveDetailsTitle respects tmdbWins precedence`() {
        assertEquals(
            "Dune: Part Two",
            resolveDetailsTitle("Dune: Part Two", "Dune 2", "4K-OSN+: Dune 2", tmdbWins = true),
        )
        assertEquals(
            "Dune 2",
            resolveDetailsTitle("Dune: Part Two", "Dune 2", "4K-OSN+: Dune 2", tmdbWins = false),
        )
        assertEquals(
            "Al Hayba",
            resolveDetailsTitle(null, "", "AR-SHAM: Al Hayba", tmdbWins = true),
        )
    }

    @Test
    fun `progress helpers handle resume completed sentinel and remaining seconds`() {
        assertTrue(canResume(positionMs = 120_000L, durationMs = 600_000L, completed = false))
        assertFalse(canResume(positionMs = 1L, durationMs = 1L, completed = true))
        assertFalse(canResume(positionMs = 0L, durationMs = 600_000L, completed = false))

        assertEquals(480, remainingSeconds(positionMs = 120_000L, durationMs = 600_000L, completed = false))
        assertEquals(60, remainingSeconds(positionMs = 590_000L, durationMs = 600_000L, completed = false))
        assertNull(remainingSeconds(positionMs = 1L, durationMs = 1L, completed = true))

        assertEquals(1f, progressFraction(positionMs = 1L, durationMs = 1L, completed = true))
        assertEquals(0.25f, progressFraction(positionMs = 250L, durationMs = 1_000L, completed = false))
        assertNull(progressFraction(positionMs = 0L, durationMs = 1_000L, completed = false))
    }

    @Test
    fun `parseJsonStringList and actorInitials handle normal and edge inputs`() {
        assertEquals(listOf("Action", "Drama"), parseJsonStringList("""["Action", "", "Drama"]"""))
        assertEquals(emptyList<String>(), parseJsonStringList(null))
        assertEquals(emptyList<String>(), parseJsonStringList("not-json"))

        assertEquals("TH", actorInitials("Tom Hanks"))
        assertEquals("Z", actorInitials("Zendaya"))
        assertEquals("RD", actorInitials("Robert Downey Jr."))
        assertEquals("", actorInitials("   "))
    }

    @Test
    fun `rankSimilarCandidates prioritizes shared genres and deduplicates signatures`() {
        val candidates = listOf(
            SimilarCandidate(1L, 10L, "target", setOf("Action", "Sci-Fi"), 5, 500L),
            SimilarCandidate(2L, 10L, "cat-only", emptySet(), 10, 900L),
            SimilarCandidate(3L, 20L, "two-genres", setOf("Action", "Sci-Fi"), 3, 200L),
            SimilarCandidate(4L, 20L, "two-genres", setOf("Action", "Sci-Fi"), 9, 400L),
            SimilarCandidate(5L, 10L, "one-genre", setOf("Action"), 1, 100L),
            SimilarCandidate(6L, 30L, "unrelated", setOf("Comedy"), 10, 1000L),
        )
        val ranked = rankSimilarCandidates(
            targetId = 1L,
            targetCategoryId = 10L,
            targetSignature = "target",
            targetGenres = setOf("Action", "Sci-Fi"),
            candidates = candidates,
            limit = 10,
        )
        assertEquals(listOf(4L, 5L, 2L), ranked)
    }

    @Test
    fun `positiveRatingOrNull hides null, zero, negative, and non-finite scores`() {
        assertNull(positiveRatingOrNull(null))
        assertNull(positiveRatingOrNull(0.0))
        assertNull(positiveRatingOrNull(-3.2))
        assertNull(positiveRatingOrNull(Double.NaN))
        assertNull(positiveRatingOrNull(Double.POSITIVE_INFINITY))
        assertEquals(7.4, positiveRatingOrNull(7.4)!!, 0.0)
    }

    @Test
    fun `formatSeasonEpisodeBadge isolates LTR order and forces western digits`() {
        assertEquals("\u2066S2 E14\u2069", formatSeasonEpisodeBadge(2, 14))
        assertEquals("\u2066S0 E1\u2069", formatSeasonEpisodeBadge(0, 1))
    }

    @Test
    fun `formatCastSummary trims blanks, deduplicates preserving order, and respects limit`() {
        val names = listOf("  Ana  ", "", "   ", "Ben", "Ana", "Cara", "Dan", "Eve")
        assertEquals("Ana, Ben, Cara, Dan", formatCastSummary(names))
        assertEquals("Ana, Ben", formatCastSummary(names, maxNames = 2))
        assertEquals("", formatCastSummary(names, maxNames = 0))
    }
}
