package tv.own.owntv.ui.shared.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgeTierTest {
    private fun assertTier(tier: Int, vararg codes: String) = codes.forEach { assertEquals("'$it'", tier, ageTierOf(it)) }

    @Test fun everyListedCode() {
        assertTier(0, "G", "TV-Y", "TV-G", "U", "0")
        assertTier(6, "PG", "TV-PG", "TV-Y7", "TV-Y7-FV", "6")
        assertTier(12, "PG-13", "12", "12A")
        assertTier(16, "TV-14", "R", "15", "16", "16A", "MA15+", "MA 15+", "MA15", "M")
        assertTier(18, "TV-MA", "NC-17", "R18", "R18+", "R 18+", "X", "18")
    }

    @Test fun otherNumbersRoundUp() {
        assertTier(6, "1", "5")
        assertTier(12, "7", "9", "11")
        assertTier(16, "13", "14")
        assertTier(18, "17", "19", "21", "99", "99999999999")
    }

    @Test fun numbersWithPlusOrPrefix() {
        assertTier(12, "12+", "+12", "FSK 12", "FSK12", "ab 12", "FSK ab 12", "fsk-7", "٧+")
        assertTier(0, "FSK 0", "ab 0")
        assertTier(16, "16 +", "FSK 16")
    }

    @Test fun caseSpacesAndHyphensDoNotMatter() {
        assertTier(12, "pg-13", "PG 13", "PG13", " Pg\u201113 ")
        assertTier(18, "tv ma", "TVMA", "nc17", "r-18")
        assertTier(6, "tv-y7 fv")
    }

    @Test fun unknownCodesGiveNoAge() {
        listOf(null, "", "  ", "-", "+", "NR", "Unrated", "Not Rated", "null", "MA", "R16", "FSK", "ab", "K-16", "16x", "1.5")
            .forEach { assertNull("'$it'", ageTierOf(it)) }
    }

    @Test fun theLabelReadsBackAsItsTier() {
        listOf(0, 6, 12, 16, 18).forEach { assertEquals(it, ageTierOf(ageTierLabel(it))) }
        assertEquals(TechBadge("+12", ageTier = 12), ageBadge(12))
    }
}
