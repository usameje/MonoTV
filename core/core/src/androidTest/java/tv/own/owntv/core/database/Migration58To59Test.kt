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
import tv.own.owntv.core.catalog.CatalogNormRebuilder
import tv.own.owntv.core.catalog.NormRebuildOutcome
import tv.own.owntv.core.catalog.ProviderCatalogMetadataParser
import tv.own.owntv.core.model.SourceType

/**
 * v59: the normalization columns on movies/series and metadata_match.source. Builds a populated v58
 * database (a movie and a series with a favourite, a history entry and a resume position each), opens it
 * through the real migration chain, and checks that nothing a user owns changed and that every row comes
 * through "not yet stamped". Then runs the background rebuild on it: rows get the current version, the
 * search index still finds them, and the FTS update triggers are back in place afterwards.
 */
@RunWith(AndroidJUnit4::class)
class Migration58To59Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrate58To59_keepsUserData_andRebuildStampsRows() {
        context.deleteDatabase(DB_NAME)
        val db58 = context.openOrCreateDatabase(DB_NAME, Context.MODE_PRIVATE, null)
        try {
            createSchema(db58, "tv.own.owntv.core.database.OwnTVDatabase/58.json")
            db58.execSQL("INSERT INTO profiles (id, name, avatarColor, avatarId, isKids, createdAt) VALUES (1, 'Me', 0, 0, 0, 1)")
            db58.execSQL(
                "INSERT INTO sources (id, name, type, url, syncLive, syncMovies, syncSeries, hlsSupported, preferHls, " +
                    "livePrerollSecs, liveLatencyCustomSecs, maxConnections, maxConnectionsProbedAt, createdAt) " +
                    "VALUES (10, 'Playlist', '${SourceType.M3U.name}', 'https://example.test/list.m3u', 1, 1, 1, 0, 0, -1, -1, 0, 0, 2)",
            )
            db58.execSQL(
                "INSERT INTO movies (id, sourceId, name, streamUrl, remoteId, sortOrder, contentHash, nameKey) " +
                    "VALUES (20, 10, 'EN| Dune: Part Two (2024) [4K]', 'https://example.test/m.mp4', 'm-20', 0, 77, 'en| dune: part two (2024) [4k]')",
            )
            db58.execSQL("INSERT INTO movies_fts(docid, name) VALUES (20, 'EN| Dune: Part Two (2024) [4K]')")
            db58.execSQL(
                "INSERT INTO series (id, sourceId, name, remoteId, sortOrder, contentHash, nameKey) " +
                    "VALUES (30, 10, 'Breaking Bad S05', 's-30', 0, 88, 'breaking bad s05')",
            )
            db58.execSQL("INSERT INTO series_fts(docid, name) VALUES (30, 'Breaking Bad S05')")
            for ((type, item) in listOf("MOVIE" to 20, "SERIES" to 30)) {
                db58.execSQL("INSERT INTO favorites (profileId, mediaType, itemId, addedAt) VALUES (1, '$type', $item, 5)")
                db58.execSQL("INSERT INTO watch_history (profileId, mediaType, itemId, watchedAt) VALUES (1, '$type', $item, 6)")
                db58.execSQL("INSERT INTO playback_progress (profileId, mediaType, itemId, positionMs, durationMs, updatedAt) VALUES (1, '$type', $item, 4000, 9000, 7)")
            }
            db58.execSQL("INSERT INTO metadata_match (localKey, type, tmdbId, confidence, updatedAt) VALUES ('movie:20:x', 'movie', 693134, 0.9, 3)")
            db58.version = 58
        } finally {
            db58.close()
        }

        val db = Room.databaseBuilder(context, OwnTVDatabase::class.java, DB_NAME)
            .addMigrations(*OwnTVDatabase.ALL_MIGRATIONS)
            .setDriver(BundledSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        try {
            // Room migrates lazily and validates the whole schema against 59.json when it opens.
            runBlocking { db.useWriterConnection { } }
            BundledSQLiteDriver().open(context.getDatabasePath(DB_NAME).absolutePath).use { sqlite ->
                for (table in listOf("movies", "series")) {
                    assertEquals("$table untouched", 1L, sqlite.count("SELECT COUNT(*) FROM $table WHERE normVersion = 0 AND matchKey IS NULL AND groupId IS NULL AND providerTmdbId IS NULL"))
                }
                assertEquals(77L, sqlite.count("SELECT contentHash FROM movies WHERE id = 20"))
                assertEquals(1L, sqlite.count("SELECT COUNT(*) FROM metadata_match WHERE tmdbId = 693134 AND source IS NULL"))
                assertEquals(2L, sqlite.count("SELECT COUNT(*) FROM favorites WHERE profileId = 1 AND itemId IN (20, 30) AND addedAt = 5"))
                assertEquals(2L, sqlite.count("SELECT COUNT(*) FROM watch_history WHERE profileId = 1 AND itemId IN (20, 30) AND watchedAt = 6"))
                assertEquals(2L, sqlite.count("SELECT COUNT(*) FROM playback_progress WHERE profileId = 1 AND itemId IN (20, 30) AND positionMs = 4000 AND durationMs = 9000"))
            }

            val outcome = runBlocking { CatalogNormRebuilder(CatalogNormStore(db), pauseMs = 0).run { false } }
            assertTrue(outcome is NormRebuildOutcome.Complete)
            assertEquals(2, (outcome as NormRebuildOutcome.Complete).rowsChanged)

            val version = ProviderCatalogMetadataParser.NORM_VERSION.toLong()
            BundledSQLiteDriver().open(context.getDatabasePath(DB_NAME).absolutePath).use { sqlite ->
                assertEquals(version, sqlite.count("SELECT normVersion FROM movies WHERE id = 20 AND canonicalTitle = 'Dune: Part Two' AND parsedYear = 2024 AND qualityRank = 4"))
                assertEquals(version, sqlite.count("SELECT normVersion FROM series WHERE id = 30 AND titleSignature != ''"))
                assertEquals("name and raw columns untouched", 77L, sqlite.count("SELECT contentHash FROM movies WHERE id = 20"))
                assertEquals(1L, sqlite.count("SELECT COUNT(*) FROM movies WHERE id IN (SELECT rowid FROM movies_fts WHERE movies_fts MATCH 'dune*')"))
                assertEquals(1L, sqlite.count("SELECT COUNT(*) FROM series WHERE id IN (SELECT rowid FROM series_fts WHERE series_fts MATCH 'breaking*')"))
                assertEquals(4L, sqlite.count("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'room_fts_content_sync_movies_fts_%'"))
                assertEquals(4L, sqlite.count("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'room_fts_content_sync_series_fts_%'"))
            }
            // A second run finds nothing below the version.
            val again = runBlocking { CatalogNormRebuilder(CatalogNormStore(db), pauseMs = 0).run { false } }
            assertEquals(NormRebuildOutcome.Complete(0, 0), again)
        } finally {
            db.close()
        }
    }

    private fun SQLiteConnection.count(sql: String): Long = prepare(sql).use {
        assertTrue(sql, it.step())
        it.getLong(0)
    }

    /** Builds a database at an exported schema version, FTS content-sync triggers included. */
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
        for (index in 0 until setupQueries.length()) {
            db.execSQL(setupQueries.getString(index))
        }
    }

    private companion object {
        const val DB_NAME = "owntv-migration-59-test.db"
    }
}
