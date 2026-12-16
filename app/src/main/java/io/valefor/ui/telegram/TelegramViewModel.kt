package io.valefor.ui.telegram

import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.valefor.AppContainer
import io.valefor.ValeforApp
import io.valefor.data.CookieJar
import io.valefor.data.HistoryEntry
import io.valefor.data.TgRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

data class DetectedTgStory(
    val key: String,
    val src: String,
    val owner: String,
    val isVideo: Boolean,
    val isProtected: Boolean,
)

data class TelegramUiState(
    val detected: DetectedTgStory? = null,
    val saving: Boolean = false,
    val progress: Float = 0f,
    val savedKeys: Set<String> = emptySet(),
)

/** Coordina la captura por bloques desde Telegram Web y el guardado en DCIM/Valefor/Telegram. */
class TelegramViewModel(private val c: AppContainer, private val cacheDir: File) : ViewModel() {
    val userAgent: String get() = c.session.userAgent

    private val _state = MutableStateFlow(TelegramUiState())
    val state: StateFlow<TelegramUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private class Transfer(
        val file: File,
        val stream: FileOutputStream,
        val story: DetectedTgStory,
    )

    private val transfers = ConcurrentHashMap<String, Transfer>()

    fun onDetected(story: DetectedTgStory?) {
        _state.update { s -> if (s.detected == story) s else s.copy(detected = story) }
    }

    fun startTransfer(txId: String, story: DetectedTgStory): Boolean {
        if (_state.value.saving) return false
        if (story.isProtected) {
            _messages.tryEmit("Esta historia tiene protección de contenido del autor y Valefor la respeta.")
            return false
        }
        return runCatching {
            val dir = File(cacheDir, "tg").apply { mkdirs() }
            val tmp = File.createTempFile("story_", ".tmp", dir)
            transfers[txId] = Transfer(tmp, FileOutputStream(tmp), story)
            _state.update { it.copy(saving = true, progress = 0f) }
            true
        }.getOrElse {
            _messages.tryEmit("No se pudo preparar la descarga: ${it.message}")
            false
        }
    }

    /** Recibe bloques base64 desde el hilo del bridge JS y los escribe directo a disco sin cargar RAM. */
    fun onChunk(txId: String, base64: String, progress: Float) {
        val tx = transfers[txId] ?: return
        runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            synchronized(tx) { tx.stream.write(bytes) }
            _state.update { it.copy(progress = progress.coerceIn(0f, 0.98f)) }
        }.onFailure { err ->
            abortTransfer(txId, "Error leyendo datos de Telegram: ${err.message}")
        }
    }

    fun onFinished(txId: String, rawMime: String?) {
        val tx = transfers.remove(txId) ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    synchronized(tx) { runCatching { tx.stream.flush(); tx.stream.close() } }
                }
                if (tx.file.length() <= 0L) {
                    _messages.tryEmit("Telegram devolvió un archivo vacío. Espera a que cargue la historia e inténtalo otra vez.")
                    return@launch
                }
                val owner = TgRules.safeOwner(tx.story.owner)
                val mime = TgRules.mimeFor(tx.story.isVideo, rawMime)
                val name = TgRules.fileName(owner, tx.story.key, tx.story.isVideo, mime)
                val now = System.currentTimeMillis()
                val saved = c.downloads.saveFile(
                    source = tx.file,
                    name = name,
                    mime = mime,
                    isVideo = tx.story.isVideo,
                    subdir = TgRules.SUBDIR,
                    takenAt = now,
                )
                c.history.add(
                    HistoryEntry(
                        uri = saved.uri.toString(),
                        name = saved.name,
                        mime = saved.mime,
                        owner = owner,
                        shortcode = "tg:${TgRules.shortHash(tx.story.key)}",
                        isVideo = tx.story.isVideo,
                        time = now,
                        source = "Telegram",
                    ),
                )
                _state.update { it.copy(savedKeys = it.savedKeys + tx.story.key) }
                _messages.tryEmit(
                    if (saved.existed) "Esa historia ya estaba en tu botín (Valefor/Telegram)."
                    else "Historia guardada en Galería › Valefor/Telegram",
                )
            } catch (e: Exception) {
                _messages.tryEmit("No se pudo guardar la historia: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                tx.file.delete()
                _state.update { it.copy(saving = false, progress = 0f) }
            }
        }
    }

    fun onError(txId: String, reason: String?) {
        abortTransfer(txId, reason ?: "No se pudo capturar la historia.")
    }

    private fun abortTransfer(txId: String, message: String) {
        transfers.remove(txId)?.let { tx ->
            runCatching { tx.stream.close() }
            tx.file.delete()
        }
        _state.update { it.copy(saving = false, progress = 0f) }
        _messages.tryEmit(message)
    }

    fun logoutTelegram() {
        CookieJar.clearTelegramStorage()
        _state.update { it.copy(detected = null, savedKeys = emptySet()) }
        _messages.tryEmit("Sesión de Telegram cerrada. Tus cuentas de Instagram, Facebook y X no se tocaron.")
    }

    override fun onCleared() {
        transfers.values.forEach { tx ->
            runCatching { tx.stream.close() }
            tx.file.delete()
        }
        transfers.clear()
        super.onCleared()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ValeforApp
                TelegramViewModel(app.container, app.cacheDir)
            }
        }
    }
}
