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

@RunWith(AndroidJUnit4::class)
class Migration61To62Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrate61To62_addsCacheFactsAndPreservesData() {
        context.deleteDatabase(DB_NAME)
        val oldDb = context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)
        try {
            createSchema(oldDb, "tv.own.owntv.core.database.OwnTVDatabase/61.json")
            oldDb.execSQL("INSERT INTO profiles (id, name, avatarColor, avatarId, isKids, createdAt) VALUES (1, 'Me', 0, 0, 0, 1)")
            oldDb.execSQL("INSERT INTO favorites (profileId, mediaType, itemId, addedAt) VALUES (1, 'MOVIE', 20, 5)")
            oldDb.execSQL(
                "INSERT INTO playback_progress (profileId, mediaType, itemId, positionMs, durationMs, updatedAt) " +
                    "VALUES (1, 'MOVIE', 20, 4000, 9000, 7)",
            )
            oldDb.execSQL(
                "INSERT INTO metadata_cache (`key`, tmdbId, type, title, updatedAt) VALUES ('movie:1', 1, 'movie', 'Dune', 8)",
            )
            oldDb.version = 61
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
                assertEquals(62L, sqlite.scalar("PRAGMA user_version"))
                for (column in listOf("runtimeMin", "seasonCount", "certification", "voteCount")) {
                    assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM pragma_table_info('metadata_cache') WHERE name = '$column'"))
                }
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM metadata_cache WHERE `key` = 'movie:1' AND voteCount IS NULL"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM profiles WHERE id = 1"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM favorites WHERE itemId = 20 AND addedAt = 5"))
                assertEquals(1L, sqlite.scalar("SELECT COUNT(*) FROM playback_progress WHERE itemId = 20 AND positionMs = 4000"))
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
        const val DB_NAME = "owntv-migration-61-to-62-test.db"
    }
}
