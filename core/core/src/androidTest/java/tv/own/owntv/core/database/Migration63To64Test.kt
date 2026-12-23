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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v63 -> v64 adds `sources.useProviderGuide`, on for every stored playlist, and touches nothing else: profiles,
 * playlists, favourites, history, resume points and the measured qualities all survive. Runs in this test APK's
 * own sandbox (its own database file), never on the app's data.
 */
@RunWith(AndroidJUnit4::class)
class Migration63To64Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrate63To64_turnsTheGuideOnAndPreservesData() {
        context.deleteDatabase(DB_NAME)
        val oldDb = context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)
        try {
            createSchema(oldDb, "tv.own.owntv.core.database.OwnTVDatabase/63.json")
            oldDb.execSQL("INSERT INTO profiles (id, name, avatarColor, avatarId, isKids, createdAt) VALUES (1, 'Me', 0, 0, 0, 1)")
            oldDb.execSQL(
                "INSERT INTO sources (id, name, type, url, syncLive, syncMovies, syncSeries, hlsSupported, preferHls, " +
                    "livePrerollSecs, liveLatencyCustomSecs, maxConnections, maxConnectionsProbedAt, createdAt, ignoreConnectionLimit) " +
                    "VALUES (3, 'P', 'XTREAM', 'https://p.test', 1, 1, 1, 0, 0, 0, 0, 0, 0, 2, 1)",
            )
            oldDb.execSQL("INSERT INTO favorites (profileId, mediaType, itemId, addedAt) VALUES (1, 'MOVIE', 20, 5)")
            oldDb.execSQL("INSERT INTO watch_history (profileId, mediaType, itemId, watchedAt) VALUES (1, 'MOVIE', 20, 6)")
            oldDb.execSQL(
                "INSERT INTO playback_progress (profileId, mediaType, itemId, positionMs, durationMs, updatedAt) " +
                    "VALUES (1, 'MOVIE', 20, 4000, 9000, 7)",
            )
            oldDb.execSQL("INSERT INTO favorites (profileId, mediaType, itemId, addedAt) VALUES (1, 'LIVE', 30, 15)")
            oldDb.execSQL("INSERT INTO watch_history (profileId, mediaType, itemId, watchedAt) VALUES (1, 'LIVE', 30, 16)")
            oldDb.execSQL(
                "INSERT INTO video_resolution (sourceId, contentType, streamId, width, height, origin, measuredAt) " +
                    "VALUES (3, 'LIVE', '77', 3840, 2160, 'PLAYBACK', 9)",
            )
            oldDb.version = 63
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
                assertEquals(1L, sqlite.scalar("SELECT useProviderGuide FROM sources WHERE id = 3"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM profiles WHERE id = 1"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM sources WHERE id = 3 AND name = 'P' AND ignoreConnectionLimit = 1"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM favorites WHERE mediaType = 'LIVE' AND itemId = 30 AND addedAt = 15"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM watch_history WHERE mediaType = 'LIVE' AND itemId = 30 AND watchedAt = 16"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM favorites WHERE itemId = 20 AND addedAt = 5"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM watch_history WHERE itemId = 20 AND watchedAt = 6"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM playback_progress WHERE itemId = 20 AND positionMs = 4000"))
            }
            runBlocking {
                assertEquals(3840, db.videoResolutionDao().get(3L, "LIVE", "77")?.width)
                db.sourceDao().updateUseProviderGuide(3L, false)
                assertEquals(false, db.sourceDao().getById(3L)?.useProviderGuide)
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
        const val DB_NAME = "owntv-migration-63-to-64-test.db"
    }
}
