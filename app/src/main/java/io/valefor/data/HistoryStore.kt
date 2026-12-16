package io.valefor.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HistoryEntry(
    val uri: String,
    val name: String,
    val mime: String,
    val owner: String,
    val shortcode: String,
    val isVideo: Boolean,
    val time: Long,
    val source: String? = null,
)

/**
 * "Botín reciente": lista de lo último descargado, con un máximo ajustable ([limit], 0 = no guardar).
 * Solo la lista; los archivos están en la galería y no se tocan al recortarla.
 */
class HistoryStore(context: Context, private val limit: () -> Int) {
    private val file = File(context.filesDir, "history.json")
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    @Synchronized
    fun add(entry: HistoryEntry) {
        _entries.value = (listOf(entry) + _entries.value.filterNot { it.uri == entry.uri }).take(limit())
        save()
    }

    /** Aplica un límite nuevo al momento: si es menor, se quitan las entradas más antiguas. */
    @Synchronized
    fun trim() {
        val max = limit()
        if (_entries.value.size > max) {
            _entries.value = _entries.value.take(max)
            save()
        }
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        save()
    }

    private fun load(): List<HistoryEntry> = runCatching {
        if (!file.exists()) return emptyList()
        JSONArray(file.readText()).objects().map {
            HistoryEntry(
                uri = it.getString("uri"),
                name = it.optString("name"),
                mime = it.optString("mime", "image/jpeg"),
                owner = it.optString("owner"),
                shortcode = it.optString("code"),
                isVideo = it.optBoolean("video"),
                time = it.optLong("time"),
                source = it.str("source"),
            )
        }
    }.getOrDefault(emptyList()).take(limit())

    private fun save() {
        val arr = JSONArray()
        _entries.value.forEach {
            val obj = JSONObject().put("uri", it.uri).put("name", it.name).put("mime", it.mime).put("owner", it.owner)
                .put("code", it.shortcode).put("video", it.isVideo).put("time", it.time)
            if (it.source != null) obj.put("source", it.source)
            arr.put(obj)
        }
        runCatching { file.writeText(arr.toString()) }
    }
}
