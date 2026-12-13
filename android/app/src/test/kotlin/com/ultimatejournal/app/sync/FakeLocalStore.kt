package com.ultimatejournal.app.sync

import com.ultimatejournal.app.data.LocalStore
import com.ultimatejournal.app.data.Schema

class FakeLocalStore : LocalStore {
    val tables = Schema.columns.keys.associateWith { mutableMapOf<String, MutableMap<String, Any?>>() }
    val metas = mutableMapOf<String, String>()
    /** Simulates a user edit landing between dirtyRows and clearDirty. */
    var onClearDirty: ((table: String, id: String) -> Unit)? = null

    private fun t(table: String) = tables[table] ?: throw IllegalArgumentException("unknown table $table")

    /** Insert a local row as a user write would: defaults filled, dirty by default. */
    fun put(table: String, row: Map<String, Any?>, dirty: Boolean = true) {
        val full = LinkedHashMap<String, Any?>()
        for ((col, d) in Schema.columns.getValue(table)) {
            val v = if (row[col] != null) row[col] else d
            full[col] = v
        }
        full["deleted"] = (full["deleted"] == true || full["deleted"] == 1)
        full["archived"]?.let { full["archived"] = (it == true || it == 1) }
        full["active"]?.let { full["active"] = (it == true || it == 1) }
        full["dirty"] = dirty
        t(table)[full["id"] as String] = full
    }

    override suspend fun dirtyRows(table: String) =
        t(table).values.filter { it["dirty"] == true }.sortedBy { it["updated_at"] as String }.map { it.toMap() }

    override suspend fun get(table: String, id: String) = t(table)[id]?.toMap()

    override suspend fun applyIfNewer(table: String, row: Map<String, Any?>): Boolean {
        val full = LinkedHashMap<String, Any?>()
        for ((col, d) in Schema.columns.getValue(table)) {
            val v = if (row[col] != null) row[col] else d
            require(v !== Schema.REQUIRED) { "$table row is missing required column $col" }
            full[col] = v
        }
        for (b in listOf("deleted", "archived", "active")) {
            if (full.containsKey(b)) full[b] = (full[b] == true || (full[b] as? Number)?.toInt() == 1)
        }
        full["dirty"] = false
        val existing = t(table)[full["id"] as String]
        if (existing != null && (full["updated_at"] as String) <= (existing["updated_at"] as String)) return false
        t(table)[full["id"] as String] = full
        return true
    }

    override suspend fun clearDirty(table: String, id: String, updatedAt: String) {
        onClearDirty?.invoke(table, id)
        val row = t(table)[id] ?: return
        if (row["updated_at"] == updatedAt) row["dirty"] = false
    }

    override suspend fun meta(key: String) = metas[key]
    override suspend fun setMeta(key: String, value: String) { metas[key] = value }

    override suspend fun forgetSyncState() {
        metas.keys.removeAll { it.startsWith("cursor.") }
        tables.values.forEach { rows -> rows.values.forEach { it["dirty"] = true } }
    }
}
