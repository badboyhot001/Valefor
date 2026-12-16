package io.valefor.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class DlStatus { Queued, Downloading, Done, Failed }

data class ItemState(val status: DlStatus, val progress: Float = 0f, val error: String? = null) {
    val active: Boolean get() = status == DlStatus.Queued || status == DlStatus.Downloading
}

/** Estado de la cola para la notificación. */
data class DlProgress(val done: Int, val failed: Int, val total: Int, val current: String?, val fraction: Float)

/**
 * Cola de descargas de toda la app. Vive fuera de las pantallas: si sales de Valefor o la cierras desde
 * recientes, sigue bajando (un servicio en primer plano con notificación mantiene vivo el proceso).
 * Las descargas no usan tu sesión de Instagram: los archivos vienen del CDN con un enlace firmado.
 */
class DownloadCenter(
    private val downloads: MediaDownloader,
    private val history: HistoryStore,
    private val options: () -> SaveOptions,
    private val onBusyChanged: (busy: Boolean, summary: String?) -> Unit,
) {
    private class Task(val post: IgPost, val index: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<Task>(Channel.UNLIMITED)

    private val _states = MutableStateFlow<Map<String, ItemState>>(emptyMap())
    /** Estado de cada archivo, por [key]. */
    val states: StateFlow<Map<String, ItemState>> = _states.asStateFlow()

    private val _progress = MutableStateFlow<DlProgress?>(null)
    /** Null cuando no hay nada en marcha. */
    val progress: StateFlow<DlProgress?> = _progress.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val lock = Any()
    private var pending = 0
    private var total = 0
    private var done = 0
    private var failed = 0

    init {
        scope.launch { for (t in queue) process(t) }
    }

    fun key(post: IgPost, index: Int): String = "${post.kind}:${post.shortcode}:${post.items[index].id ?: index}"

    /** Pone en cola los archivos elegidos. Los que ya están en cola o bajando se ignoran. Devuelve cuántos entraron. */
    fun enqueue(post: IgPost, indices: Iterable<Int>): Int {
        val current = _states.value
        val fresh = indices.filter { it in post.items.indices && current[key(post, it)]?.active != true }.sorted()
        if (fresh.isEmpty()) return 0
        val start = synchronized(lock) {
            val idle = pending == 0
            if (idle) {
                total = 0
                done = 0
                failed = 0
            }
            pending += fresh.size
            total += fresh.size
            idle
        }
        _states.update { m -> m + fresh.associate { key(post, it) to ItemState(DlStatus.Queued) } }
        publish("@${post.owner}", 0f)
        if (start) onBusyChanged(true, null)
        fresh.forEach { queue.trySend(Task(post, it)) }
        return fresh.size
    }

    private suspend fun process(t: Task) {
        val item = t.post.items[t.index]
        val k = key(t.post, t.index)
        set(k, ItemState(DlStatus.Downloading))
        publish("@${t.post.owner}", 0f)
        try {
            val saved = downloads.save(t.post, item, options()) { p ->
                set(k, ItemState(DlStatus.Downloading, p))
                publish("@${t.post.owner}", p)
            }
            set(k, ItemState(DlStatus.Done, 1f))
            history.add(
                HistoryEntry(
                    uri = saved.uri.toString(),
                    name = saved.name,
                    mime = saved.mime,
                    owner = t.post.owner,
                    shortcode = item.fileKey ?: t.post.shortcode,
                    isVideo = item.isVideo,
                    time = System.currentTimeMillis(),
                    source = t.post.source,
                ),
            )
            synchronized(lock) { done++ }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            set(k, ItemState(DlStatus.Failed, error = e.message))
            _messages.tryEmit("@${t.post.owner}: ${e.message ?: "falló sin más detalle"}")
            synchronized(lock) { failed++ }
        }
        val left = synchronized(lock) { --pending }
        if (left == 0) {
            finish()
        } else {
            publish(null, 0f)
            // Pausa corta entre archivos: sin ráfagas.
            delay(Random.nextLong(350, 900))
        }
    }

    private fun finish() {
        val (ok, bad) = synchronized(lock) { done to failed }
        val summary = when {
            bad == 0 -> "${files(ok)} al botín · Galería › Valefor"
            ok == 0 -> "No se pudo descargar nada. Prueba otra vez en un rato."
            else -> "$ok guardados, $bad fallaron"
        }
        _progress.value = null
        _messages.tryEmit(summary)
        onBusyChanged(false, summary)
    }

    private fun set(k: String, s: ItemState) = _states.update { it + (k to s) }

    private fun publish(current: String?, fraction: Float) {
        val (d, f, tot) = synchronized(lock) { Triple(done, failed, total) }
        _progress.value = DlProgress(d, f, tot, current ?: _progress.value?.current, fraction)
    }

    companion object {
        fun files(n: Int) = if (n == 1) "1 archivo" else "$n archivos"
    }
}
