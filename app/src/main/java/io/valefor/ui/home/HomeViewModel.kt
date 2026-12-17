package io.valefor.ui.home

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.valefor.AppContainer
import io.valefor.BuildConfig
import io.valefor.ValeforApp
import io.valefor.data.CreatorSuggestion
import io.valefor.data.DownloadCenter
import io.valefor.data.FbException
import io.valefor.data.FbLinks
import io.valefor.data.IgException
import io.valefor.data.IgLinks
import io.valefor.data.IgPost
import io.valefor.data.ItemState
import io.valefor.data.PlatformTab
import io.valefor.data.PostKind
import io.valefor.data.Release
import io.valefor.data.StoryReel
import io.valefor.data.StorySuggestions
import io.valefor.data.UpdateChecker
import io.valefor.data.XException
import io.valefor.data.XLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Estado de la descarga e instalación interna de una actualización de Valefor. */
sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState
    data class Downloading(val progress: Float, val detail: String?) : UpdateInstallState
    data object NeedsPermission : UpdateInstallState
    data class Error(val message: String) : UpdateInstallState
}

data class HomeUiState(
    val activeTab: PlatformTab = PlatformTab.Instagram,
    val input: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val post: IgPost? = null,
    val selected: Set<Int> = emptySet(),
    /** Estado de descarga de cada archivo del resultado, por índice. */
    val itemStates: Map<Int, ItemState> = emptyMap(),
    /** Algún archivo del resultado está en cola o bajando. */
    val downloading: Boolean = false,
    val clipboardSuggestion: String? = null,
    val tray: List<StoryReel> = emptyList(),
    val trayLoading: Boolean = false,
    val trayError: String? = null,
    val trayLoadedAt: Long = 0,
    /** Filtro de búsqueda de creador en las historias de Instagram. */
    val trayQuery: String = "",
    /** Cuentas buscadas manualmente en historias de Instagram (recordadas para sugerirlas). */
    val manualCreators: List<String> = emptyList(),
    /** Cuentas vistas antes en la bandeja de Instagram para autocompletar búsquedas. */
    val seenCreators: List<CreatorSuggestion> = emptyList(),
    /** Cuenta de la bandeja que se está abriendo (para marcar su círculo). */
    val openingReel: String? = null,
    /** Avance mientras se invoca, p. ej. "Historia 3 de 9…". */
    val loadingText: String? = null,
    /** Cuentas de la bandeja marcadas para bajar todas sus historias de golpe. */
    val bulkSelected: Set<String> = emptySet(),
    /** Avance de la descarga de historias en lote; null si no hay ninguna en marcha. */
    val bulkText: String? = null,
    /** Versión nueva disponible en GitHub (mantiene activa la alerta discreta). */
    val update: Release? = null,
    /** Muestra el aviso/notificación emergente de nueva versión; al cerrarlo queda la alerta discreta. */
    val showUpdateDialog: Boolean = false,
    /** Progreso o error de la descarga/instalación interna del APK. */
    val updateInstall: UpdateInstallState = UpdateInstallState.Idle,
    val checkingUpdates: Boolean = false,
    /** Avance de la revisión de novedades de tus favoritos; null si no hay ninguna en marcha. */
    val favCheckText: String? = null,
    /** Bandeja de historias activas de Facebook. */
    val fbTray: List<StoryReel> = emptyList(),
    val fbTrayLoading: Boolean = false,
    val fbTrayError: String? = null,
    /** Filtro de búsqueda de creador en las historias de Facebook. */
    val fbTrayQuery: String = "",
    val openingFbReel: String? = null,
    val fbBulkSelected: Set<String> = emptySet(),
    val fbBulkText: String? = null,
)

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(
        HomeUiState(
            activeTab = PlatformTab.fromKey(c.prefs.activeTab),
            manualCreators = StorySuggestions.decodeManual(c.prefs.manualStoryCreators),
            seenCreators = StorySuggestions.decodeSeen(c.prefs.seenStoryCreators),
        ),
    )
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    val loggedIn = c.session.loggedIn
    val profile = c.session.profile
    val accounts = c.session.accounts
    val activeAccount = c.session.activeId
    val history = c.history.entries
    val favorites = c.favorites.list

    // Facebook, en pruebas: cuentas aparte, mismo patrón que las de Instagram.
    val fbAccounts = c.facebook.accounts
    val activeFbAccount = c.facebook.activeId
    val facebookLoggedIn = c.facebook.loggedIn

    val xAccounts = c.x.accounts
    val activeXAccount = c.x.activeId
    val xLoggedIn = c.x.loggedIn

    /** Perfiles que hay que abrir (lo escucha la navegación). */
    private val _profileRequests = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val profileRequests: SharedFlow<String> = _profileRequests

    /** Petición de volver a la pantalla de pestañas (p. ej. al recibir un enlace compartido). */
    private val _homeRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val homeRequests: SharedFlow<Unit> = _homeRequests

    /** Intents del sistema que debe lanzar la Activity (instalador del APK, permiso o navegador). */
    private val _intents = MutableSharedFlow<Intent>(extraBufferCapacity = 2)
    val intents: SharedFlow<Intent> = _intents
    val prefs get() = c.prefs
    val userAgent get() = c.session.userAgent

    private var summonJob: Job? = null
    private var lastSummoned: String? = null
    private var trayAttemptAt = 0L
    private var profileAttemptAt = 0L
    private var trayJob: Job? = null
    private var accountJob: Job? = null
    private var bulkJob: Job? = null
    private var favJob: Job? = null
    private var fbAccountJob: Job? = null
    private var fbTrayAttemptAt = 0L
    private var fbTrayJob: Job? = null
    private var fbBulkJob: Job? = null
    private var xAccountJob: Job? = null
    private var lastUpdateCheckAt = 0L
    private var updateJob: Job? = null
    private var pendingApk: File? = null
    private var waitingInstallPermission = false

    init {
        // Una sola vez: lo descargado con la 0.2.0 pasa a DCIM/Valefor, donde la galería sí lo enseña.
        if (!c.prefs.galleryMigrated) {
            viewModelScope.launch {
                val moved = runCatching { c.downloads.migrateLegacy() }.getOrDefault(0)
                c.prefs.galleryMigrated = true
                if (moved > 0) _messages.tryEmit("${files(moved)} movidos a la galería › Valefor")
            }
        }
        // Restaura la alerta discreta si ya se conocía una versión nueva aún no instalada.
        var keepApkVersion: String? = null
        UpdateChecker.decode(c.prefs.cachedUpdate)?.let { cached ->
            if (UpdateChecker.isNewer(cached.version, BuildConfig.VERSION_NAME)) {
                keepApkVersion = cached.version
                if (c.prefs.updateCheck) {
                    _state.update {
                        it.copy(
                            update = cached,
                            showUpdateDialog = cached.version != c.prefs.notifiedUpdateVersion,
                        )
                    }
                }
            } else {
                c.prefs.cachedUpdate = null
                c.prefs.notifiedUpdateVersion = null
            }
        }
        viewModelScope.launch(Dispatchers.IO) { c.updater.cleanupOld(keepVersion = keepApkVersion) }
        // La cola de descargas vive fuera de esta pantalla: aquí solo se refleja.
        viewModelScope.launch { c.downloadCenter.states.collect { refreshItemStates() } }
        viewModelScope.launch { c.downloadCenter.messages.collect { _messages.tryEmit(it) } }
        checkUpdates()
    }

    fun isLoggedInNow() = c.session.isLoggedIn()

    /** Cambia a una pestaña de plataforma y carga solo sus datos bajo demanda. */
    fun selectTab(tab: PlatformTab) {
        if (_state.value.activeTab != tab) {
            c.prefs.activeTab = tab.key
            _state.update { it.copy(activeTab = tab, error = null) }
        }
        loadForTab(tab)
    }

    fun onResume() {
        loadForTab(_state.value.activeTab)
        resumePendingInstallIfAllowed()
        checkUpdates()
    }

    /** Carga perezosa: solo toca la red y la sesión de la plataforma que el usuario tiene abierta. */
    private fun loadForTab(tab: PlatformTab) {
        when (tab) {
            PlatformTab.Instagram -> {
                c.session.refresh()
                loadTray()
                // Si la cuenta está vinculada pero aún no sabemos el @usuario, reintentar como mucho cada 10 min.
                val now = System.currentTimeMillis()
                if (c.session.isLoggedIn() && c.session.profile.value?.username == null && now - profileAttemptAt > PROFILE_RETRY_MS) {
                    profileAttemptAt = now
                    viewModelScope.launch { runCatching { c.refreshProfile() } }
                }
            }
            PlatformTab.Facebook -> {
                c.facebook.refresh()
                loadFbTray()
            }
            PlatformTab.X -> {
                c.x.refresh()
                fetchXProfileIfMissing()
            }
            PlatformTab.WhatsApp, PlatformTab.Telegram -> Unit
        }
    }

    fun onInput(text: String) = _state.update { it.copy(input = text, error = null) }

    /** Texto compartido desde Instagram, Facebook o X ("Compartir" -> Valefor). Detecta la plataforma y abre su pestaña. */
    fun onShared(text: String) {
        val url = IgLinks.findUrl(text) ?: FbLinks.findUrl(text) ?: XLinks.findUrl(text)
        if (url == null) {
            val msg = "Lo compartido no contiene un enlace de Instagram, Facebook ni X."
            _state.update { it.copy(error = msg) }
            _messages.tryEmit(msg)
            return
        }
        PlatformTab.forLink(url)?.let(::selectTab)
        _homeRequests.tryEmit(Unit)
        _state.update { it.copy(input = url, clipboardSuggestion = null) }
        summon(url, autoDownload = c.prefs.quickShare)
    }

    fun pasteAndSummon(text: String) {
        val url = IgLinks.findUrl(text) ?: FbLinks.findUrl(text) ?: XLinks.findUrl(text) ?: text.trim()
        _state.update { it.copy(input = url, error = null) }
        summon(url)
    }

    /** Enlace copiado detectado al volver a la app. Solo se propone una vez por enlace. */
    fun onClipboard(text: String) {
        val url = IgLinks.findUrl(text) ?: FbLinks.findUrl(text) ?: XLinks.findUrl(text) ?: return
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

    /** Acepta enlaces de Instagram, Facebook y X (Twitter), y @usuario de Instagram. Cambia a su pestaña automáticamente. */
    fun summon(raw: String = _state.value.input, autoDownload: Boolean = false) {
        val input = IgLinks.findUrl(raw) ?: FbLinks.findUrl(raw) ?: XLinks.findUrl(raw) ?: raw.trim()
        if (input.isBlank()) return
        PlatformTab.forLink(input)?.let(::selectTab)
        if (XLinks.matches(input)) {
            fetch {
                val post = c.xClient.fetch(input)
                lastSummoned = input
                show(post, post.items.indices.toSet())
                if (autoDownload) downloadSelected()
            }
            return
        }
        if (FbLinks.matches(input)) {
            fetch {
                val res = c.facebookClient.fetch(input)
                lastSummoned = input
                if (res.post.kind == PostKind.Stories) {
                    showStories(res.post, res.selectedId)
                } else {
                    show(res.post, res.post.items.indices.toSet())
                }
                if (autoDownload) downloadSelected()
            }
            return
        }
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
                    val post = c.stories.storiesForLink(
                        username = link.username,
                        storyPk = link.storyPk,
                        cachedTray = _state.value.tray,
                        refreshTray = ::refreshTrayNow,
                        onProgress = ::progress,
                    )
                    if (post.items.isNotEmpty() && post.owner != "instagram") {
                        rememberManualCreator(post.owner)
                    }
                    showStories(post, link.storyPk)
                }
                is IgLinks.Link.Highlight -> {
                    lastSummoned = input
                    showStories(c.stories.highlight(link.id), null)
                }
                is IgLinks.Link.Profile -> {
                    lastSummoned = input
                    rememberManualCreator(link.username)
                    _profileRequests.tryEmit(link.username)
                    return@fetch
                }
                else -> {
                    fail("No reconozco eso. Pega un enlace de post, reel, carrusel, historia o perfil, o escribe @usuario.")
                    return@fetch
                }
            }
            if (autoDownload) downloadSelected()
        }
    }

    /** Abre el perfil de una cuenta (12 últimas publicaciones). */
    fun requestProfile(username: String) {
        val clean = username.removePrefix("@")
        rememberManualCreator(clean)
        _profileRequests.tryEmit(clean)
    }

    /** Una publicación abierta desde un perfil o tus guardados, para elegir sus archivos sueltos. */
    fun showPost(post: IgPost) {
        summonJob?.cancel()
        selectTab(PlatformTab.forPost(post))
        _state.update { it.copy(error = null, loading = false) }
        show(post, post.items.indices.toSet())
    }

    /** La cuenta tiene historias activas en tu bandeja. */
    fun hasStories(username: String): Boolean = _state.value.tray.any { it.username.equals(username, ignoreCase = true) }

    /** Historias de una cuenta: usa la bandeja si está ahí, o consulta directamente Instagram si quedó fuera de los 120. */
    fun openStoriesOf(username: String) {
        val clean = username.trim().removePrefix("@").trim()
        if (clean.isEmpty()) return
        val reel = _state.value.tray.firstOrNull { it.username.equals(clean, ignoreCase = true) }
        if (reel != null) openReel(reel) else openDirectStories(clean)
    }

    /** Busca directamente las historias activas de @usuario aunque no figure en los 120 de la bandeja. */
    fun openDirectStories(username: String) {
        val clean = StorySuggestions.cleanUsername(username) ?: return
        rememberManualCreator(clean)
        summon("https://www.instagram.com/stories/$clean/")
    }

    fun forgetManualCreator(username: String) {
        val next = StorySuggestions.forgetManual(_state.value.manualCreators, username)
        c.prefs.manualStoryCreators = StorySuggestions.encodeManual(next)
        _state.update { it.copy(manualCreators = next) }
    }

    private fun rememberManualCreator(username: String) {
        val clean = StorySuggestions.cleanUsername(username) ?: return
        val next = StorySuggestions.rememberManual(_state.value.manualCreators, clean)
        if (next != _state.value.manualCreators) {
            c.prefs.manualStoryCreators = StorySuggestions.encodeManual(next)
            _state.update { it.copy(manualCreators = next) }
        }
    }

    private fun recordSeenTray(tray: List<StoryReel>) {
        if (tray.isEmpty()) return
        val next = StorySuggestions.mergeSeen(_state.value.seenCreators, tray)
        if (next != _state.value.seenCreators) {
            c.prefs.seenStoryCreators = StorySuggestions.encodeSeen(next)
            _state.update { it.copy(seenCreators = next) }
        }
    }

    // ---- Favoritos ----

    /**
     * Mira si tus favoritos publicaron algo desde la última vez que abriste su perfil. Una petición por
     * cuenta, con las pausas de siempre; se para si Instagram frena.
     */
    fun checkFavorites() {
        val favs = c.favorites.list.value
        if (favs.isEmpty() || favJob?.isActive == true) return
        favJob = viewModelScope.launch {
            var withNews = 0
            try {
                favs.forEachIndexed { i, f ->
                    _state.update { it.copy(favCheckText = "Revisando ${i + 1} de ${favs.size} · @${f.username}") }
                    try {
                        val page = c.feeds.profile(f.username)
                        val newest = page.posts.maxOfOrNull { it.takenAt } ?: 0
                        page.user?.let { c.favorites.known(it, newest) }
                        if (c.favorites.get(f.username)?.hasNew == true) withNews++
                    } catch (e: IgException.RateLimited) {
                        throw e
                    } catch (e: IgException.SessionExpired) {
                        throw e
                    } catch (e: IgException) {
                        _messages.tryEmit("@${f.username}: ${e.message}")
                    }
                }
                _messages.tryEmit(
                    when (withNews) {
                        0 -> "Tus favoritos no han publicado nada nuevo."
                        1 -> "1 favorito tiene publicaciones nuevas."
                        else -> "$withNews favoritos tienen publicaciones nuevas."
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IgException) {
                onIgError(e)
                _messages.tryEmit(e.message ?: "Se cortó la revisión")
            } finally {
                _state.update { it.copy(favCheckText = null) }
            }
        }
    }

    fun removeFavorite(username: String) {
        c.favorites.remove(username)
        _messages.tryEmit("@$username ya no está en favoritos")
    }

    /** Abre las historias de una cuenta de la bandeja. */
    fun openReel(reel: StoryReel) {
        selectTab(PlatformTab.Instagram)
        _state.update { it.copy(openingReel = reel.userId) }
        fetch { showStories(c.stories.reelStories(reel, ::progress), null) }
    }

    private fun progress(done: Int, total: Int) {
        if (total > 1 && done < total) _state.update { it.copy(loadingText = "Historia ${done + 1} de $total…") }
    }

    /** Pide la bandeja fresca a Instagram y actualiza el estado en pantalla. */
    private suspend fun refreshTrayNow(): List<StoryReel> {
        val tray = c.stories.tray()
        trayAttemptAt = System.currentTimeMillis()
        val ids = tray.map { it.userId }.toSet()
        _state.update {
            it.copy(
                tray = tray,
                trayLoadedAt = System.currentTimeMillis(),
                trayError = null,
                bulkSelected = it.bulkSelected intersect ids,
            )
        }
        recordSeenTray(tray)
        return tray
    }

    private fun fetch(block: suspend () -> Unit) {
        summonJob?.cancel()
        summonJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IgException) {
                onIgError(e)
                fail(e.message)
            } catch (e: FbException) {
                if (e is FbException.NeedsLogin && c.facebook.isLoggedIn()) c.facebook.markExpired()
                fail(e.message)
            } catch (e: XException) {
                fail(e.message)
            } catch (e: Exception) {
                fail("Algo falló: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _state.update { it.copy(loading = false, openingReel = null, openingFbReel = null, loadingText = null) }
            }
        }
    }

    /** Si Instagram rechaza la sesión, la cuenta queda marcada para pedir que se vuelva a entrar. */
    private fun onIgError(e: IgException) {
        if (e is IgException.SessionExpired) c.session.markExpired()
    }

    private fun show(post: IgPost, selected: Set<Int>) {
        _state.update { it.copy(loading = false, post = post, selected = selected) }
        refreshItemStates()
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
        val match = storyPk?.let { pk ->
            post.items.filter { it.id == pk || it.id?.substringBefore('_') == pk }.map { it.index }.toSet()
        }.orEmpty()
        if (storyPk != null && match.isEmpty()) {
            _messages.tryEmit("Esa historia ya caducó (duran 24 h). Te muestro las que siguen activas.")
        }
        show(post, match.ifEmpty { post.items.indices.toSet() })
    }

    private fun fail(message: String?) {
        val msg = message ?: "Error desconocido"
        _state.update { it.copy(loading = false, error = msg) }
        // En WhatsApp o Telegram no está la tarjeta de Invocar a la vista: avisar por snackbar.
        val tab = _state.value.activeTab
        if (tab == PlatformTab.WhatsApp || tab == PlatformTab.Telegram) _messages.tryEmit(msg)
    }

    /** Bandeja de historias. Se recarga como mucho cada 5 minutos salvo que se pida. */
    fun loadTray(force: Boolean = false) {
        if (!c.session.isLoggedIn()) {
            _state.update { it.copy(tray = emptyList(), trayError = null, trayLoadedAt = 0, bulkSelected = emptySet()) }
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
                val ids = tray.map { it.userId }.toSet()
                _state.update { it.copy(tray = tray, trayLoadedAt = System.currentTimeMillis(), bulkSelected = it.bulkSelected intersect ids) }
                recordSeenTray(tray)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is IgException) onIgError(e)
                _state.update { it.copy(trayError = e.message ?: "No se pudo cargar la bandeja") }
            } finally {
                _state.update { it.copy(trayLoading = false) }
            }
        }
    }

    // ---- Historias de varias cuentas de golpe ----

    fun onTrayQuery(query: String) = _state.update { it.copy(trayQuery = query) }

    /** Pulsación larga en un círculo: entra o sale de la selección. */
    fun toggleBulk(reel: StoryReel) = _state.update {
        if (it.bulkText != null) it
        else it.copy(bulkSelected = if (reel.userId in it.bulkSelected) it.bulkSelected - reel.userId else it.bulkSelected + reel.userId)
    }

    fun clearBulk() = _state.update { if (it.bulkText != null) it else it.copy(bulkSelected = emptySet()) }

    /** Pide las historias de cada cuenta marcada (con las pausas de siempre) y las pone todas en la cola. */
    fun downloadBulk() {
        val s = _state.value
        val reels = s.tray.filter { it.userId in s.bulkSelected }
        if (reels.isEmpty() || bulkJob?.isActive == true) return
        bulkJob = viewModelScope.launch {
            var queued = 0
            var accounts = 0
            try {
                reels.forEachIndexed { i, reel ->
                    val head = "Cuenta ${i + 1} de ${reels.size} · @${reel.username}"
                    _state.update { it.copy(bulkText = head) }
                    try {
                        val post = c.stories.reelStories(reel) { d, t ->
                            if (t > 1 && d < t) _state.update { it.copy(bulkText = "$head · historia ${d + 1} de $t") }
                        }
                        if (post.items.isNotEmpty()) {
                            queued += c.downloadCenter.enqueue(post, post.items.indices)
                            accounts++
                        }
                    } catch (e: IgException.RateLimited) {
                        throw e
                    } catch (e: IgException.SessionExpired) {
                        throw e
                    } catch (e: IgException) {
                        _messages.tryEmit("@${reel.username}: ${e.message}")
                    }
                }
                _messages.tryEmit(
                    if (queued == 0) "No había historias nuevas que bajar."
                    else "${files(queued)} de $accounts ${if (accounts == 1) "cuenta" else "cuentas"} en camino al botín",
                )
                _state.update { it.copy(bulkSelected = emptySet()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IgException) {
                onIgError(e)
                _messages.tryEmit(e.message ?: "Se cortó la descarga en lote")
            } finally {
                _state.update { it.copy(bulkText = null) }
            }
        }
    }

    // ---- Selección y descarga del resultado ----

    fun toggle(index: Int) = _state.update {
        val st = it.itemStates[index]
        if (st?.active == true) it else it.copy(selected = if (index in it.selected) it.selected - index else it.selected + index)
    }

    fun selectAll(all: Boolean) = _state.update { st ->
        val post = st.post ?: return@update st
        st.copy(selected = if (all) post.items.indices.toSet() else emptySet())
    }

    fun clearPost() = _state.update { it.copy(post = null, selected = emptySet(), itemStates = emptyMap(), downloading = false) }

    /** Pone lo elegido en la cola de descargas. Sigue aunque salgas de la app. */
    fun downloadSelected() {
        val s = _state.value
        val post = s.post ?: return
        if (s.selected.isEmpty()) return
        val n = c.downloadCenter.enqueue(post, s.selected)
        if (n == 0) _messages.tryEmit("Eso ya está en camino.")
    }

    private fun refreshItemStates() {
        val all = c.downloadCenter.states.value
        _state.update { st ->
            val post = st.post ?: return@update st.copy(itemStates = emptyMap(), downloading = false)
            val mine = post.items.indices.mapNotNull { i -> all[c.downloadCenter.key(post, i)]?.let { i to it } }.toMap()
            st.copy(itemStates = mine, downloading = mine.values.any { it.active })
        }
    }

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

    // ---- Facebook, en pruebas: cuentas aparte, no tocan el estado de Instagram ----

    fun isFacebookLoggedIn() = c.facebook.isLoggedIn()

    /** Entró en Facebook dentro del navegador interno: guarda la cuenta. */
    fun onFacebookLoggedIn() {
        c.facebook.refresh()
        resetFbTray()
        val name = c.facebook.accounts.value.firstOrNull { it.id == c.facebook.activeId.value }?.label
        _messages.tryEmit(if (name != null) "Cuenta de Facebook vinculada: $name" else "Cuenta de Facebook vinculada")
        loadFbTray(force = true)
    }

    fun switchFbAccount(id: String) {
        if (id == c.facebook.activeId.value) return
        runFbAccountChange {
            resetFbTray()
            val ok = c.switchFbAccount(id)
            val name = c.facebook.accounts.value.firstOrNull { it.id == id }?.label ?: "la cuenta"
            _messages.tryEmit(if (ok) "Ahora usas $name en Facebook" else "La sesión de $name caducó. Vuelve a entrar con ella.")
            if (ok) loadFbTray(force = true)
        }
    }

    /** Bandeja de historias de Facebook. Se recarga como mucho cada 5 minutos salvo que se pida. */
    fun loadFbTray(force: Boolean = false) {
        if (!c.facebook.isLoggedIn()) {
            _state.update { it.copy(fbTray = emptyList(), fbTrayError = null, fbBulkSelected = emptySet()) }
            return
        }
        val s = _state.value
        if (s.fbTrayLoading) return
        if (!force && fbTrayAttemptAt != 0L && System.currentTimeMillis() - fbTrayAttemptAt < TRAY_TTL_MS) return
        fbTrayAttemptAt = System.currentTimeMillis()
        fbTrayJob = viewModelScope.launch {
            _state.update { it.copy(fbTrayLoading = true, fbTrayError = null) }
            try {
                val tray = c.facebookClient.tray()
                val ids = tray.map { it.userId }.toSet()
                _state.update { it.copy(fbTray = tray, fbBulkSelected = it.fbBulkSelected intersect ids) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is FbException.NeedsLogin && c.facebook.isLoggedIn()) c.facebook.markExpired()
                _state.update { it.copy(fbTrayError = e.message ?: "No se pudo cargar la bandeja de Facebook") }
            } finally {
                _state.update { it.copy(fbTrayLoading = false) }
            }
        }
    }

    /** Abre las historias de una cuenta de la bandeja de Facebook. */
    fun openFbReel(reel: StoryReel) {
        selectTab(PlatformTab.Facebook)
        _state.update { it.copy(openingFbReel = reel.userId) }
        fetch { showStories(c.facebookClient.reelStories(reel), null) }
    }

    fun onFbTrayQuery(query: String) = _state.update { it.copy(fbTrayQuery = query) }

    fun toggleFbBulk(reel: StoryReel) = _state.update {
        if (it.fbBulkText != null) it
        else it.copy(fbBulkSelected = if (reel.userId in it.fbBulkSelected) it.fbBulkSelected - reel.userId else it.fbBulkSelected + reel.userId)
    }

    fun clearFbBulk() = _state.update { if (it.fbBulkText != null) it else it.copy(fbBulkSelected = emptySet()) }

    fun downloadFbBulk() {
        val s = _state.value
        val reels = s.fbTray.filter { it.userId in s.fbBulkSelected }
        if (reels.isEmpty() || fbBulkJob?.isActive == true) return
        fbBulkJob = viewModelScope.launch {
            var queued = 0
            var accounts = 0
            try {
                reels.forEachIndexed { i, reel ->
                    _state.update { it.copy(fbBulkText = "Cuenta ${i + 1} de ${reels.size} · ${reel.username}") }
                    try {
                        val post = c.facebookClient.reelStories(reel)
                        if (post.items.isNotEmpty()) {
                            queued += c.downloadCenter.enqueue(post, post.items.indices)
                            accounts++
                        }
                    } catch (e: FbException.NeedsLogin) {
                        throw e
                    } catch (e: FbException) {
                        _messages.tryEmit("${reel.username}: ${e.message}")
                    }
                }
                _messages.tryEmit(
                    if (queued == 0) "No había historias nuevas que bajar."
                    else "${files(queued)} de $accounts ${if (accounts == 1) "cuenta" else "cuentas"} en camino al botín",
                )
                _state.update { it.copy(fbBulkSelected = emptySet()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FbException) {
                if (e is FbException.NeedsLogin && c.facebook.isLoggedIn()) c.facebook.markExpired()
                _messages.tryEmit(e.message ?: "Se cortó la descarga en lote")
            } finally {
                _state.update { it.copy(fbBulkText = null) }
            }
        }
    }

    private fun resetFbTray() {
        fbTrayJob?.cancel()
        fbBulkJob?.cancel()
        fbTrayAttemptAt = 0
        _state.update {
            it.copy(
                fbTray = emptyList(), fbTrayLoading = false, fbTrayError = null, fbTrayQuery = "",
                openingFbReel = null, fbBulkSelected = emptySet(), fbBulkText = null,
            )
        }
    }

    /** Guarda la cuenta de Facebook actual y deja el navegador libre para otra. [onReady] abre su login. */
    fun addFbAccount(onReady: () -> Unit) {
        runFbAccountChange {
            c.startAddingFbAccount()
            onReady()
        }
    }

    /** Se salió del login de Facebook sin entrar: vuelve la cuenta que había. */
    fun onFacebookLoginClosed() {
        runFbAccountChange { c.cancelAddingFbAccount() }
    }

    /** Olvida una cuenta de Facebook en este móvil. No toca Instagram. */
    fun removeFbAccount(id: String) {
        runFbAccountChange {
            val name = c.facebook.accounts.value.firstOrNull { it.id == id }?.label ?: "La cuenta"
            val wasActive = id == c.facebook.activeId.value
            if (wasActive) resetFbTray()
            c.removeFbAccount(id)
            _messages.tryEmit("$name se quitó de este móvil.")
            if (wasActive && c.facebook.isLoggedIn()) loadFbTray(force = true)
        }
    }

    private fun runFbAccountChange(block: suspend () -> Unit) {
        if (fbAccountJob?.isActive == true) return
        fbAccountJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("No se pudo cambiar de cuenta de Facebook: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    // ---- X (antes Twitter): sesión opcional multicuenta ----

    fun isXLoggedIn() = c.x.isLoggedIn()

    fun onXLoggedIn() {
        c.x.refresh()
        val name = c.x.accounts.value.firstOrNull { it.id == c.x.activeId.value }?.label
        _messages.tryEmit(if (name != null) "Cuenta de X vinculada: $name" else "Cuenta de X vinculada")
        fetchXProfileIfMissing()
    }

    fun switchXAccount(id: String) {
        if (id == c.x.activeId.value) return
        runXAccountChange {
            val ok = c.switchXAccount(id)
            val name = c.x.accounts.value.firstOrNull { it.id == id }?.label ?: "la cuenta"
            _messages.tryEmit(if (ok) "Ahora usas $name en X" else "La sesión de $name caducó. Vuelve a entrar con ella.")
            if (ok) fetchXProfileIfMissing()
        }
    }

    fun addXAccount(onReady: () -> Unit) {
        runXAccountChange {
            c.startAddingXAccount()
            onReady()
        }
    }

    fun onXLoginClosed() {
        runXAccountChange { c.cancelAddingXAccount() }
    }

    fun removeXAccount(id: String) {
        runXAccountChange {
            val name = c.x.accounts.value.firstOrNull { it.id == id }?.label ?: "La cuenta"
            c.removeXAccount(id)
            _messages.tryEmit("$name se quitó de este móvil.")
        }
    }

    private fun fetchXProfileIfMissing() {
        val id = c.x.activeId.value ?: return
        val account = c.x.accounts.value.firstOrNull { it.id == id } ?: return
        if (account.username != null && account.picUrl != null) return
        viewModelScope.launch {
            val (user, full, pic) = runCatching { c.xClient.fetchOwnProfile() }.getOrDefault(Triple(null, null, null))
            c.x.updateProfile(id, user, full, pic)
        }
    }

    private fun runXAccountChange(block: suspend () -> Unit) {
        if (xAccountJob?.isActive == true) return
        xAccountJob = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("No se pudo cambiar de cuenta de X: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun runAccountChange(block: suspend () -> Unit) {
        if (accountJob?.isActive == true) return
        summonJob?.cancel()
        trayJob?.cancel()
        bulkJob?.cancel()
        favJob?.cancel()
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

    /** Lo que se ve depende de la cuenta: bandeja y resultado se vacían al cambiar. Las descargas siguen. */
    private fun resetForAccount() {
        trayAttemptAt = 0
        profileAttemptAt = 0
        _state.update {
            it.copy(
                tray = emptyList(), trayLoadedAt = 0, trayError = null, trayLoading = false, trayQuery = "",
                post = null, selected = emptySet(), itemStates = emptyMap(), downloading = false,
                loading = false, error = null, openingReel = null, loadingText = null,
                bulkSelected = emptySet(), bulkText = null, favCheckText = null,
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

    // ---- Actualizaciones ----

    /**
     * Comprueba en GitHub si hay versión nueva: siempre al abrir la app, al volver si pasaron al menos
     * 5 minutos, o bajo demanda desde Ajustes. La primera vez que detecta una versión nueva notifica con
     * un aviso y, al cerrarlo, deja una alerta discreta visible hasta instalarla.
     */
    fun checkUpdates(force: Boolean = false) {
        if (!force && !c.prefs.updateCheck) return
        if (_state.value.checkingUpdates) return
        val now = System.currentTimeMillis()
        if (!force && lastUpdateCheckAt != 0L && now - lastUpdateCheckAt < UPDATE_RESUME_TTL_MS) return
        lastUpdateCheckAt = now
        viewModelScope.launch {
            _state.update { it.copy(checkingUpdates = true) }
            try {
                val latest = c.updates.latest()
                if (latest != null) c.prefs.lastUpdateCheck = now
                val newer = latest?.takeIf { UpdateChecker.isNewer(it.version, BuildConfig.VERSION_NAME) }
                when {
                    newer != null -> {
                        c.prefs.cachedUpdate = UpdateChecker.encode(newer)
                        val notifyNow = !force && newer.version != c.prefs.notifiedUpdateVersion
                        _state.update {
                            it.copy(
                                update = newer,
                                showUpdateDialog = if (notifyNow) true else it.showUpdateDialog,
                            )
                        }
                    }
                    latest != null -> {
                        c.prefs.cachedUpdate = null
                        c.prefs.notifiedUpdateVersion = null
                        _state.update { it.copy(update = null, showUpdateDialog = false) }
                    }
                }
                if (force) {
                    _messages.tryEmit(
                        when {
                            latest == null -> "No pude consultar GitHub, o aún no hay versiones publicadas."
                            newer == null -> "Tienes la última versión (${BuildConfig.VERSION_NAME.substringBefore('-')})."
                            else -> "Hay una versión nueva: v${newer.version}"
                        },
                    )
                }
            } finally {
                _state.update { it.copy(checkingUpdates = false) }
            }
        }
    }

    fun openUpdateDialog() {
        if (_state.value.update != null) _state.update { it.copy(showUpdateDialog = true) }
    }

    /** Cierra la notificación inicial pero deja la alerta discreta de nueva versión visible. */
    fun dismissUpdateDialog() {
        _state.value.update?.let { c.prefs.notifiedUpdateVersion = it.version }
        _state.update {
            val nextInstall = if (it.updateInstall is UpdateInstallState.Downloading) it.updateInstall else UpdateInstallState.Idle
            it.copy(showUpdateDialog = false, updateInstall = nextInstall)
        }
    }

    /**
     * Descarga el APK de la nueva versión dentro de la propia app y lanza directamente el instalador
     * del sistema encima de Valefor. Si falta el permiso de orígenes desconocidos, abre el ajuste de
     * Android y, al volver atrás, lanza la instalación automáticamente.
     */
    fun installUpdate() {
        val release = _state.value.update ?: return
        c.prefs.notifiedUpdateVersion = release.version
        if (!release.hasDirectApk) {
            _state.update { it.copy(showUpdateDialog = false) }
            _intents.tryEmit(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        if (updateJob?.isActive == true) {
            _state.update { it.copy(showUpdateDialog = true) }
            return
        }
        updateJob = viewModelScope.launch {
            try {
                val ready = c.updater.existingApk(release.version) ?: run {
                    _state.update {
                        it.copy(
                            updateInstall = UpdateInstallState.Downloading(0f, "Conectando…"),
                            showUpdateDialog = true,
                        )
                    }
                    c.updater.download(release) { progress, detail ->
                        _state.update { it.copy(updateInstall = UpdateInstallState.Downloading(progress, detail)) }
                    }
                }
                pendingApk = ready
                launchApkInstaller(ready)
            } catch (e: CancellationException) {
                _state.update { it.copy(updateInstall = UpdateInstallState.Idle) }
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "No se pudo descargar la actualización."
                _state.update { it.copy(updateInstall = UpdateInstallState.Error(msg), showUpdateDialog = true) }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateJob?.cancel()
        waitingInstallPermission = false
        _state.update { it.copy(updateInstall = UpdateInstallState.Idle) }
    }

    private fun launchApkInstaller(apk: File) {
        if (c.updater.canInstall()) {
            waitingInstallPermission = false
            _state.update { it.copy(updateInstall = UpdateInstallState.Idle, showUpdateDialog = false) }
            _intents.tryEmit(c.updater.installIntent(apk))
        } else {
            waitingInstallPermission = true
            _state.update { it.copy(updateInstall = UpdateInstallState.NeedsPermission, showUpdateDialog = true) }
            _messages.tryEmit("Activa «Permitir desde esta fuente» y vuelve atrás para instalar.")
            _intents.tryEmit(c.updater.unknownSourcesIntent())
        }
    }

    private fun resumePendingInstallIfAllowed() {
        if (!waitingInstallPermission) return
        waitingInstallPermission = false
        val apk = pendingApk?.takeIf { it.exists() } ?: return
        if (c.updater.canInstall()) {
            _state.update { it.copy(updateInstall = UpdateInstallState.Idle, showUpdateDialog = false) }
            _intents.tryEmit(c.updater.installIntent(apk))
        } else {
            _state.update { it.copy(updateInstall = UpdateInstallState.NeedsPermission, showUpdateDialog = true) }
        }
    }

    fun setUpdateCheck(on: Boolean) {
        c.prefs.updateCheck = on
        if (on) {
            lastUpdateCheckAt = 0L
            val cached = UpdateChecker.decode(c.prefs.cachedUpdate)
                ?.takeIf { UpdateChecker.isNewer(it.version, BuildConfig.VERSION_NAME) }
            if (cached != null) _state.update { it.copy(update = cached) }
            checkUpdates()
        } else {
            _state.update { it.copy(update = null, showUpdateDialog = false) }
        }
    }

    // ---- Ajustes ----

    fun setDelay(seconds: Int) {
        c.prefs.minDelaySec = seconds
    }

    fun setClipboardDetect(on: Boolean) {
        c.prefs.clipboardDetect = on
    }

    fun setHistoryLimit(n: Int) {
        c.prefs.historyLimit = n
        c.history.trim()
    }

    fun clearHistory() {
        c.history.clear()
        _messages.tryEmit("Historial vaciado. Los archivos siguen en la galería.")
    }

    companion object {
        private const val TRAY_TTL_MS = 5 * 60_000L
        private const val PROFILE_RETRY_MS = 10 * 60_000L
        private const val UPDATE_RESUME_TTL_MS = 5 * 60_000L

        fun files(n: Int) = DownloadCenter.files(n)

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ValeforApp
                HomeViewModel(app.container)
            }
        }
    }
}
