package tv.own.owntv.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin

/**
 * v62 -> v63 adds `video_resolution` and touches nothing else: playlists, My List, history, resume points
 * and the TMDB cache all survive. Runs in this test APK's own sandbox (its own database file), never on
 * the app's data.
 */
@RunWith(AndroidJUnit4::class)
class Migration62To63Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrate62To63_addsVideoResolutionAndPreservesData() {
        context.deleteDatabase(DB_NAME)
        val oldDb = context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)
        try {
            createSchema(oldDb, "tv.own.owntv.core.database.OwnTVDatabase/62.json")
            oldDb.execSQL("INSERT INTO profiles (id, name, avatarColor, avatarId, isKids, createdAt) VALUES (1, 'Me', 0, 0, 0, 1)")
            oldDb.execSQL(
                "INSERT INTO sources (id, name, type, url, syncLive, syncMovies, syncSeries, hlsSupported, preferHls, " +
                    "livePrerollSecs, liveLatencyCustomSecs, maxConnections, maxConnectionsProbedAt, createdAt) " +
                    "VALUES (3, 'P', 'XTREAM', 'https://p.test', 1, 1, 1, 0, 0, 0, 0, 0, 0, 2)",
            )
            oldDb.execSQL("INSERT INTO favorites (profileId, mediaType, itemId, addedAt) VALUES (1, 'MOVIE', 20, 5)")
            oldDb.execSQL("INSERT INTO watch_history (profileId, mediaType, itemId, watchedAt) VALUES (1, 'MOVIE', 20, 6)")
            oldDb.execSQL(
                "INSERT INTO playback_progress (profileId, mediaType, itemId, positionMs, durationMs, updatedAt) " +
                    "VALUES (1, 'MOVIE', 20, 4000, 9000, 7)",
            )
            oldDb.execSQL(
                "INSERT INTO metadata_cache (`key`, tmdbId, type, title, trailerKey, updatedAt) VALUES ('movie:1', 1, 'movie', 'Dune', 'a,b', 8)",
            )
            oldDb.version = 62
        } finally {
            oldDb.close()
        }

        val db = Room.databaseBuilder(context, OwnTVDatabase::class.java, DB_NAME)
            .addMigrations(*OwnTVDatabase.ALL_MIGRATIONS)
            .setDriver(BundledSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking { db.useWriterConnection { } }
            BundledSQLiteDriver().open(context.getDatabasePath(DB_NAME).absolutePath).use { sqlite ->
                assertEquals(64L, sqlite.scalar("PRAGMA user_version"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'video_resolution'"))
                assertEquals(0L, sqlite.scalar("SELECT COUNT(*) FROM video_resolution"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM profiles WHERE id = 1"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM sources WHERE id = 3"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM favorites WHERE itemId = 20 AND addedAt = 5"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM watch_history WHERE itemId = 20 AND watchedAt = 6"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM playback_progress WHERE itemId = 20 AND positionMs = 4000"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM metadata_cache WHERE `key` = 'movie:1' AND trailerKey = 'a,b'"))
            }
            runBlocking {
                val dao = db.videoResolutionDao()
                dao.upsert(VideoResolutionEntity(3L, "MOVIE", "42", 1920, 800, VideoResolutionOrigin.PLAYBACK, 9L))
                assertEquals(1920, dao.get(3L, "MOVIE", "42")?.width)
                dao.deleteBySource(3L)
                assertNull(dao.get(3L, "MOVIE", "42"))
            }
        } finally {
            db.close()
        }
    }

    private fun createSchema(db: SQLiteDatabase, assetPath: String) {
        val json = JSONObject(testContext.assets.open(assetPath).bufferedReader().use { it.readText() })
        val database = json.getJSONObject("database")
        val entities = database.getJSONArray("entities")
        for (entityIndex in 0 until entities.length()) {
            val entity = entities.getJSONObject(entityIndex)
            val tableName = entity.getString("tableName")
            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
            val indices = entity.optJSONArray("indices")
            if (indices != null) {
                for (index in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(index).getString("createSql").replace("\${TABLE_NAME}", tableName))
                }
            }
            val triggers = entity.optJSONArray("contentSyncTriggers")
            if (triggers != null) {
                for (index in 0 until triggers.length()) db.execSQL(triggers.getString(index))
            }
        }
        val setupQueries = database.getJSONArray("setupQueries")
        for (index in 0 until setupQueries.length()) db.execSQL(setupQueries.getString(index))
    }

    private fun SQLiteConnection.scalar(sql: String): Long = prepare(sql).use {
        assertTrue(sql, it.step())
        it.getLong(0)
    }

    private companion object {
        const val DB_NAME = "owntv-migration-62-to-63-test.db"
    }
}
