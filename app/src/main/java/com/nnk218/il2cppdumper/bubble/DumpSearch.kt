package com.nnk218.il2cppdumper.bubble

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File

/** One searchable dump entry: a method/field/type name plus its RVA. */
data class DumpEntry(val name: String, val rva: Long)

/**
 * Real-time search index over a parsed dump. The index is built once from the
 * newest `script.json` under `Documents/Il2CppDumps/<pkg>/out/`, then filtering
 * happens in memory per keystroke. Safe to call from any thread; callbacks are
 * posted to the main looper. The parsing/filtering core ([parseScriptJson],
 * [filter]) is pure and unit-testable on the JVM.
 */
object DumpSearch {

    const val MAX_RESULTS = 200

    private var index: List<DumpEntry> = emptyList()
    private var indexedPath: String? = null
    private var query: String = ""

    /** Documents/Il2CppDumps/<pkg>/out that the index was built from, if any. */
    var sourceDir: File? = null
        private set

    val isQueryActive: Boolean get() = query.isNotBlank()

    /** Build the index from the newest dump under `dumpRoot`, off the main thread. */
    fun loadLatestAsync(dumpRoot: File, onDone: (Boolean) -> Unit) {
        Thread {
            val ok = loadLatest(dumpRoot)
            Handler(Looper.getMainLooper()).post { onDone(ok) }
        }.start()
    }

    fun setQuery(q: String) {
        query = q
    }

    /** Filtered entries matching the current query (capped). */
    fun results(): List<DumpEntry> = filter(index, query)

    /**
     * Pure: parse a script.json payload into searchable entries. Entries with
     * an empty name (neither "Name" nor "Value") are dropped.
     */
    fun parseScriptJson(text: String): List<DumpEntry> {
        val entries = ArrayList<DumpEntry>()
        val obj = JSONObject(text)
        fun addArray(key: String) {
            val arr = obj.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val name = e.optString("Name")
                    .ifEmpty { e.optString("Value") }
                if (name.isEmpty()) continue
                entries.add(DumpEntry(name, e.optLong("Address", 0L)))
            }
        }
        addArray("ScriptMethod")
        addArray("ScriptMetadata")
        addArray("ScriptMetadataMethod")
        addArray("ScriptString")
        return entries
    }

    /** Pure: case-insensitive substring filter, capped at [MAX_RESULTS]. */
    fun filter(entries: List<DumpEntry>, query: String): List<DumpEntry> {
        val q = query.trim()
        if (q.isEmpty() || entries.isEmpty()) return emptyList()
        return entries.asSequence()
            .filter { it.name.contains(q, ignoreCase = true) }
            .take(MAX_RESULTS)
            .toList()
    }

    private fun loadLatest(dumpRoot: File): Boolean {
        val newest = dumpRoot.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val f = File(dir, "out/script.json")
                if (f.isFile) f else null
            }
            ?.maxByOrNull { it.lastModified() }
        if (newest == null) return false
        if (newest.absolutePath == indexedPath) return true

        val entries = try {
            parseScriptJson(newest.readText())
        } catch (_: Exception) {
            return false
        }
        index = entries
        sourceDir = newest.parentFile?.parentFile
        indexedPath = newest.absolutePath
        return true
    }
}
