package io.valefor.data

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Registro de las últimas respuestas de Instagram, para diagnosticar cuando algo cambia.
 * Nunca guarda cookies ni cabeceras: solo ruta, código, tipo y el principio del contenido.
 * También va a logcat con la etiqueta "Valefor".
 */
object DiagLog {
    data class Entry(
        val time: Long,
        val method: String,
        val path: String,
        val code: Int,
        val contentType: String,
        val finalPath: String,
        val snippet: String,
    ) {
        fun format(): String = buildString {
            append("$method $path → $code $contentType")
            if (finalPath != path.substringBefore('?')) append(" (acabó en $finalPath)")
            append("\n  ").append(snippet)
        }
    }

    private const val MAX = 25
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    @Synchronized
    fun add(e: Entry) {
        _entries.value = (listOf(e) + _entries.value).take(MAX)
        runCatching { Log.d("Valefor", e.format()) }
    }

    fun note(message: String) {
        runCatching { Log.d("Valefor", message) }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    fun snippet(body: String, max: Int = 300): String =
        body.replace(Regex("\\s+"), " ").trim().take(max)
}
