package tv.own.owntv.core.metadata

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbCertificationTest {

    @Test
    fun movie_takesTheFirstNonBlankUsCertification() {
        val json = JSONObject(
            """{"release_dates":{"results":[
                {"iso_3166_1":"GB","release_dates":[{"certification":"15"}]},
                {"iso_3166_1":"US","release_dates":[{"certification":""},{"certification":"PG-13"}]}]}}""",
        )
        assertEquals("PG-13", parseMovieCertification(json))
    }

    @Test
    fun tv_fallsBackToGbAndIgnoresOtherCountries() {
        val gb = JSONObject("""{"content_ratings":{"results":[{"iso_3166_1":"GB","rating":"12"}]}}""")
        val other = JSONObject("""{"content_ratings":{"results":[{"iso_3166_1":"DE","rating":"16"}]}}""")
        assertEquals("12", parseTvCertification(gb))
        assertNull(parseTvCertification(other))
        assertNull(parseTvCertification(JSONObject("{}")))
    }

    @Test
    fun theUsersRegionComesFirstThenTheUs() {
        val json = JSONObject(
            """{"release_dates":{"results":[
                {"iso_3166_1":"US","release_dates":[{"certification":"R"}]},
                {"iso_3166_1":"DE","release_dates":[{"certification":"16"}]}]}}""",
        )
        assertEquals("16", parseMovieCertification(json, "de"))
        assertEquals("R", parseMovieCertification(json, "FR"))
        assertEquals("R", parseMovieCertification(json, ""))
    }

    @Test
    fun oldRowsWithoutAnAgeRatingAreFetchedAgain() {
        val now = 100L * 3600 * 1000
        assertEquals(true, certificationNeedsBackfill(true, null, 0L, now))
        assertEquals(true, certificationNeedsBackfill(true, null, 0L, now))
        // Checked and none, a row just written, and rows that never carry one are left alone.
        assertEquals(false, certificationNeedsBackfill(true, NO_CERTIFICATION, 0L, now))
        assertEquals(false, certificationNeedsBackfill(true, null, now - 1000L, now))
        assertEquals(false, certificationNeedsBackfill(false, null, 0L, now))
    }
}
