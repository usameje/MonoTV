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
import tv.own.owntv.core.model.SourceType

@RunWith(AndroidJUnit4::class)
class Migration59To60Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrate59To60_addsRatingTablesAndPreservesUserData() {
        context.deleteDatabase(DB_NAME)
        val oldDb = context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)
        try {
            createSchema(oldDb, "tv.own.owntv.core.database.OwnTVDatabase/59.json")
            oldDb.execSQL("INSERT INTO profiles (id, name, avatarColor, avatarId, isKids, createdAt) VALUES (1, 'Me', 0, 0, 0, 1)")
            oldDb.execSQL(
                "INSERT INTO sources (id, name, type, url, syncLive, syncMovies, syncSeries, hlsSupported, preferHls, " +
                    "livePrerollSecs, liveLatencyCustomSecs, maxConnections, maxConnectionsProbedAt, createdAt, " +
                    "catchupTimezone, catchupOffsetMin, vodEnginePreference, liveTuneTimeoutSecs, httpReferer) " +
                    "VALUES (10, 'Playlist', '${SourceType.M3U.name}', 'https://example.test/list.m3u', 1, 1, 1, 0, 0, -1, -1, 0, 0, 2, " +
                    "'America/Los_Angeles', -480, 'EXO', 15, 'https://example.test/')",
            )
            oldDb.execSQL(
                "INSERT INTO movies (id, sourceId, name, streamUrl, remoteId, sortOrder, contentHash, nameKey) " +
                    "VALUES (20, 10, 'Dune: Part Two', 'https://example.test/movie.mp4', 'm-20', 0, 77, 'dune: part two')",
            )
            oldDb.execSQL("INSERT INTO favorites (profileId, mediaType, itemId, addedAt) VALUES (1, 'MOVIE', 20, 5)")
            oldDb.execSQL("INSERT INTO watch_history (profileId, mediaType, itemId, watchedAt) VALUES (1, 'MOVIE', 20, 6)")
            oldDb.execSQL(
                "INSERT INTO playback_progress (profileId, mediaType, itemId, positionMs, durationMs, updatedAt) " +
                    "VALUES (1, 'MOVIE', 20, 4000, 9000, 7)",
            )
            oldDb.version = 59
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
                for (table in listOf("media_external_ids", "imdb_ratings", "imdb_ratings_staging")) {
                    assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'"))
                }
                for (index in listOf("index_media_external_ids_sourceId", "index_media_external_ids_tmdbId", "index_media_external_ids_imdbId")) {
                    assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = '$index'"))
                }
                for (table in listOf("movies", "series")) {
                    assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM pragma_table_info('$table') WHERE name = 'effective_rating_x10'"))
                    assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM pragma_table_info('$table') WHERE name = 'rating_source'"))
                }
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM profiles WHERE id = 1"))
                assertEquals(
                    1L,
                    sqlite.scalar(
                        "SELECT COUNT(*) FROM sources WHERE id = 10 AND catchupTimezone = 'America/Los_Angeles' " +
                            "AND catchupOffsetMin = -480 AND vodEnginePreference = 'EXO' " +
                            "AND liveTuneTimeoutSecs = 15 AND httpReferer = 'https://example.test/'",
                    ),
                )
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM movies WHERE id = 20 AND contentHash = 77"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM favorites WHERE itemId = 20 AND addedAt = 5"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM watch_history WHERE itemId = 20 AND watchedAt = 6"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM playback_progress WHERE itemId = 20 AND positionMs = 4000 AND durationMs = 9000"))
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
        const val DB_NAME = "owntv-migration-59-to-61-test.db"
    }
}
