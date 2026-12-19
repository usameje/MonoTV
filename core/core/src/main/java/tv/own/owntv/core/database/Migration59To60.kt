package tv.own.owntv.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Adds IMDb ratings and per-source external IDs without touching existing user or content rows. */
val MIGRATION_59_60 = object : Migration(59, 60) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `media_external_ids` (" +
                "`sourceId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `streamId` TEXT NOT NULL, " +
                "`tmdbId` INTEGER, `imdbId` INTEGER, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `contentType`, `streamId`), " +
                "FOREIGN KEY(`sourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_media_external_ids_sourceId` ON `media_external_ids` (`sourceId`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_media_external_ids_tmdbId` ON `media_external_ids` (`tmdbId`)")
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_media_external_ids_imdbId` ON `media_external_ids` (`imdbId`)")
        createRatingsTable(connection, "imdb_ratings")
        createRatingsTable(connection, "imdb_ratings_staging")
        OwnTVDatabase.healSchema(connection)
    }

    private fun createRatingsTable(connection: SQLiteConnection, table: String) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `$table` (" +
                "`imdbId` INTEGER NOT NULL, `ratingX10` INTEGER NOT NULL, `votes` INTEGER NOT NULL, " +
                "PRIMARY KEY(`imdbId`))",
        )
    }
}
