package tv.own.owntv.core.launcher

import android.content.Context
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.customize.CategoryLockView
import tv.own.owntv.core.customize.CategoryUnlockSession
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences
import tv.own.owntv.core.metadata.nullProxy
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.SettingsRepository

/** Which episode of a show Continue watching offers: the target's id and its season and number always agree. */
class ContinuationEpisodeTest {
    private lateinit var dir: File
    private lateinit var context: Context

    private val show = SeriesEntity(id = 2, sourceId = 9, name = "Show")
    private val episodes = listOf(episode(11, 1, 1), episode(12, 1, 2), episode(21, 2, 1))

    @Before fun setUp() {
        dir = Files.createTempDirectory("continuation-test").toFile()
        context = TestContext(dir)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    @Test fun `an episode in progress is offered at its saved position`() = runTest {
        val item = offered(progress(12, watched = 0.5)).single()
        assertTarget(item, id = 12, season = 1, episode = 2)
        assertEquals(HOUR / 2, item.positionMs)
        assertEquals(LauncherWatchNextType.CONTINUE, item.watchNextType)
    }

    @Test fun `after a finished episode the next one is offered from its start`() = runTest {
        val item = offered(progress(11, watched = 1.0)).single()
        assertTarget(item, id = 12, season = 1, episode = 2)
        assertEquals(0L, item.positionMs)
        assertEquals(LauncherWatchNextType.NEXT, item.watchNextType)
    }

    @Test fun `after a season's last episode the next season starts`() = runTest {
        assertTarget(offered(progress(12, watched = 1.0)).single(), id = 21, season = 2, episode = 1)
    }

    @Test fun `a show whose last episode is finished is not offered`() = runTest {
        assertTrue(offered(progress(21, watched = 1.0)).isEmpty())
    }

    @Test fun `the episode watched last decides`() = runTest {
        val item = offered(progress(21, watched = 0.5, at = 1), progress(11, watched = 0.5, at = 2)).single()
        assertTarget(item, id = 11, season = 1, episode = 1)
    }

    private fun assertTarget(item: LauncherContinuationItem, id: Long, season: Int, episode: Int) {
        assertEquals(id, item.targetItemId)
        assertEquals(season to episode, item.seasonNumber to item.episodeNumber)
        assertEquals("$id", item.playbackUri.getQueryParameter("itemId"))
        assertEquals("${show.id}", item.playbackUri.getQueryParameter("seriesId"))
    }

    private suspend fun offered(vararg progress: PlaybackProgressEntity) = planner(progress.toList()).buildContinuationCandidates(PROFILE)

    private fun planner(progress: List<PlaybackProgressEntity>): LauncherRecommendationPlanner {
        val settings = SettingsRepository(context, LocaleStore(emptySharedPreferences(), null))
        val categories = nullProxy(CategoryDao::class.java)
        return LauncherRecommendationPlanner(
            sourceDao = dao(SourceDao::class.java) { method, _ ->
                if (method == "observeForProfile") flowOf(listOf(SourceEntity(id = 9, name = "Playlist", type = SourceType.M3U, url = "u"))) else null
            },
            movieDao = nullProxy(MovieDao::class.java),
            seriesDao = dao(SeriesDao::class.java) { method, id ->
                when (method) {
                    "getEpisodeById" -> episodes.firstOrNull { it.id == id }
                    "getSeriesById" -> show.takeIf { it.id == id }
                    "episodesBySeriesOnce" -> episodes
                    else -> null
                }
            },
            progressDao = dao(ProgressDao::class.java) { method, _ -> if (method == "getAllOnce") progress else null },
            categoryDao = categories,
            profileDao = dao(ProfileDao::class.java) { method, _ ->
                if (method == "getById") ProfileEntity(id = PROFILE, name = "P", avatarColor = 0) else null
            },
            customize = CustomizationStore(context, CategoryLockView(settings, CategoryUnlockSession(), categories)),
            settings = settings,
        )
    }

    private fun episode(id: Long, season: Int, number: Int) =
        EpisodeEntity(id = id, seriesId = 2, seasonNumber = season, episodeNumber = number, name = "E$number", streamUrl = "u")

    private fun progress(episodeId: Long, watched: Double, at: Long = 1) = PlaybackProgressEntity(
        profileId = PROFILE, mediaType = MediaType.EPISODE, itemId = episodeId,
        positionMs = (HOUR * watched).toLong(), durationMs = HOUR, updatedAt = at,
    )

    /** A DAO that answers by method name and first argument. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> dao(type: Class<T>, answer: (method: String, first: Any?) -> Any?): T =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args -> answer(method.name, args?.firstOrNull()) } as T

    private companion object {
        const val PROFILE = 1L
        const val HOUR = 3_600_000L
    }
}
