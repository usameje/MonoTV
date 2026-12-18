package tv.own.owntv.core.database

import androidx.room.PooledConnection
import androidx.room.execSQL
import androidx.room.immediateTransaction
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteStatement
import tv.own.owntv.core.catalog.NormRebuildStore
import tv.own.owntv.core.catalog.NormRow
import tv.own.owntv.core.catalog.NormTable
import tv.own.owntv.core.catalog.NormUpdate
import tv.own.owntv.core.metadata.ColonPrefixDetector

/**
 * The database side of [tv.own.owntv.core.catalog.CatalogNormRebuilder].
 *
 * The rebuild never changes `name`, the only column the FTS tables index, so inside its write
 * transaction the two UPDATE content-sync triggers of the table are dropped and recreated. Without that,
 * every row the rebuild touches would be deleted from and re-inserted into the search index for nothing.
 * The drop and the recreate are in the same transaction, so a crash or a rollback leaves the triggers as
 * they were.
 */
class CatalogNormStore(private val db: OwnTVDatabase) : NormRebuildStore {

    override suspend fun nextBatch(table: NormTable, afterId: Long, version: Int, limit: Int): List<NormRow> =
        db.useReaderConnection { connection ->
            connection.usePrepared(
                "SELECT id, sourceId, name, year, canonicalTitle, titleSignature, parsedYear, providerLanguage, " +
                    "qualityRank, advertisedCapabilities, matchKey, audioKind, subtitleLang FROM `${table.sqlName}` " +
                    "WHERE id > ? AND normVersion < ? ORDER BY id LIMIT ?",
            ) { s ->
                s.bindLong(1, afterId)
                s.bindLong(2, version.toLong())
                s.bindLong(3, limit.toLong())
                buildList {
                    while (s.step()) {
                        add(
                            NormRow(
                                id = s.getLong(0),
                                sourceId = s.getLong(1),
                                name = s.getText(2),
                                year = s.intOrNull(3),
                                canonicalTitle = s.getText(4),
                                titleSignature = s.getText(5),
                                parsedYear = s.intOrNull(6),
                                providerLanguage = if (s.isNull(7)) null else s.getText(7),
                                qualityRank = s.getLong(8).toInt(),
                                advertisedCapabilities = if (s.isNull(9)) null else s.getText(9),
                                matchKey = if (s.isNull(10)) null else s.getText(10),
                                audioKind = if (s.isNull(11)) null else s.getText(11),
                                subtitleLang = if (s.isNull(12)) null else s.getText(12),
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun write(table: NormTable, changed: List<NormUpdate>, unchangedIds: List<Long>, version: Int) {
        if (changed.isEmpty() && unchangedIds.isEmpty()) return
        val t = table.sqlName
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                val triggers = updateTriggers(this, t)
                triggers.forEach { execSQL("DROP TRIGGER IF EXISTS `${it.first}`") }
                if (changed.isNotEmpty()) {
                    usePrepared(
                        "UPDATE `$t` SET canonicalTitle = ?, titleSignature = ?, parsedYear = ?, " +
                            "providerLanguage = ?, qualityRank = ?, advertisedCapabilities = ?, matchKey = ?, " +
                            "audioKind = ?, subtitleLang = ?, normVersion = ? " +
                            "WHERE id = ?",
                    ) { s ->
                        for (u in changed) {
                            s.bindText(1, u.canonicalTitle)
                            s.bindText(2, u.titleSignature)
                            s.bindIntOrNull(3, u.parsedYear)
                            s.bindTextOrNull(4, u.providerLanguage)
                            s.bindLong(5, u.qualityRank.toLong())
                            s.bindTextOrNull(6, u.advertisedCapabilities)
                            s.bindTextOrNull(7, u.matchKey)
                            s.bindTextOrNull(8, u.audioKind)
                            s.bindTextOrNull(9, u.subtitleLang)
                            s.bindLong(10, version.toLong())
                            s.bindLong(11, u.id)
                            s.step()
                            s.reset()
                        }
                    }
                }
                if (unchangedIds.isNotEmpty()) {
                    usePrepared("UPDATE `$t` SET normVersion = ? WHERE id = ?") { s ->
                        for (id in unchangedIds) {
                            s.bindLong(1, version.toLong())
                            s.bindLong(2, id)
                            s.step()
                            s.reset()
                        }
                    }
                }
                triggers.forEach { execSQL(it.second) }
            }
        }
    }

    override suspend fun hasStale(version: Int): Boolean = db.useReaderConnection { connection ->
        NormTable.entries.any { table ->
            connection.usePrepared("SELECT 1 FROM `${table.sqlName}` WHERE normVersion < ? LIMIT 1") { s ->
                s.bindLong(1, version.toLong())
                s.step()
            }
        }
    }

    override suspend fun detectColonPrefixes(sourceId: Long): Set<String> = db.useReaderConnection { connection ->
        val acc = ColonPrefixDetector.Accumulator()
        for (table in NormTable.entries) {
            connection.usePrepared("SELECT name FROM `${table.sqlName}` WHERE sourceId = ?") { s ->
                s.bindLong(1, sourceId)
                while (s.step()) acc.add(s.getText(0))
            }
        }
        acc.detect()
    }

    override suspend fun markColonRowsStale(sourceId: Long): Int = db.useWriterConnection { connection ->
        connection.immediateTransaction {
            var total = 0
            for (table in NormTable.entries) {
                val t = table.sqlName
                val triggers = updateTriggers(this, t)
                triggers.forEach { execSQL("DROP TRIGGER IF EXISTS `${it.first}`") }
                usePrepared(
                    "UPDATE `$t` SET normVersion = 0 WHERE sourceId = ? AND normVersion != 0 AND instr(name, ':') > 0",
                ) { s ->
                    s.bindLong(1, sourceId)
                    s.step()
                }
                usePrepared("SELECT changes()") { s ->
                    if (s.step()) total += s.getLong(0).toInt()
                }
                triggers.forEach { execSQL(it.second) }
            }
            total
        }
    }

    /** `(name, create sql)` of the table's two FTS content-sync UPDATE triggers, as the database has them. */
    private suspend fun updateTriggers(connection: PooledConnection, table: String): List<Pair<String, String>> {
        val fts = "${table}_fts"
        val names = listOf("room_fts_content_sync_${fts}_BEFORE_UPDATE", "room_fts_content_sync_${fts}_AFTER_UPDATE")
        return names.mapNotNull { name ->
            connection.usePrepared("SELECT sql FROM sqlite_master WHERE type = 'trigger' AND name = ?") { s ->
                s.bindText(1, name)
                if (s.step() && !s.isNull(0)) name to s.getText(0) else null
            }
        }
    }

    private val NormTable.sqlName: String
        get() = when (this) {
            NormTable.MOVIES -> "movies"
            NormTable.SERIES -> "series"
        }

    private fun SQLiteStatement.intOrNull(column: Int): Int? = if (isNull(column)) null else getLong(column).toInt()
    private fun SQLiteStatement.bindIntOrNull(index: Int, value: Int?) =
        if (value == null) bindNull(index) else bindLong(index, value.toLong())
    private fun SQLiteStatement.bindTextOrNull(index: Int, value: String?) =
        if (value == null) bindNull(index) else bindText(index, value)
}
