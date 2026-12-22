package tv.own.owntv.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Adds the `video_resolution` side table (real picture sizes). Additive only: no existing table is touched. */
val MIGRATION_62_63 = object : Migration(62, 63) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `video_resolution` (" +
                "`sourceId` INTEGER NOT NULL, `contentType` TEXT NOT NULL, `streamId` TEXT NOT NULL, " +
                "`width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `origin` TEXT NOT NULL, `measuredAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `contentType`, `streamId`), " +
                "FOREIGN KEY(`sourceId`) REFERENCES `sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        connection.execSQL("CREATE INDEX IF NOT EXISTS `index_video_resolution_sourceId` ON `video_resolution` (`sourceId`)")
        OwnTVDatabase.healSchema(connection)
    }
}
