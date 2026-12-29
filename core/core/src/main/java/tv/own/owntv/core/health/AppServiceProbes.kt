package tv.own.owntv.core.health

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.download.DownloadManager
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TmdbBackoff
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.repository.SourceTestResult
import tv.own.owntv.core.repository.SourceTester
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.skip.TheIntroDbClient
import tv.own.owntv.core.subtitles.OpenSubtitlesAccountManager

/** [ServiceProbes] over the services the app really uses, for the profile in use. */
class AppServiceProbes(
    private val connectivity: ConnectivityObserver,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val sourceTester: SourceTester,
    private val guideStore: EpgSourceStore,
    private val metadata: MetadataProvider,
    private val tmdbBackoff: TmdbBackoff,
    private val http: HttpClient,
    private val subtitleAccounts: OpenSubtitlesAccountManager,
    private val introDb: TheIntroDbClient,
    private val downloads: DownloadManager,
) : ServiceProbes {

    override suspend fun online(): Boolean = connectivity.isOnlineNow()

    override suspend fun playlists(): List<SourceEntity> {
        val profile = settings.activeProfileIdNow()
        return if (profile < 0) emptyList() else sourceDao.observeForProfile(profile).first()
    }

    override suspend fun playlist(source: SourceEntity): SourceTestResult = sourceTester.test(source)

    override suspend fun guides(): List<EpgSource> = guideStore.getAll()

    override suspend fun filmInfo(): ServiceFinding {
        val config = settings.metadataConfig()
        if (!config.enabled) return ServiceFinding.NO_FILM_INFO
        val answered = metadata.trendingPage(MetadataType.MOVIE, 1) != null
        return when {
            // The built-in key may answer in place of a refused own one, but the user should still know.
            tmdbBackoff.isRejected(config.tmdbApiKey.trim()) -> ServiceFinding.TMDB_KEY_REFUSED
            answered -> ServiceFinding.WORKS
            else -> ServiceFinding.SERVICE_SILENT
        }
    }

    /** Any answer will do: this only asks whether the network lets the trailers' site through. */
    override suspend fun trailers(): ServiceFinding = try {
        http.get(TRAILER_SITE) { }
        ServiceFinding.WORKS
    } catch (e: HttpClient.HttpStatusException) {
        if (e.code < 500) ServiceFinding.WORKS else ServiceFinding.SERVICE_SILENT
    }

    override suspend fun subtitles(): ServiceFinding {
        val profile = settings.activeProfileIdNow()
        if (profile < 0 || subtitleAccounts.session(profile) == null) return ServiceFinding.NO_SUBTITLE_ACCOUNT
        return if (subtitleAccounts.refreshUserInfo(profile) == null) ServiceFinding.SIGNED_OUT else ServiceFinding.WORKS
    }

    /** Asks for the account and not for a title, so the check spends none of the day's lookups; without a key the service answers "no". */
    override suspend fun skips(): ServiceFinding =
        if (introDb.checkKey(settings.theIntroDbApiKeyInUse()) == TheIntroDbClient.KeyCheck.Unreachable) ServiceFinding.SERVICE_SILENT
        else ServiceFinding.WORKS

    override suspend fun freeBytes(): Long = downloads.storageInfo().freeBytes

    private companion object {
        const val TRAILER_SITE = "https://www.youtube.com/generate_204"
    }
}
