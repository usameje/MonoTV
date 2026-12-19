package tv.own.owntv.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Adds indexed, mode-resolved ratings to the Movies and Series catalogues. */
val MIGRATION_60_61 = object : Migration(60, 61) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `movies` ADD COLUMN `effective_rating_x10` INTEGER")
        connection.execSQL("ALTER TABLE `movies` ADD COLUMN `rating_source` TEXT NOT NULL DEFAULT 'NONE'")
        connection.execSQL("ALTER TABLE `series` ADD COLUMN `effective_rating_x10` INTEGER")
        connection.execSQL("ALTER TABLE `series` ADD COLUMN `rating_source` TEXT NOT NULL DEFAULT 'NONE'")
        OwnTVDatabase.healSchema(connection)
    }
}
