package tv.own.owntv.features.details

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.resolveEffectiveRating
import tv.own.owntv.features.vod.mono.monoCardRating
import tv.own.owntv.features.vod.mono.movieHubHeroContent
import tv.own.owntv.features.vod.mono.seriesHubHeroContent
import tv.own.owntv.ui.shared.components.RatingSource

/** One title, one score and one source name: on the cards, in the hub's hero, on Details, in Search and in For you. */
class TitleRatingTest {
    private val scores = listOf(null, 0.0)

    private fun eachMix(check: (MetadataMode, imdb: Double?, tmdb: Double?, provider: Double?) -> Unit) {
        for (mode in MetadataMode.entries) for (imdb in scores + 8.6) for (tmdb in scores + 7.4) for (provider in scores + 9.1) check(mode, imdb, tmdb, provider)
    }

    private fun cache(tmdb: Double?) = MetadataCacheEntity(
        key = "k", tmdbId = 1, imdbId = null, type = "movie", title = "T", year = null, overview = null, posterPath = null, backdropPath = null,
        rating = tmdb, genresJson = null, castJson = null, trailerKey = null, logoPath = null, updatedAt = 1L,
    )

    private fun hub(movie: MovieEntity, imdb: Double?, tmdb: Double?, mode: MetadataMode) =
        movieHubHeroContent(movie, null, cache(tmdb), mode, imdb, "", null, ", ").let { it.rating to it.ratingSource }

    private fun hub(series: SeriesEntity, imdb: Double?, tmdb: Double?, mode: MetadataMode) =
        seriesHubHeroContent(series, null, cache(tmdb), mode, imdb, "", null, ", ").let { it.rating to it.ratingSource }

    @Test
    fun `a stored rating shows the same everywhere, whatever is known by now`() = eachMix { mode, imdb, tmdb, provider ->
        val stored = resolveEffectiveRating(imdb, provider, tmdb, mode)
        val movie = MovieEntity(sourceId = 1, name = "M", streamUrl = "", rating = provider, effectiveRatingX10 = stored.ratingX10, ratingSource = stored.source.name)
        val series = SeriesEntity(sourceId = 1, name = "S", rating = provider, effectiveRatingX10 = stored.ratingX10, ratingSource = stored.source.name)
        val expected = movie.displayRating(imdb, tmdb, mode)
        assertEquals(stored.ratingX10?.div(10.0), expected.first)
        assertEquals(expected, hub(movie, imdb, tmdb, mode))
        assertEquals(expected, series.displayRating(imdb, tmdb, mode))
        assertEquals(expected, hub(series, imdb, tmdb, mode))
        assertEquals(expected, monoCardRating(movie.effectiveRatingX10, movie.ratingSource, movie.rating))
        // Newer scores wait for the next calculation: no screen shows one score and then another.
        if (stored.ratingX10 != null) assertEquals(expected, movie.displayRating(9.9, 1.1, mode))
    }

    @Test
    fun `without a stored rating core's rule decides in both places`() = eachMix { mode, imdb, tmdb, provider ->
        val rule = resolveEffectiveRating(imdb, provider, tmdb, mode)
        val movie = MovieEntity(sourceId = 1, name = "M", streamUrl = "", rating = provider)
        val shown = movie.displayRating(imdb, tmdb, mode)
        assertEquals(rule.ratingX10?.div(10.0), shown.first)
        assertEquals(if (rule.ratingX10 == null) "PROVIDER" else rule.source.name, shown.second.name)
        assertEquals(shown, hub(movie, imdb, tmdb, mode))
    }

    @Test
    fun `IMDb comes first in every mode, then the mode decides`() {
        val movie = MovieEntity(sourceId = 1, name = "M", streamUrl = "", rating = 9.1)
        MetadataMode.entries.forEach { assertEquals(8.6 to RatingSource.IMDB, movie.displayRating(8.6, 7.4, it)) }
        assertEquals(7.4 to RatingSource.TMDB, movie.displayRating(null, 7.4, MetadataMode.TMDB_ONLY))
        assertEquals(9.1 to RatingSource.PROVIDER, movie.displayRating(null, 7.4, MetadataMode.PROVIDER_PLUS_TMDB))
        assertEquals(9.1 to RatingSource.PROVIDER, movie.displayRating(null, 7.4, MetadataMode.PROVIDER))
        assertEquals(null to RatingSource.PROVIDER, movie.copy(rating = null).displayRating(null, null, MetadataMode.TMDB_ONLY))
    }
}
