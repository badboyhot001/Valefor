package io.valefor.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.valefor.AppContainer
import io.valefor.ValeforApp
import io.valefor.data.HistoryEntry
import io.valefor.data.IgException
import io.valefor.data.IgLinks
import io.valefor.data.IgPost
import io.valefor.data.PostKind
import io.valefor.data.StoryReel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class DlStatus { Queued, Downloading, Done, Failed }

data class ItemState(val status: DlStatus, val progress: Float = 0f, val error: String? = null)

data class HomeUiState(
    val input: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val post: IgPost? = null,
    val selected: Set<Int> = emptySet(),
    val itemStates: Map<Int, ItemState> = emptyMap(),
    val downloading: Boolean = false,
    val clipboardSuggestion: String? = null,
    val tray: List<StoryReel> = emptyList(),
    val trayLoading: Boolean = false,
    val trayError: String? = null,
    val trayLoadedAt: Long = 0,
    /** Cuenta de la bandeja que se está abriendo (para marcar su círculo). */
    val openingReel: String? = null,
    /** Avance mientras se invoca, p. ej. "Historia 3 de 9…". */
    val loadingText: String? = null,
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    val loggedIn = c.session.loggedIn
    val profile = c.session.profile
    val accounts = c.session.accounts
    val activeAccount = c.session.activeId
    val history = c.history.entries
    val prefs get() = c.prefs
    val userAgent get() = c.session.userAgent

    private var summonJob: Job? = null
    private var lastSummoned: String? = null
    private var trayAttemptAt = 0L
    private var profileAttemptAt = 0L
    private var trayJob: Job? = null
    private var accountJob: Job? = null

    init {
        // Una sola vez: lo descargado con la 0.2.0 pasa a DCIM/Valefor, donde la galería sí lo enseña.
        if (!c.prefs.galleryMigrated) {
            viewModelScope.launch {
                val moved = runCatching { c.downloads.migrateLegacy() }.getOrDefault(0)
                c.prefs.galleryMigrated = true
                if (moved > 0) _messages.tryEmit("${files(moved)} movidos a la galería › Valefor")
            }
        }
    }

    fun isLoggedInNow() = c.session.isLoggedIn()

    fun onResume() {
        c.session.refresh()
        loadTray()
        // Si la cuenta está vinculada pero aún no sabemos el @usuario, reintentar como mucho cada 10 min.
        val now = System.currentTimeMillis()
        if (c.session.isLoggedIn() && c.session.profile.value?.username == null && now - profileAttemptAt > PROFILE_RETRY_MS) {
            profileAttemptAt = now
            viewModelScope.launch { runCatching { c.refreshProfile() } }
        }
    }

    fun onInput(text: String) = _state.update { it.copy(input = text, error = null) }

    /** Texto compartido desde Instagram ("Compartir" -> Valefor). */
    fun onShared(text: String) {
        val url = IgLinks.findUrl(text)
        if (url == null) {
            _state.update { it.copy(error = "Lo compartido no contiene un enlace de Instagram.") }
            return
        }
        _state.update { it.copy(input = url, clipboardSuggestion = null) }
        summon(url)
    }

    fun pasteAndSummon(text: String) {
        val url = IgLinks.findUrl(text) ?: text.trim()
        _state.update { it.copy(input = url, error = null) }
        summon(url)
    }

    /** Enlace copiado detectado al volver a la app. Solo se propone una vez por enlace. */
    fun onClipboard(text: String) {
        val url = IgLinks.findUrl(text) ?: return
        if (url == c.prefs.lastClipboard) return
        c.prefs.lastClipboard = url
        if (url == _state.value.input || url == lastSummoned) return
        _state.update { it.copy(clipboardSuggestion = url) }
    }

    fun acceptSuggestion() {
        val url = _state.value.clipboardSuggestion ?: return
        _state.update { it.copy(input = url, clipboardSuggestion = null) }
        summon(url)
    }

    fun dismissSuggestion() = _state.update { it.copy(clipboardSuggestion = null) }

    /** Acepta enlaces de post/reel/carrusel, historias, destacadas, /share/ y @usuario. */
    fun summon(raw: String = _state.value.input) {
        val input = IgLinks.findUrl(raw) ?: raw.trim()
        if (input.isBlank()) return
        fetch {
            var link = IgLinks.parse(input)
            if (link is IgLinks.Link.Share) link = IgLinks.parse(c.ig.resolveShareUrl(link.url))
            when (link) {
                is IgLinks.Link.Post -> {
                    val post = c.extractors.extract(link.shortcode)
                    lastSummoned = input
                    show(post, post.items.indices.toSet())
                }
                is IgLinks.Link.Story -> {
                    lastSummoned = input
                    val reel = trayNow().firstOrNull { it.username.equals(link.username, ignoreCase = true) }
                    val post = when {
                        reel != null -> c.stories.reelStories(reel, ::progress)
                        link.storyPk != null -> c.stories.singleStory(link.storyPk, link.username)
                        else -> {
                            fail(
                                "@${link.username} no aparece en tu bandeja de historias: no tiene historias activas o no la sigues. " +
                                    "Instagram ya no deja pedir historias fuera de tu bandeja; con el enlace de una historia concreta sí funciona.",
                            )
                            return@fetch
                        }
                    }
                    showStories(post, link.storyPk)
                }
                is IgLinks.Link.Highlight -> {
                    lastSummoned = input
                    showStories(c.stories.highlight(link.id), null)
                }
                else -> fail("No reconozco eso. Pega un enlace de post, reel, carrusel o historia, o escribe @usuario.")
            }
        }
    }

    /** Abre las historias de una cuenta de la bandeja. */
    fun openReel(reel: StoryReel) {
        _state.update { it.copy(openingReel = reel.userId) }
        fetch { showStories(c.stories.reelStories(reel, ::progress), null) }
    }

    private fun progress(done: Int, total: Int) {
        if (total > 1 && done < total) _state.update { it.copy(loadingText = "Historia ${done + 1} de $total…") }
    }

    /** La bandeja ya cargada, o la pide ahora si aún no la hay. */
    private suspend fun trayNow(): List<StoryReel> {
        _state.value.tray.takeIf { it.isNotEmpty() }?.let { return it }
        val tray = c.stories.tray()
        trayAttemptAt = System.currentTimeMillis()
        _state.update { it.copy(tray = tray, trayLoadedAt = System.currentTimeMillis(), trayError = null) }
        return tray
    }

    private fun fetch(block: suspend () -> Unit) {
        if (_state.value.downloading) return
        summonJob?.cancel()
        summonJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IgException) {
                fail(e.message)
            } catch (e: Exception) {
                fail("Algo falló: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _state.update { it.copy(loading = false, openingReel = null, loadingText = null) }
            }
        }
    }

    private fun show(post: IgPost, selected: Set<Int>) = _state.update {
        it.copy(loading = false, post = post, selected = selected, itemStates = emptyMap())
    }

    /** Si el enlace apuntaba a una historia concreta, se preselecciona solo esa. */
    private fun showStories(post: IgPost, storyPk: String?) {
        if (post.items.isEmpty()) {
            fail(
                if (post.kind == PostKind.Highlight) "Esa destacada está vacía o no tienes acceso."
                else "@${post.owner} no tiene historias activas, o es una cuenta privada que no sigues.",
            )
            return
        }
        val match = storyPk?.let { pk -> post.items.filter { it.id == pk }.map { it.index }.toSet() }.orEmpty()
        if (storyPk != null && match.isEmpty()) {
            _messages.tryEmit("Esa historia ya caducó (duran 24 h). Te muestro las que siguen activas.")
        }
        show(post, match.ifEmpty { post.items.indices.toSet() })
    }

    private fun fail(message: String?) = _state.update { it.copy(loading = false, error = message ?: "Error desconocido") }

    /** Bandeja de historias. Se recarga como mucho cada 5 minutos salvo que se pida. */
    fun loadTray(force: Boolean = false) {
        if (!c.session.isLoggedIn()) {
            _state.update { it.copy(tray = emptyList(), trayError = null, trayLoadedAt = 0) }
            return
        }
        val s = _state.value
        if (s.trayLoading) return
        // Cuenta el último intento, haya salido bien o mal: tras un error no se insiste en cada apertura.
        if (!force && trayAttemptAt != 0L && System.currentTimeMillis() - trayAttemptAt < TRAY_TTL_MS) return
        trayAttemptAt = System.currentTimeMillis()
        trayJob = viewModelScope.launch {
            _state.update { it.copy(trayLoading = true, trayError = null) }
            try {
                val tray = c.stories.tray()
                _state.update { it.copy(tray = tray, trayLoadedAt = System.currentTimeMillis()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(trayError = e.message ?: "No se pudo cargar la bandeja") }
            } finally {
                _state.update { it.copy(trayLoading = false) }
            }
        }
    }

    fun toggle(index: Int) = _state.update {
        if (it.downloading) it else it.copy(selected = if (index in it.selected) it.selected - index else it.selected + index)
    }

    fun selectAll(all: Boolean) = _state.update { st ->
        val post = st.post ?: return@update st
        st.copy(selected = if (all) post.items.indices.toSet() else emptySet())
    }

    fun clearPost() = _state.update {
        if (it.downloading) it else it.copy(post = null, selected = emptySet(), itemStates = emptyMap())
    }

    fun downloadSelected() {
        val s = _state.value
        val post = s.post ?: return
        if (s.downloading || s.selected.isEmpty()) return
        val indices = s.selected.sorted()
        viewModelScope.launch {
            _state.update { st ->
                st.copy(downloading = true, itemStates = st.itemStates + indices.associateWith { ItemState(DlStatus.Queued) })
            }
            var ok = 0
            var failed = 0
            indices.forEachIndexed { n, i ->
                val item = post.items[i]
                setItem(i, ItemState(DlStatus.Downloading))
                try {
                    val saved = c.downloads.save(post, item) { p -> setItem(i, ItemState(DlStatus.Downloading, p)) }
                    setItem(i, ItemState(DlStatus.Done, 1f))
                    c.history.add(
                        HistoryEntry(
                            uri = saved.uri.toString(),
                            name = saved.name,
                            mime = saved.mime,
                            owner = post.owner,
                            shortcode = item.fileKey ?: post.shortcode,
                            isVideo = item.isVideo,
                            time = System.currentTimeMillis(),
                        ),
                    )
                    ok++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    setItem(i, ItemState(DlStatus.Failed, error = e.message))
                    failed++
                }
                // Pausa corta entre archivos: sin ráfagas.
                if (n < indices.lastIndex) delay(Random.nextLong(350, 900))
            }
            _state.update { it.copy(downloading = false) }
            _messages.tryEmit(
                when {
                    failed == 0 -> "${files(ok)} al botín · Galería › Valefor"
                    ok == 0 -> "No se pudo descargar nada. Prueba otra vez en un rato."
                    else -> "$ok guardados, $failed fallaron"
                },
            )
        }
    }

    private fun setItem(i: Int, st: ItemState) = _state.update { it.copy(itemStates = it.itemStates + (i to st)) }

    fun onLoggedIn() {
        c.session.finishAdding()
        resetForAccount()
        viewModelScope.launch {
            profileAttemptAt = System.currentTimeMillis()
            runCatching { c.refreshProfile() }
            val name = c.session.profile.value?.displayName
            _messages.tryEmit(if (name != null) "Cuenta vinculada: $name" else "Cuenta vinculada")
            loadTray(force = true)
        }
    }

    // ---- Varias cuentas ----

    /** Pasa a otra cuenta vinculada sin repetir el login. */
    fun switchAccount(id: String) {
        if (id == c.session.activeId.value) return
        runAccountChange {
            val ok = c.switchAccount(id)
            val name = c.session.accounts.value.firstOrNull { it.id == id }?.label ?: "la cuenta"
            if (ok) {
                _messages.tryEmit("Ahora usas $name")
                afterAccountChange()
            } else {
                _messages.tryEmit("La sesión de $name caducó. Vuelve a entrar con ella.")
            }
        }
    }

    /** Guarda la sesión actual y deja el login libre para otra cuenta. [onReady] abre la pantalla de login. */
    fun addAccount(onReady: () -> Unit) {
        runAccountChange {
            c.startAddingAccount()
            onReady()
        }
    }

    /** Se salió del login sin entrar: vuelve la cuenta que había. */
    fun onLoginClosed() {
        runAccountChange {
            c.cancelAddingAccount()
            if (c.session.isLoggedIn()) afterAccountChange()
        }
    }

    /** Olvida una cuenta en este móvil. Si era la activa, pasa a la siguiente vinculada. */
    fun removeAccount(id: String) {
        runAccountChange {
            val name = c.session.accounts.value.firstOrNull { it.id == id }?.label ?: "La cuenta"
            val wasActive = id == c.session.activeId.value
            c.removeAccount(id)
            _messages.tryEmit("$name se quitó de este móvil.")
            if (wasActive) afterAccountChange()
        }
    }

    fun logout() {
        val id = c.session.activeId.value
        if (id != null) {
            removeAccount(id)
        } else {
            runAccountChange {
                c.logout()
                _messages.tryEmit("Sesión cerrada. Las cookies se borraron de este móvil.")
            }
        }
    }

    private fun runAccountChange(block: suspend () -> Unit) {
        if (_state.value.downloading) {
            _messages.tryEmit("Espera a que termine la descarga.")
            return
        }
        if (accountJob?.isActive == true) return
        summonJob?.cancel()
        trayJob?.cancel()
        resetForAccount()
        accountJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("No se pudo cambiar de cuenta: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Lo que se ve depende de la cuenta: bandeja y resultado se vacían al cambiar. */
    private fun resetForAccount() {
        trayAttemptAt = 0
        profileAttemptAt = 0
        _state.update {
            it.copy(
                tray = emptyList(), trayLoadedAt = 0, trayError = null, trayLoading = false,
                post = null, selected = emptySet(), itemStates = emptyMap(),
                loading = false, error = null, openingReel = null, loadingText = null,
            )
        }
    }

    private fun afterAccountChange() {
        loadTray(force = true)
        if (c.session.profile.value?.username == null) {
            profileAttemptAt = System.currentTimeMillis()
            viewModelScope.launch { runCatching { c.refreshProfile() } }
        }
    }

    fun setDelay(seconds: Int) {
        c.prefs.minDelaySec = seconds
    }

    fun setClipboardDetect(on: Boolean) {
        c.prefs.clipboardDetect = on
    }

    fun clearHistory() {
        c.history.clear()
        _messages.tryEmit("Historial vaciado. Los archivos siguen en la galería.")
    }

    companion object {
        private const val TRAY_TTL_MS = 5 * 60_000L
        private const val PROFILE_RETRY_MS = 10 * 60_000L

        fun files(n: Int) = if (n == 1) "1 archivo" else "$n archivos"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ValeforApp
                HomeViewModel(app.container)
            }
        }
    }
}
