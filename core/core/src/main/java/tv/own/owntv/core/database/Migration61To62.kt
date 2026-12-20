package tv.own.owntv.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Four nullable facts on the disposable TMDB cache. No user or catalogue table is touched. */
val MIGRATION_61_62 = object : Migration(61, 62) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `metadata_cache` ADD COLUMN `runtimeMin` INTEGER")
        connection.execSQL("ALTER TABLE `metadata_cache` ADD COLUMN `seasonCount` INTEGER")
        connection.execSQL("ALTER TABLE `metadata_cache` ADD COLUMN `certification` TEXT")
        connection.execSQL("ALTER TABLE `metadata_cache` ADD COLUMN `voteCount` INTEGER")
        OwnTVDatabase.healSchema(connection)
    }
}
