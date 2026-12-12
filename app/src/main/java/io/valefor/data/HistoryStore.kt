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
)

/** "Botín reciente": lista de lo último descargado. Solo la lista; los archivos están en la galería. */
class HistoryStore(context: Context) {
    private val file = File(context.filesDir, "history.json")
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    @Synchronized
    fun add(entry: HistoryEntry) {
        _entries.value = (listOf(entry) + _entries.value.filterNot { it.uri == entry.uri }).take(MAX)
        save()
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
            )
        }
    }.getOrDefault(emptyList())

    private fun save() {
        val arr = JSONArray()
        _entries.value.forEach {
            arr.put(
                JSONObject().put("uri", it.uri).put("name", it.name).put("mime", it.mime).put("owner", it.owner)
                    .put("code", it.shortcode).put("video", it.isVideo).put("time", it.time),
            )
        }
        runCatching { file.writeText(arr.toString()) }
    }

    private companion object {
        const val MAX = 80
    }
}
