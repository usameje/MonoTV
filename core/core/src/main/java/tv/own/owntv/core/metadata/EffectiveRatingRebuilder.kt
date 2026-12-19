package tv.own.owntv.core.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.dao.EffectiveRatingCandidate
import tv.own.owntv.core.database.dao.EffectiveRatingDao
import tv.own.owntv.core.database.dao.EffectiveRatingUpdate
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

class EffectiveRatingRebuilder(
    private val dao: EffectiveRatingDao,
    private val settings: SettingsRepository,
) {
    suspend fun rebuildAll() = rebuild(null, null, null, null)

    suspend fun rebuildSource(sourceId: Long) = rebuild(sourceId, null, null, null)

    suspend fun rebuildItem(mediaType: MediaType, itemId: Long) {
        when (mediaType) {
            MediaType.MOVIE -> rebuild(null, itemId, null, mediaType)
            MediaType.SERIES -> rebuild(null, itemId, null, mediaType)
            else -> Unit
        }
    }

    suspend fun rebuildTmdbId(tmdbId: Int, mediaType: MediaType) {
        rebuild(null, null, tmdbId, mediaType)
    }

    private suspend fun rebuild(
        sourceId: Long?,
        itemId: Long?,
        tmdbId: Int?,
        mediaType: MediaType?,
    ) = withContext(Dispatchers.IO) {
        val mode = settings.metadataMode.first()
        if (mediaType == null || mediaType == MediaType.MOVIE) rebuildMovies(sourceId, itemId, tmdbId, mode)
        if (mediaType == null || mediaType == MediaType.SERIES) rebuildSeries(sourceId, itemId, tmdbId, mode)
    }

    private suspend fun rebuildMovies(sourceId: Long?, itemId: Long?, tmdbId: Int?, mode: MetadataMode) {
        var afterId = 0L
        do {
            val candidates = dao.movieRatingBatch(afterId, sourceId, itemId, tmdbId, BATCH_SIZE)
            if (candidates.isEmpty()) return
            dao.setMovieRatings(candidates.map { it.toUpdate(mode) })
            afterId = candidates.last().itemId
        } while ((itemId == null || tmdbId != null) && candidates.size == BATCH_SIZE)
    }

    private suspend fun rebuildSeries(sourceId: Long?, itemId: Long?, tmdbId: Int?, mode: MetadataMode) {
        var afterId = 0L
        do {
            val candidates = dao.seriesRatingBatch(afterId, sourceId, itemId, tmdbId, BATCH_SIZE)
            if (candidates.isEmpty()) return
            dao.setSeriesRatings(candidates.map { it.toUpdate(mode) })
            afterId = candidates.last().itemId
        } while ((itemId == null || tmdbId != null) && candidates.size == BATCH_SIZE)
    }

    private fun EffectiveRatingCandidate.toUpdate(mode: MetadataMode): EffectiveRatingUpdate {
        val resolved = resolveEffectiveRating(
            localImdbRating = imdbRatingX10?.div(10.0),
            providerRating = providerRating,
            tmdbRating = tmdbRating,
            mode = mode,
        )
        return EffectiveRatingUpdate(itemId, resolved.ratingX10, resolved.source.name)
    }

    private companion object {
        const val BATCH_SIZE = 400
    }
}
