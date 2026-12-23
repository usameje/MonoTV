package tv.own.owntv.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.di.coreModule
import tv.own.owntv.core.di.dataModule
import tv.own.owntv.core.di.databaseModule
import tv.own.owntv.core.download.DownloadEngine
import tv.own.owntv.core.files.FilePlaceKind
import tv.own.owntv.core.live.ConnectionLimits
import tv.own.owntv.core.jellyfin.JellyfinProgressWorker
import tv.own.owntv.core.metadata.MetadataOverrideStore
import tv.own.owntv.core.model.DownloadReason
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.EpisodeLoad
import tv.own.owntv.core.repository.SeriesRepository
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.SyncResult
import tv.own.owntv.core.sync.work.KoinWorkerFactory
import java.io.File
import java.net.ServerSocket
import java.net.SocketTimeoutException

/** What an update from a version that still had Jellyfin leaves behind, run through the real app graph. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RetiredPlaylistTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private lateinit var koin: Koin
    private lateinit var db: OwnTVDatabase

    @Before fun start() {
        // The bundled SQLite has no library for the PC, so the test uses the platform's.
        val memory = Room.inMemoryDatabaseBuilder(app, OwnTVDatabase::class.java).allowMainThreadQueries().build()
        koin = startKoin {
            androidContext(app)
            modules(coreModule(), databaseModule, dataModule, module { single { memory } })
        }.koin
        db = koin.get()
    }

    @After fun stop() {
        db.close()
        stopKoin()
    }

    @Test fun aLeftoverPlaylistIsReadAndNeverContacted() = runBlocking {
        ServerSocket(0).use { server ->
            server.soTimeout = 300
            val id = db.sourceDao().insert(
                SourceEntity(name = "Old", type = SourceType.JELLYFIN, url = "http://127.0.0.1:${server.localPort}"),
            )
            val stored = db.sourceDao().getById(id)!!
            assertEquals(SourceType.JELLYFIN, stored.type)
            val result = withTimeout(20_000) { koin.get<SourceRepository>().sync(stored) {} }
            assertTrue(result is SyncResult.Success)
            assertEquals(stored, db.sourceDao().getById(id))
            assertFalse(koin.get<ConnectionLimits>().needsMeasuring(stored))

            db.seriesDao().insertSeries(listOf(SeriesEntity(id = 1, sourceId = id, name = "Show"), SeriesEntity(id = 2, sourceId = id, name = "Bare")))
            db.seriesDao().upsertEpisodes(
                listOf(EpisodeEntity(seriesId = 1, seasonNumber = 1, episodeNumber = 1, name = "One", streamUrl = "jellyfin://e1")),
            )
            val shows = koin.get<SeriesRepository>()
            assertEquals(EpisodeLoad.Ready, shows.loadEpisodes(db.seriesDao().getSeriesById(1)!!))
            assertEquals(EpisodeLoad.Empty, shows.loadEpisodes(db.seriesDao().getSeriesById(2)!!))
            assertTrue(runCatching { server.accept() }.exceptionOrNull() is SocketTimeoutException)
        }
    }

    @Test fun aQueuedDownloadOfALeftoverTitleFailsQuietly() = runBlocking {
        val profile = db.profileDao().insert(ProfileEntity(name = "Me", avatarColor = 0))
        val id = db.downloadDao().upsert(
            DownloadEntity(
                profileId = profile, mediaType = MediaType.MOVIE, itemId = 1, title = "Film",
                streamUrl = "jellyfin://abc", filePath = File(app.filesDir, "film.mp4").path,
            ),
        )
        val network = app.getSystemService(ConnectivityManager::class.java)
        shadowOf(network).setNetworkCapabilities(
            network.activeNetwork,
            ShadowNetworkCapabilities.newInstance().also {
                shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            },
        )
        withTimeout(20_000) { koin.get<DownloadEngine>().drainQueue {} }
        val row = db.downloadDao().getById(id)!!
        assertEquals(DownloadStatus.FAILED, row.status)
        assertEquals(DownloadReason.NOT_FOUND, row.reason)
    }

    @Test fun aReportQueuedByTheOldVersionEndsQuietly() = runBlocking {
        val config = Configuration.Builder().setWorkerFactory(KoinWorkerFactory()).build()
        runCatching { WorkManager.initialize(app, config) }
        val work = WorkManager.getInstance(app)
        val request = OneTimeWorkRequest.Builder(JellyfinProgressWorker::class.java).build()
        work.enqueue(request)
        fun state() = work.getWorkInfoById(request.id).get()?.state
        val end = withTimeout(20_000) {
            while (state()?.isFinished != true) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
            state()
        }
        assertEquals(WorkInfo.State.SUCCEEDED, end)
        assertFalse(JellyfinProgressWorker.ran)
    }

    @Test fun anOldBackupRestoresEverythingElse() = runBlocking {
        // This device's own playlist has the number the Jellyfin one has in the file.
        val profile = db.profileDao().insert(ProfileEntity(id = 1, name = "Me", avatarColor = 0))
        val mine = db.sourceDao().insert(SourceEntity(id = 1, name = "Mine", type = SourceType.M3U, url = "http://list.test/a"))
        db.channelDao().insertAll(
            listOf(ChannelEntity(id = 11, sourceId = mine, name = "News", streamUrl = "http://list.test/1", remoteId = "c1")),
        )
        db.movieDao().insertAll(
            listOf(MovieEntity(id = 12, sourceId = mine, name = "Film", streamUrl = "http://list.test/2", remoteId = "m1")),
        )

        val file = File(app.cacheDir, "old.json").apply { writeText(oldBackup().toString()) }
        val summary = koin.get<BackupManager>().import(file).getOrThrow()

        assertEquals(1, summary.skippedSources)
        assertEquals(listOf(SourceType.M3U), db.sourceDao().getAllOnce().map { it.type })
        assertTrue(db.favoriteDao().exists(profile, MediaType.LIVE, 11))
        assertFalse(db.favoriteDao().exists(profile, MediaType.MOVIE, 12))
        val names = JSONObject(koin.get<MetadataOverrideStore>().exportJson())
        assertTrue(names.has("movie:$mine:x"))
        assertFalse(names.has("movie:$mine:m1"))
        val places = koin.get<SettingsRepository>().exportFilePlaces().getJSONObject("$profile").getJSONArray("places")
        assertEquals(1, places.length())
        assertEquals("/sdcard/Movies", places.getJSONObject(0).getString("l"))
    }

    private fun oldBackup() = JSONObject()
        .put("version", 31)
        .put("sections", JSONArray(BackupManager.Section.entries.map { it.name }))
        .put("profiles", JSONArray().put(JSONObject().put("id", 1).put("name", "Me").put("avatarColor", 0)))
        .put(
            "sources",
            JSONArray()
                .put(JSONObject().put("id", 1).put("name", "Server").put("type", "JELLYFIN").put("url", "http://jf.test"))
                .put(JSONObject().put("id", 7).put("name", "Mine").put("type", "M3U").put("url", "http://list.test/a")),
        )
        .put(
            "links",
            JSONArray().put(JSONObject().put("profileId", 1).put("sourceId", 1))
                .put(JSONObject().put("profileId", 1).put("sourceId", 7)),
        )
        .put("defaultSourceId", 1)
        .put(
            "userData",
            JSONArray()
                .put(favorite("MOVIE", source = 1, remoteId = "m1", name = "Film"))
                .put(favorite("LIVE", source = 7, remoteId = "c1", name = "News")),
        )
        .put(
            "tmdbOverrides",
            JSONObject().put("movie:1:m1", JSONObject().put("t", "Wrong"))
                .put("movie:7:x", JSONObject().put("t", "Right")).toString(),
        )
        .put("jellyfinActivity", JSONObject().put("progress", JSONArray().put(JSONObject().put("sourceId", 1))))
        .put("settings", JSONObject())
        .put(
            "filePlaces",
            JSONObject().put(
                "1",
                JSONObject().put(
                    "places",
                    JSONArray()
                        .put(JSONObject().put("k", "jellyfin").put("l", "music").put("n", "Music").put("s", "1"))
                        .put(JSONObject().put("k", FilePlaceKind.DEVICE.name.lowercase()).put("l", "/sdcard/Movies").put("n", "Movies")),
                ),
            ),
        )

    private fun favorite(type: String, source: Long, remoteId: String, name: String) = JSONObject()
        .put("kind", "fav").put("t", type).put("src", source).put("rid", remoteId).put("name", name)
        .put("p", 1).put("at", 1_000L)
}
