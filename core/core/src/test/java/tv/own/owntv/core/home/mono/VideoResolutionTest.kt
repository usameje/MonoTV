package tv.own.owntv.core.home.mono

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin.PLAYBACK
import tv.own.owntv.core.home.mono.VideoResolutionOrigin.VOD_INFO
import tv.own.owntv.core.home.mono.VideoResolutionOrigin.VOD_INFO_EMPTY
import tv.own.owntv.core.home.mono.VideoResolutionRules.RANK_4K
import tv.own.owntv.core.home.mono.VideoResolutionRules.RANK_FHD
import tv.own.owntv.core.home.mono.VideoResolutionRules.RANK_HD
import tv.own.owntv.core.home.mono.VideoResolutionRules.RANK_SD
import tv.own.owntv.core.model.SourceType

class VideoResolutionTest {

    private val key = VideoContentKey(1L, VideoContentKey.MOVIE, "42")

    private fun row(w: Int, h: Int, origin: String) = VideoResolutionEntity(1L, "MOVIE", "42", w, h, origin, 1L)

    // --- Classification: the higher of the width tier and the height tier ---

    @Test
    fun scopeFilmIsFhd() = assertEquals(RANK_FHD, VideoResolutionRules.rank(1920, 800))

    @Test
    fun fourByThreeFhdIsFhd() = assertEquals(RANK_FHD, VideoResolutionRules.rank(1440, 1080))

    @Test
    fun scopeUhdIs4k() = assertEquals(RANK_4K, VideoResolutionRules.rank(3840, 1600))

    @Test
    fun sdSizesAreSd() {
        assertEquals(RANK_SD, VideoResolutionRules.rank(720, 576))
        assertEquals(RANK_SD, VideoResolutionRules.rank(854, 480))
    }

    @Test
    fun slightlyCroppedEncodesKeepTheirTier() {
        assertEquals(RANK_4K, VideoResolutionRules.rank(3832, 1596))
        assertEquals(RANK_HD, VideoResolutionRules.rank(1280, 536))
        assertEquals(RANK_FHD, VideoResolutionRules.rank(2560, 1440))
    }

    // --- Priority: measured, then get_vod_info, then the title ---

    @Test
    fun noStoredSizeUsesTheTitle() = assertEquals(RANK_4K, VideoResolutionRules.qualityRank(RANK_4K, null))

    @Test
    fun realSdSizeBeatsA4kTitle() = assertEquals(RANK_SD, VideoResolutionRules.qualityRank(RANK_4K, row(720, 400, PLAYBACK)))

    @Test
    fun panelSizeBeatsTheTitle() = assertEquals(RANK_FHD, VideoResolutionRules.qualityRank(RANK_4K, row(1920, 1080, VOD_INFO)))

    @Test
    fun emptyPanelAnswerFallsBackToTheTitle() = assertEquals(RANK_HD, VideoResolutionRules.qualityRank(RANK_HD, row(0, 0, VOD_INFO_EMPTY)))

    @Test
    fun measuredReplacesAPanelSizeButAPanelSizeNeverReplacesMeasured() {
        val measured = VideoResolutionRules.playbackRow(row(1920, 1080, VOD_INFO), key, 3840, 2160, allowLower = false, now = 2L)
        assertEquals(PLAYBACK, measured?.origin)
        assertNull(VideoResolutionRules.vodInfoRow(row(3840, 2160, PLAYBACK), key, 1920 to 1080, now = 3L))
    }

    @Test
    fun playbackIgnoresZeroAndTheSameValue() {
        assertNull(VideoResolutionRules.playbackRow(null, key, 0, 1080, allowLower = true, now = 1L))
        assertNull(VideoResolutionRules.playbackRow(row(1920, 1080, PLAYBACK), key, 1920, 1080, allowLower = true, now = 1L))
    }

    @Test
    fun aSmallerMeasurementNeedsToHoldBeforeItReplacesALargerOne() {
        val stored = row(3840, 2160, PLAYBACK)
        assertNull(VideoResolutionRules.playbackRow(stored, key, 1280, 720, allowLower = false, now = 1L))
        assertEquals(1280, VideoResolutionRules.playbackRow(stored, key, 1280, 720, allowLower = true, now = 1L)?.width)
    }

    @Test
    fun contentKeysParseFilmsEpisodesAndLiveChannels() {
        assertEquals(key, VideoContentKey.parse("1:MOVIE:42"))
        assertEquals(VideoContentKey(3L, "EPISODE", "a:b"), VideoContentKey.parse("3:EPISODE:a:b"))
        assertEquals(VideoContentKey(1L, "LIVE", "42"), VideoContentKey.parse("1:LIVE:42"))
        assertNull(VideoContentKey.parse("1:CATCHUP:42"))
        assertNull(VideoContentKey.parse("http://host/movie/u/p/42.mkv"))
        assertNull(VideoContentKey.parse(null))
        assertEquals("1:MOVIE:42", key.text)
    }

    // --- get_vod_info replies ---

    @Test
    fun vodInfoReadsNumbersAndNumericText() {
        assertEquals(1920 to 800, XtreamVodInfo.videoSize("""{"info":{"video":{"width":1920,"height":"800"}}}"""))
    }

    @Test
    fun vodInfoWithoutASizeIsEmpty() {
        assertNull(XtreamVodInfo.videoSize("""{"info":[],"movie_data":{}}"""))
        assertNull(XtreamVodInfo.videoSize("""{"info":{"video":[]}}"""))
        assertNull(XtreamVodInfo.videoSize("""{"info":{"video":{"width":0,"height":0}}}"""))
        assertNull(XtreamVodInfo.videoSize("[]"))
        assertNull(XtreamVodInfo.videoSize("not json"))
    }

    // --- The empty-reply memory ---

    private class FakeDao : VideoResolutionDao {
        val rows = MutableStateFlow<Map<String, VideoResolutionEntity>>(emptyMap())
        override suspend fun get(sourceId: Long, contentType: String, streamId: String) = rows.value["$sourceId:$contentType:$streamId"]
        override fun observeAll(): Flow<List<VideoResolutionEntity>> = MutableStateFlow(emptyList())
        override suspend fun upsert(row: VideoResolutionEntity) {
            rows.value = rows.value + ("${row.sourceId}:${row.contentType}:${row.streamId}" to row)
        }
        override suspend fun deleteBySource(sourceId: Long) {
            rows.value = rows.value.filterValues { it.sourceId != sourceId }
        }
    }

    private fun xtream() = SourceEntity(id = 1, name = "X", type = SourceType.XTREAM, url = "https://p.test", username = "u", password = "p")

    @Test
    fun anEmptyReplyIsStoredAndNeverAskedAgainEvenAfterARestart() = runTest {
        val dao = FakeDao()
        var calls = 0
        fun enricher() = MonoDetailsEnricher(
            complete = { null },
            resolutions = VideoResolutionStore(dao, backgroundScope),
            sources = { xtream() },
            vodInfoSize = { _, _ -> calls++; null },
        )
        val first = enricher()
        first.fetchMovieSize(1L, "42")
        first.fetchMovieSize(1L, "42")
        assertEquals(1, calls)
        assertEquals(VOD_INFO_EMPTY, dao.rows.value["1:MOVIE:42"]?.origin)
        // A new run of the app: the stored empty answer still stops the request.
        enricher().fetchMovieSize(1L, "42")
        assertEquals(1, calls)
    }

    @Test
    fun aFailedCallIsTriedOncePerRunAndStoresNothing() = runTest {
        val dao = FakeDao()
        var calls = 0
        val enricher = MonoDetailsEnricher(
            complete = { null },
            resolutions = VideoResolutionStore(dao, backgroundScope),
            sources = { xtream() },
            vodInfoSize = { _, _ -> calls++; error("offline") },
        )
        enricher.fetchMovieSize(1L, "42")
        enricher.fetchMovieSize(1L, "42")
        assertEquals(1, calls)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun otherPlaylistTypesAndFilmsWithoutAStreamIdMakeNoRequest() = runTest {
        var calls = 0
        val enricher = MonoDetailsEnricher(
            complete = { null },
            resolutions = VideoResolutionStore(FakeDao(), backgroundScope),
            sources = { xtream().copy(type = SourceType.M3U) },
            vodInfoSize = { _, _ -> calls++; 1920 to 1080 },
        )
        enricher.fetchMovieSize(1L, "42")
        enricher.fetchMovieSize(1L, null)
        assertEquals(0, calls)
    }

    // --- Incomplete rows and old trailer keys: one refetch per title, whatever TMDB answers ---

    private fun row(trailerKey: String?, voteCount: Int?, updatedAt: Long = 1L) = MetadataCacheEntity(
        key = "movie:7:ar", tmdbId = 7, imdbId = null, type = "movie", title = "T", year = null, overview = null,
        posterPath = null, backdropPath = null, rating = null, genresJson = null, castJson = null,
        trailerKey = trailerKey, logoPath = null, updatedAt = updatedAt, voteCount = voteCount,
    )

    @Test
    fun detailsCompletionRunsOncePerTitle_andNeverForACompleteRow() = runTest {
        var calls = 0
        val enricher = MonoDetailsEnricher(
            complete = { calls++; null },
            resolutions = VideoResolutionStore(FakeDao(), backgroundScope),
            sources = { null },
            vodInfoSize = { _, _ -> null },
        )
        enricher.completeDetails(row(trailerKey = "a|en", voteCount = 12))
        enricher.completeDetails(row(trailerKey = null, voteCount = 0))
        assertEquals(0, calls)
        enricher.completeDetails(row(trailerKey = "a,b", voteCount = 12))
        enricher.completeDetails(row(trailerKey = "a,b", voteCount = null))
        enricher.completeDetails(row(trailerKey = "a|ar", voteCount = null))
        assertEquals(1, calls)
    }

    @Test
    fun newerRow_storedWinsUnlessTheMemoryCopyIsNewer() {
        val memory = row(trailerKey = null, voteCount = null, updatedAt = 10L)
        val stored = row(trailerKey = null, voteCount = 5, updatedAt = 20L)
        assertEquals(stored, newerMetadataRow(memory, stored))
        val tie = stored.copy(updatedAt = 10L)
        assertEquals(tie, newerMetadataRow(memory, tie))
        assertEquals(memory, newerMetadataRow(memory, stored.copy(updatedAt = 5L)))
        assertEquals(memory, newerMetadataRow(memory, null))
        assertEquals(stored, newerMetadataRow(null, stored))
    }
}
