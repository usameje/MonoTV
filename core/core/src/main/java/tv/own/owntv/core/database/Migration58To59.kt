package tv.own.owntv.core.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * v58 → v59: the stored fields of the title-normalization plan (`docs/normalization-plan.md`, section 1)
 * on `movies` and `series`, and `metadata_match.source`.
 *
 * Additive only — `ALTER TABLE … ADD COLUMN` touches no row, so it is instant on any catalogue size, and
 * favourites, history and resume positions (which key on the provider's remote id, not on these columns)
 * are untouched. Every existing row comes through with `normVersion = 0`, which the background rebuild
 * reads as "derived fields not yet stamped with a rule version". No transaction is opened here — Room
 * already runs the chain inside one. Last hop, so it carries [OwnTVDatabase.healSchema] (standing rule).
 */
val MIGRATION_58_59 = object : Migration(58, 59) {
    override fun migrate(connection: SQLiteConnection) {
        for (table in listOf("movies", "series")) {
            addColumn(connection, table, "normVersion", "INTEGER NOT NULL DEFAULT 0")
            addColumn(connection, table, "matchKey", "TEXT")
            addColumn(connection, table, "audioKind", "TEXT")
            addColumn(connection, table, "subtitleLang", "TEXT")
            addColumn(connection, table, "providerTmdbId", "INTEGER")
            addColumn(connection, table, "providerOriginalTitle", "TEXT")
            addColumn(connection, table, "releaseDate", "TEXT")
            addColumn(connection, table, "groupId", "INTEGER")
        }
        addColumn(connection, "metadata_match", "source", "TEXT")
        OwnTVDatabase.healSchema(connection)
    }

    private fun addColumn(connection: SQLiteConnection, table: String, column: String, definition: String) {
        if (!OwnTVDatabase.hasColumn(connection, table, column)) {
            connection.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
        }
    }
}
