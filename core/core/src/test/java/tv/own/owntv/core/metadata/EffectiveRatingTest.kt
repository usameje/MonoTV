package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class EffectiveRatingTest {
    @Test
    fun `local IMDb rating takes precedence in all metadata modes`() {
        MetadataMode.entries.forEach { mode ->
            assertEquals(
                EffectiveRating(86, EffectiveRatingSource.IMDB),
                resolveEffectiveRating(8.6, 9.1, 7.4, mode),
            )
        }
    }

    @Test
    fun `provider only excludes TMDB while provider first falls back to TMDB`() {
        assertEquals(
            EffectiveRating(null, EffectiveRatingSource.NONE),
            resolveEffectiveRating(null, null, 7.4, MetadataMode.PROVIDER),
        )
        assertEquals(
            EffectiveRating(74, EffectiveRatingSource.TMDB),
            resolveEffectiveRating(null, null, 7.4, MetadataMode.PROVIDER_PLUS_TMDB),
        )
    }

    @Test
    fun `effective provider and TMDB fallback follow the selected metadata mode`() {
        assertEquals(
            EffectiveRating(83, EffectiveRatingSource.PROVIDER),
            resolveEffectiveRating(null, 8.3, 7.4, MetadataMode.PROVIDER_PLUS_TMDB),
        )
        assertEquals(
            EffectiveRating(74, EffectiveRatingSource.TMDB),
            resolveEffectiveRating(null, 8.3, 7.4, MetadataMode.TMDB_ONLY),
        )
        assertEquals(
            EffectiveRating(83, EffectiveRatingSource.PROVIDER),
            resolveEffectiveRating(null, 8.3, null, MetadataMode.TMDB_ONLY),
        )
    }

    @Test
    fun `nonpositive and nonfinite scores resolve to none`() {
        assertEquals(
            EffectiveRating(null, EffectiveRatingSource.NONE),
            resolveEffectiveRating(null, 0.0, Double.NaN, MetadataMode.TMDB_ONLY),
        )
    }

    @Test
    fun `ratings above ten are rejected before precedence fallback`() {
        assertEquals(
            EffectiveRating(74, EffectiveRatingSource.TMDB),
            resolveEffectiveRating(null, 602.0, 7.4, MetadataMode.PROVIDER_PLUS_TMDB),
        )
        assertEquals(
            EffectiveRating(83, EffectiveRatingSource.PROVIDER),
            resolveEffectiveRating(63.3, 8.3, 7.4, MetadataMode.PROVIDER_PLUS_TMDB),
        )
        assertEquals(
            EffectiveRating(null, EffectiveRatingSource.NONE),
            resolveEffectiveRating(null, 63.3, 10.1, MetadataMode.PROVIDER_PLUS_TMDB),
        )
        assertEquals(
            EffectiveRating(100, EffectiveRatingSource.PROVIDER),
            resolveEffectiveRating(null, 10.0, null, MetadataMode.PROVIDER),
        )
    }

    @Test
    fun storedRatingWins_andOnlyWithoutOneTheRuleDecides() {
        for (mode in MetadataMode.entries) for (imdb in listOf(null, 8.6)) for (tmdb in listOf(null, 7.4)) for (provider in listOf(null, 9.1)) {
            val rule = resolveEffectiveRating(imdb, provider, tmdb, mode)
            assertEquals(rule, displayedRating(rule.ratingX10, rule.source.name, imdb, provider, tmdb, mode))
            assertEquals(rule, displayedRating(null, "NONE", imdb, provider, tmdb, mode))
            assertEquals(EffectiveRating(61, EffectiveRatingSource.TMDB), displayedRating(61, "TMDB", imdb, provider, tmdb, mode))
        }
    }
}
