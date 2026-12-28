package tv.own.owntv.features.home.foryou

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.core.context.stopKoin
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.TrendingItemEntity
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.home.mono.VideoResolutionDao
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin
import tv.own.owntv.core.home.mono.VideoResolutionStore
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.launcher.LauncherWatchNextType
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.vod.mono.MetadataLanguage
import tv.own.owntv.ui.components.mono.HeroContent

/** Every kind of title on For you shows the quality its hub shows, and none when none is known. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ForYouQualityBadgeTest {
    @get:Rule val rule = createComposeRule()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @After fun stop() {
        stopKoin() // else the next test would read this one's store
        scope.cancel()
    }

    private val film = MovieEntity(id = 1, sourceId = 1, remoteId = "10", name = "Harbour Lights", streamUrl = "", qualityRank = 4)
    private val show = SeriesEntity(id = 2, sourceId = 1, remoteId = "20", name = "Harbour Nights", qualityRank = 3)
    private val episode = EpisodeEntity(id = 3, seriesId = 2, seasonNumber = 1, episodeNumber = 1, name = "One", streamUrl = "", remoteId = "30")

    private fun badges(sizes: List<VideoResolutionEntity> = emptyList(), content: @Composable () -> HeroContent): List<String> {
        val store = VideoResolutionStore(Sizes(sizes), scope)
        val app = RuntimeEnvironment.getApplication()
        val language = MetadataLanguage(SettingsRepository(app, LocaleStore.from(app)), scope)
        var shown: HeroContent? = null
        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { store }; single { language } }) }) { shown = content() }
        }
        rule.waitForIdle()
        return shown!!.badges.map { it.text }
    }

    private fun size(type: String, streamId: String, width: Int, height: Int) =
        VideoResolutionEntity(1, type, streamId, width, height, VideoResolutionOrigin.PLAYBACK, 1)

    private fun slide(item: TrendingHomeItem): @Composable () -> HeroContent =
        { slideHeroContent(HeroSlide.Trending(item), emptyMap(), emptyMap(), emptyMap()) }

    private fun snapshot(type: MediaType) = TrendingItemEntity(
        sourceId = 1, position = 0, tmdbId = 1, mediaType = type, trendingRank = 0, providerItemId = 1, providerRemoteId = null,
        providerStableKey = "k", providerRawName = "Harbour", canonicalTitle = "Harbour", providerLanguage = null,
        advertisedQuality = null, advertisedCapabilities = null, localizedTitle = "Harbour", originalTitle = null, year = 2024,
        rating = null, overview = null, posterPath = null, backdropPath = null, trailerKey = null, generationId = "g", refreshedAt = 1,
    )

    private fun watching(kind: LauncherContinuationKind, watched: WatchedTitle): @Composable () -> HeroContent {
        val item = LauncherContinuationItem(
            kind = kind, sourceItemId = 1, targetItemId = 1, stableKey = "w", title = "Harbour", playbackUri = Uri.EMPTY,
            lastEngagementAt = 0, durationMs = 100, positionMs = 10, watchNextType = LauncherWatchNextType.CONTINUE,
        )
        val panel = PanelMetadata(watched = watched, metadataResolved = true)
        return { continueHeroContent(item, emptyMap(), mapOf(continueMetaKey(item.stableKey) to panel)) }
    }

    @Test fun `a trending film`() =
        assertEquals(listOf("4K"), badges(content = slide(TrendingHomeItem.Movie(snapshot(MediaType.MOVIE), film))))

    @Test fun `a trending series`() =
        assertEquals(listOf("FHD"), badges(content = slide(TrendingHomeItem.Series(snapshot(MediaType.SERIES), show))))

    @Test fun `a trending series whose name has no quality`() =
        assertEquals(emptyList<String>(), badges(content = slide(TrendingHomeItem.Series(snapshot(MediaType.SERIES), show.copy(qualityRank = 0)))))

    @Test fun `a new film in the hero`() =
        assertEquals(listOf("4K"), badges { slideHeroContent(HeroSlide.FallbackMovie(film), emptyMap(), emptyMap(), emptyMap()) })

    @Test fun `a film's real size goes before its name`() = assertEquals(
        listOf("HD"),
        badges(listOf(size("MOVIE", "10", 1280, 720))) { movieHeroContent(film, emptyMap(), emptyMap()) },
    )

    @Test fun `a new series`() = assertEquals(listOf("FHD"), badges { seriesHeroContent(show, emptyMap(), emptyMap()) })

    @Test fun `a film being watched`() =
        assertEquals(listOf("4K"), badges(content = watching(LauncherContinuationKind.MOVIE, WatchedTitle.Movie(film))))

    @Test fun `an episode being watched shows its own size`() = assertEquals(
        listOf("4K"),
        badges(listOf(size("EPISODE", "30", 3840, 2160)), watching(LauncherContinuationKind.EPISODE, WatchedTitle.Episode(show, episode))),
    )

    private class Sizes(rows: List<VideoResolutionEntity>) : VideoResolutionDao {
        private val all = MutableStateFlow(rows)
        override suspend fun get(sourceId: Long, contentType: String, streamId: String) = null
        override fun observeAll() = all
        override suspend fun upsert(row: VideoResolutionEntity) = Unit
        override suspend fun deleteBySource(sourceId: Long) = Unit
    }
}
