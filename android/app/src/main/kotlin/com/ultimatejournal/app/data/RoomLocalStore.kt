package com.ultimatejournal.app.data

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Raw-SQL [LocalStore] over Room's database. Table names are checked against [Schema]; values are always bound. */
@Singleton
class RoomLocalStore @Inject constructor(private val db: JournalDatabase) : LocalStore {
    private val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    private fun columns(table: String): Map<String, Any?> =
        Schema.columns[table] ?: throw IllegalArgumentException("unknown table: $table")

    private fun row(table: String, c: Cursor): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (i in 0 until c.columnCount) {
            val name = c.getColumnName(i)
            out[name] = when {
                c.isNull(i) -> null
                name in Schema.booleans -> c.getInt(i) != 0
                else -> when (c.getType(i)) {
                    Cursor.FIELD_TYPE_INTEGER -> c.getLong(i).let { if (it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it }
                    Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                    else -> c.getString(i)
                }
            }
        }
        return out
    }

    private fun SupportSQLiteStatement.bindAny(index: Int, v: Any?) {
        when (v) {
            null -> bindNull(index)
            is Boolean -> bindLong(index, if (v) 1 else 0)
            is Int -> bindLong(index, v.toLong())
            is Long -> bindLong(index, v)
            is Float -> bindDouble(index, v.toDouble())
            is Double -> bindDouble(index, v)
            else -> bindString(index, v.toString())
        }
    }

    /**
     * Raw-SQL writes bypass Room's DAO invalidation; refreshVersionsAsync() relies on the temp-trigger log, which can
     * miss a write made before an observer's triggers exist. Notify the observers of the changed tables directly.
     */
    private fun notifyChanged(vararg tables: String) = db.invalidationTracker.notifyObserversByTableNames(*tables)

    override suspend fun dirtyRows(table: String): List<Map<String, Any?>> = withContext(Dispatchers.IO) {
        columns(table)
        sql.query("SELECT * FROM $table WHERE dirty = 1 ORDER BY updated_at, id").use { c ->
            buildList { while (c.moveToNext()) add(row(table, c)) }
        }
    }

    override suspend fun get(table: String, id: String): Map<String, Any?>? = withContext(Dispatchers.IO) {
        columns(table)
        sql.query("SELECT * FROM $table WHERE id = ?", arrayOf(id)).use { c ->
            if (c.moveToFirst()) row(table, c) else null
        }
    }

    override suspend fun applyIfNewer(table: String, row: Map<String, Any?>): Boolean = withContext(Dispatchers.IO) {
        val defaults = columns(table)
        val values = LinkedHashMap<String, Any?>()
        for ((col, default) in defaults) {
            val v = if (row.containsKey(col) && row[col] != null) row[col] else default
            require(v !== Schema.REQUIRED) { "$table row is missing required column $col" }
            values[col] = v
        }
        val names = values.keys.toList()
        val statement = sql.compileStatement(
            "INSERT INTO $table (${names.joinToString()}, dirty) VALUES (${names.joinToString { "?" }}, 0) " +
                "ON CONFLICT(id) DO UPDATE SET ${names.joinToString { "$it = excluded.$it" }}, dirty = 0 " +
                "WHERE excluded.updated_at > $table.updated_at",
        )
        val changed = statement.use { s ->
            names.forEachIndexed { i, n -> s.bindAny(i + 1, values[n]) }
            s.executeUpdateDelete() > 0
        }
        if (changed) notifyChanged(table)
        changed
    }

    override suspend fun clearDirty(table: String, id: String, updatedAt: String) = withContext(Dispatchers.IO) {
        columns(table)
        val statement = sql.compileStatement("UPDATE $table SET dirty = 0 WHERE id = ? AND updated_at = ? AND dirty = 1")
        val changed = statement.use { s ->
            s.bindString(1, id)
            s.bindString(2, updatedAt)
            s.executeUpdateDelete() > 0
        }
        if (changed) notifyChanged(table)
    }

    override suspend fun meta(key: String): String? = withContext(Dispatchers.IO) {
        sql.query("SELECT value FROM sync_meta WHERE key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }

    override suspend fun setMeta(key: String, value: String) = withContext(Dispatchers.IO) {
        sql.execSQL(
            "INSERT INTO sync_meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            arrayOf(key, value),
        )
    }

    override suspend fun forgetSyncState() = withContext(Dispatchers.IO) {
        sql.beginTransaction()
        try {
            sql.execSQL("DELETE FROM sync_meta WHERE key LIKE 'cursor.%'")
            for (table in Schema.columns.keys) sql.execSQL("UPDATE $table SET dirty = 1")
            sql.setTransactionSuccessful()
        } finally {
            sql.endTransaction()
        }
        notifyChanged(*Schema.columns.keys.toTypedArray())
    }
}
