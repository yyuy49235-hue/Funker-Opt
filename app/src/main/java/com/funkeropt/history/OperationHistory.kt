package com.funkeropt.history

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Local-only operation journal. Stores metadata, never asset contents. */
class OperationHistory(context: Context) {
    private val prefs = context.getSharedPreferences("funker_operation_history", Context.MODE_PRIVATE)
    private val key = "records"
    private val maxRecords = 500

    data class Record(
        val id: String,
        val operation: String,
        val modName: String,
        val startedAt: Long,
        val finishedAt: Long,
        val outcome: String,
        val filesTouched: Int,
        val bytesProcessed: Long,
        val note: String
    )

    @Synchronized fun append(record: Record) {
        val current = readAll().toMutableList()
        current.add(record)
        val trimmed = current.takeLast(maxRecords)
        val array = JSONArray()
        trimmed.forEach { array.put(it.toJson()) }
        prefs.edit().putString(key, array.toString()).apply()
    }

    fun newRecord(
        operation: String,
        modName: String,
        startedAt: Long,
        outcome: String,
        filesTouched: Int = 0,
        bytesProcessed: Long = 0,
        note: String = ""
    ): Record = Record(
        UUID.randomUUID().toString(), operation, modName, startedAt,
        System.currentTimeMillis(), outcome, filesTouched, bytesProcessed, note.take(1000)
    )

    fun readAll(): List<Record> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                Record(
                    id = item.optString("id"), operation = item.optString("operation"),
                    modName = item.optString("mod_name"), startedAt = item.optLong("started_at"),
                    finishedAt = item.optLong("finished_at"), outcome = item.optString("outcome"),
                    filesTouched = item.optInt("files_touched"), bytesProcessed = item.optLong("bytes_processed"),
                    note = item.optString("note")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clear() { prefs.edit().remove(key).apply() }

    fun exportJson(): String = JSONArray().apply { readAll().forEach { put(it.toJson()) } }.toString(2)

    private fun Record.toJson() = JSONObject().apply {
        put("id", id); put("operation", operation); put("mod_name", modName)
        put("started_at", startedAt); put("finished_at", finishedAt); put("outcome", outcome)
        put("files_touched", filesTouched); put("bytes_processed", bytesProcessed); put("note", note)
    }
}
