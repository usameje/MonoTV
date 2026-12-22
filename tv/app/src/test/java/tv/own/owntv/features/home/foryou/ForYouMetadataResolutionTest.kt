package tv.own.owntv.features.home.foryou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.details.titleRating
import tv.own.owntv.ui.shared.components.RatingSource

class ForYouMetadataResolutionTest {

    @Test
    fun ratingOnlyMoviePanelStillNeedsOverviewAndGenresResolution() {
        val key = movieMetaKey(4L)
        val partial = PanelMetadata(localImdbRating = 8.2)
        val panelMeta = mapOf(key to partial)

        assertTrue(needsFullPanelMetadata(panelMeta, key))

        val resolved = mergeResolvedPanelMetadata(
            partial,
            PanelMetadata(overview = "Movie overview", genres = listOf("Drama")),
        )
        assertTrue(resolved.metadataResolved)
        assertEquals("Movie overview", resolved.overview)
        assertEquals(listOf("Drama"), resolved.genres)
        assertEquals(8.2, resolved.localImdbRating!!, 0.0)
        assertFalse(needsFullPanelMetadata(mapOf(key to resolved), key))
    }

    @Test
    fun ratingOnlySeriesPanelStillNeedsOverviewAndGenresResolution() {
        val key = seriesMetaKey(7L)
        val partial = PanelMetadata(localImdbRating = 7.9)
        val panelMeta = mapOf(key to partial)

        assertTrue(needsFullPanelMetadata(panelMeta, key))

        val resolved = mergeResolvedPanelMetadata(
            partial,
            PanelMetadata(overview = "Series overview", genres = listOf("History")),
        )
        assertTrue(resolved.metadataResolved)
        assertEquals("Series overview", resolved.overview)
        assertEquals(listOf("History"), resolved.genres)
        assertEquals(7.9, resolved.localImdbRating!!, 0.0)
        assertFalse(needsFullPanelMetadata(mapOf(key to resolved), key))
    }

    @Test
    fun localRatingUpdatePreservesResolvedPanelAndImdbSource() {
        val resolved = mergeResolvedPanelMetadata(
            null,
            PanelMetadata(
                overview = "Overview",
                genres = listOf("Drama"),
                durationSecs = 1_200,
                trailerKey = "trailer",
            ),
        )

        val updated = resolved.withLocalImdbRating(8.4)

        assertTrue(updated.metadataResolved)
        assertEquals("Overview", updated.overview)
        assertEquals(listOf("Drama"), updated.genres)
        assertEquals(1_200, updated.durationSecs)
        assertEquals("trailer", updated.trailerKey)
        assertEquals(8.4, updated.localImdbRating!!, 0.0)
        assertEquals(
            RatingSource.IMDB,
            titleRating(null, "NONE", updated.localImdbRating, null, updated.rating, updated.mode).second,
        )
    }

    @Test
    fun continueMetadataKeyDoesNotCollideWithMovieRatingPanel() {
        val movieKey = movieMetaKey(4L)
        val continueKey = continueMetaKey("movie:4")

        assertNotEquals(movieKey, continueKey)
        assertTrue(
            needsFullPanelMetadata(
                mapOf(movieKey to PanelMetadata(localImdbRating = 8.2)),
                continueKey,
            ),
        )
    }
}
