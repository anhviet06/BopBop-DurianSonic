package com.bopbop.app.data

import com.bopbop.app.domain.Confidence
import com.bopbop.app.domain.Feedback
import com.bopbop.app.domain.HistoryEntry
import com.bopbop.app.domain.RipenessKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** On-device storage for REAL measurements only (entries from fake sources are never written here). */
interface HistoryStore {
    fun load(): List<HistoryEntry>
    fun save(entries: List<HistoryEntry>)
}

/** One small JSON file in the app's private storage. Written atomically (temp file + rename). */
class JsonHistoryStore(private val file: File) : HistoryStore {
    override fun load(): List<HistoryEntry> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i -> parse(arr.getJSONObject(i)) }
        } catch (e: Exception) {
            emptyList() // a damaged file must not crash the app; the next save replaces it
        }
    }

    override fun save(entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id).put("time", e.timeMillis).put("kind", e.kind.name).put("confidence", e.confidence.name)
                    .put("feedback", e.feedback?.name ?: JSONObject.NULL).put("true_kind", e.trueKind?.name ?: JSONObject.NULL),
            )
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun parse(o: JSONObject): HistoryEntry? = try {
        HistoryEntry(
            id = o.getLong("id"),
            timeMillis = o.getLong("time"),
            kind = RipenessKind.valueOf(o.getString("kind")),
            confidence = Confidence.valueOf(o.getString("confidence")),
            feedback = if (o.isNull("feedback")) null else Feedback.valueOf(o.getString("feedback")),
            trueKind = if (o.isNull("true_kind")) null else RipenessKind.valueOf(o.getString("true_kind")),
        )
    } catch (e: Exception) {
        null
    }
}
