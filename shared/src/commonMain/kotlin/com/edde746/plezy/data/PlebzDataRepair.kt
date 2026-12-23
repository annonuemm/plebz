package com.edde746.plezy.data

import com.edde746.plezy.data.db.PlezyDatabase
import com.edde746.plezy.importer.EarlierReleaseSqlite
import com.edde746.plezy.importer.openEarlierReleaseSqlite
import com.edde746.plezy.log.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.time.Clock
import kotlin.time.Instant

/** What a repair brought back of one kind of data: all of it (having none is all of it), a part, or nothing. */
enum class Salvaged { ALL, PART, NONE }

/**
 * What [PlebzDataRepair] kept, for the start's failure screen to say.
 *
 * @param accounts the servers and profiles. Their tokens are in the secret store, which a repair doesn't touch.
 */
data class DataRepairResult(val accounts: Salvaged, val settings: Salvaged, val downloads: Salvaged)

/** Nothing of the damaged database could be read: only a reset helps. The database is as it was. */
class NothingToSalvageException : IllegalStateException("Nothing in the damaged database could be read")

/**
 * Plebz: the gentle answer to a database the start can't use ([DataFault.UNREADABLE]), before [DataReset] clears
 * everything (Plebz 2.x's "Speicher reparieren"). A new database is built beside the damaged one from every row that
 * still reads, table by table, and takes its place; the damaged one is kept aside as a reset keeps it
 * ([moveUnreadableAside]). The secret store and the downloaded files stay as they are.
 *
 * Nothing may have the database open. The damaged database is left alone until the new one is whole: a repair that
 * throws ([NothingToSalvageException], a full disk) has changed nothing.
 */
internal class PlebzDataRepair(private val database: DatabaseFactory) {
    internal var now: () -> Instant = { Clock.System.now() }

    suspend fun repair(): DataRepairResult = withContext(Dispatchers.IO) {
        val file = checkNotNull(database.file()) { "The database has no file" }
        val built = Path(checkNotNull(file.parent), "${file.name}$REPAIRED")
        deleteDatabase(built)
        try {
            val result = salvage(file, built)
            moveUnreadableAside(SystemFileSystem, file, now())
            for (suffix in SUFFIXES) {
                val from = Path("$built$suffix")
                if (SystemFileSystem.exists(from)) SystemFileSystem.atomicMove(from, Path("$file$suffix"))
            }
            markEarlierReleaseHandled(SystemFileSystem, database.filesDirectory(), now())
            Log.i(TAG) { "the database was repaired: $result" }
            result
        } catch (e: Throwable) {
            deleteDatabase(built)
            throw e
        }
    }

    private fun salvage(damaged: Path, built: Path): DataRepairResult = openEarlierReleaseSqlite(built.toString()).use { target ->
        val schema = freshSchemaStatements()
        schema.filter { it.kind == "table" }.forEach { target.execute(it.sql) }
        val outcomes = try {
            openEarlierReleaseSqlite(damaged.toString()).use { source ->
                val tables = schema.filter { it.kind == "table" }.map { it.name }
                target.execute("BEGIN")
                tables.associateWith { copyTable(source, target, it) }.also { target.execute("COMMIT") }
            }
        } catch (e: Exception) {
            if (isStorageFullError(e)) throw e
            Log.w(TAG, e) { "The damaged database can't be opened" }
            throw NothingToSalvageException()
        }
        if (outcomes.values.none { it.kept > 0 }) throw NothingToSalvageException()
        // The rows are in before the indexes and triggers: a trigger must not act on them.
        schema.filter { it.kind != "table" }.forEach { target.execute(it.sql) }
        dropOrphans(target)
        target.execute("PRAGMA user_version = ${PlezyDatabase.Schema.version}")
        for ((table, outcome) in outcomes) {
            if (outcome.lost) Log.w(TAG) { "$table: kept ${outcome.kept} rows, the rest couldn't be read" }
        }
        DataRepairResult(summed(outcomes, ACCOUNT_TABLES), summed(outcomes, SETTING_TABLES), summed(outcomes, DOWNLOAD_TABLES))
    }

    private fun summed(outcomes: Map<String, TableOutcome>, tables: Set<String>): Salvaged {
        val these = outcomes.filterKeys { it in tables }.values
        return when {
            these.none { it.lost } -> Salvaged.ALL
            these.any { it.kept > 0 } -> Salvaged.PART
            else -> Salvaged.NONE
        }
    }

    private class TableOutcome(val kept: Int, val lost: Boolean)

    /** Copies the rows of [table] that read and fit this version's columns; the columns both sides know. */
    private fun copyTable(source: EarlierReleaseSqlite, target: EarlierReleaseSqlite, table: String): TableOutcome {
        val columns = target.query("PRAGMA table_info($table)").map { it.getValue("name") as String }
        val stored = try {
            source.query("PRAGMA table_info($table)").map { it.getValue("name") as String }.toSet()
        } catch (e: Exception) {
            Log.w(TAG, e) { "$table: its columns can't be read" }
            return TableOutcome(0, lost = true)
        }
        // A table an older version didn't have is no loss; a schema that lost it, is.
        if (stored.isEmpty()) return TableOutcome(0, lost = table in ACCOUNT_TABLES + SETTING_TABLES)
        val shared = columns.filter { it in stored }
        var kept = 0
        var lost = false
        fun insert(row: Map<String, Any?>) {
            try {
                insert(target, table, shared, row)
                kept++
            } catch (e: Exception) {
                if (isStorageFullError(e)) throw e
                Log.w(TAG, e) { "$table: a row doesn't fit" }
                lost = true
            }
        }
        val list = shared.joinToString()
        // Cached answers are fetched again; the pinned ones describe downloads.
        val where = if (table == CACHE_TABLE && "pinned" in stored) "pinned = 1" else "1"
        val whole = try {
            source.query("SELECT $list FROM $table WHERE $where")
        } catch (e: Exception) {
            Log.w(TAG, e) { "$table: reading it row by row" }
            null
        }
        if (whole != null) {
            whole.forEach(::insert)
        } else {
            lost = true
            readAround(source, "SELECT rowid AS $ROW_ID, $list FROM $table WHERE $where").forEach(::insert)
        }
        return TableOutcome(kept, lost)
    }

    /**
     * The rows of a table with a damaged part: from its first row up to the damage, then from its last row down to it.
     * [select] ends in a WHERE clause.
     */
    private fun readAround(source: EarlierReleaseSqlite, select: String): List<Map<String, Any?>> {
        val rows = LinkedHashMap<Long, Map<String, Any?>>()
        for ((beyond, order) in listOf(">" to "ASC", "<" to "DESC")) {
            var last: Long? = null
            while (true) {
                val from = last?.let { " AND rowid $beyond $it" }.orEmpty()
                val row = try {
                    source.query("$select$from ORDER BY rowid $order LIMIT 1").firstOrNull()
                } catch (e: Exception) {
                    Log.d(TAG) { "stopped at the damage: ${e.message}" }
                    null
                } ?: break
                val id = row.getValue(ROW_ID) as Long
                if (id in rows) break
                rows[id] = row
                last = id
            }
        }
        return rows.values.toList()
    }

    private fun insert(target: EarlierReleaseSqlite, table: String, columns: List<String>, row: Map<String, Any?>) {
        val args = mutableListOf<String>()
        // Every value goes in as its text: the column's affinity turns a number back into one.
        val values = columns.joinToString { column ->
            when (val value = row[column]) {
                null -> "NULL"
                is ByteArray -> "X'${value.toHexString()}'"
                else -> "?".also { args += value.toString() }
            }
        }
        target.execute("INSERT INTO $table (${columns.joinToString()}) VALUES ($values)", args)
    }

    /** Rows whose parent row was lost: the app's own connections would refuse them. */
    private fun dropOrphans(target: EarlierReleaseSqlite) {
        for (orphan in target.query("PRAGMA foreign_key_check")) {
            target.execute("DELETE FROM ${orphan.getValue("table")} WHERE rowid = ${orphan.getValue("rowid")}")
        }
    }

    private class SchemaStatement(val kind: String, val name: String, val sql: String)

    /** The statements a fresh database of this version is made of, from an in-memory one. */
    private fun freshSchemaStatements(): List<SchemaStatement> {
        val driver = database.scratch().createDriver(PlezyDatabase.Schema)
        try {
            return rows(
                driver,
                "SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata'",
                3,
            ).map { SchemaStatement(it[0]!!, it[1]!!, it[2]!!) }
        } finally {
            driver.close()
        }
    }

    private fun deleteDatabase(file: Path) {
        for (suffix in SUFFIXES) SystemFileSystem.delete(Path("$file$suffix"), mustExist = false)
    }

    private companion object {
        const val TAG = "DataRepair"
        const val REPAIRED = ".repaired"
        const val ROW_ID = "plebz_row"
        const val CACHE_TABLE = "api_cache"
        val SUFFIXES = listOf("", "-wal", "-shm")
        val ACCOUNT_TABLES = setOf("connections", "profiles", "profile_connections")
        val SETTING_TABLES = setOf("device_setting", "profile_setting", "server_setting")
        val DOWNLOAD_TABLES = setOf("downloaded_media", "download_owners", "download_queue", "sync_rules", "download_collections")
    }
}
