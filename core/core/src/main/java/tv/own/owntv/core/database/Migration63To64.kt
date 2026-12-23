package tv.own.owntv.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v63 → v64: the per-playlist "Use the provider's guide" switch — `sources.useProviderGuide`, on for
 * every stored playlist, which is how the guide worked before it. Additive only.
 */
val MIGRATION_63_64 = object : Migration(63, 64) {
    override fun migrate(connection: SQLiteConnection) {
        if (!OwnTVDatabase.hasColumn(connection, "sources", "useProviderGuide")) {
            connection.execSQL("ALTER TABLE `sources` ADD COLUMN `useProviderGuide` INTEGER NOT NULL DEFAULT 1")
        }
        OwnTVDatabase.healSchema(connection)
    }
}
