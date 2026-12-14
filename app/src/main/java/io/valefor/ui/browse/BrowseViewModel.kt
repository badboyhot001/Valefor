package io.valefor.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.valefor.AppContainer
import io.valefor.ValeforApp
import io.valefor.data.DlStatus
import io.valefor.data.DownloadCenter
import io.valefor.data.IgException
import io.valefor.data.IgPost
import io.valefor.data.IgUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BrowseMode { Profile, Saved }

/** Cómo va una publicación de la cuadrícula: en cola, bajando, ya en el botín o con fallo. */
enum class PostMark { Queued, Downloading, Done, Failed }

data class BrowseUiState(
    val mode: BrowseMode = BrowseMode.Profile,
    val username: String? = null,
    val user: IgUser? = null,
    val posts: List<IgPost> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val nextMaxId: String? = null,
    /** Códigos (shortcode) de las publicaciones marcadas. */
    val selected: Set<String> = emptySet(),
    val marks: Map<String, PostMark> = emptyMap(),
    /** Publicaciones posteriores a esto (segundos) llevan la etiqueta "Nuevo". 0 = ninguna. */
    val newSince: Long = 0,
    val favorite: Boolean = false,
)

/** Perfil de una cuenta (12 últimas publicaciones) y tus guardados, con selección y descarga en lote. */
class BrowseViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(BrowseUiState())
    val state: StateFlow<BrowseUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private var job: Job? = null
    /** Cuenta con la que se cargó lo que se ve: al cambiar de cuenta, se vuelve a pedir. */
    private var loadedFor: String? = null

    init {
        viewModelScope.launch { c.downloadCenter.states.collect { refreshMarks() } }
        viewModelScope.launch { c.history.entries.collect { refreshMarks() } }
        viewModelScope.launch { c.favorites.list.collect { list -> _state.update { s -> s.copy(favorite = s.username != null && list.any { it.username.equals(s.username, true) }) } } }
    }

    fun openProfile(username: String, force: Boolean = false) {
        val name = username.trim().removePrefix("@")
        val s = _state.value
        // Volver al mismo perfil recién cargado no repite la petición.
        if (!force && sameAccount() && s.mode == BrowseMode.Profile && s.username.equals(name, true) && (s.user != null || s.loading)) return
        loadedFor = c.session.activeId.value
        _state.value = BrowseUiState(mode = BrowseMode.Profile, username = name, favorite = c.favorites.get(name) != null)
        load {
            val page = c.feeds.profile(name)
            val user = page.user
            val newest = page.posts.maxOfOrNull { it.takenAt } ?: 0
            val fav = user?.let { c.favorites.get(it.username) }
            // Lo publicado desde la última vez que lo viste se marca como nuevo.
            val since = fav?.newestSeen?.takeIf { it > 0 } ?: 0
            if (user != null && fav != null) c.favorites.seen(user, newest)
            _state.update { it.copy(user = user, username = user?.username ?: name, posts = page.posts, newSince = since) }
        }
    }

    fun openSaved(force: Boolean = false) {
        val s = _state.value
        if (!force && sameAccount() && s.mode == BrowseMode.Saved && (s.posts.isNotEmpty() || s.loading)) return
        loadedFor = c.session.activeId.value
        _state.value = BrowseUiState(mode = BrowseMode.Saved)
        load {
            val page = c.feeds.saved()
            _state.update { it.copy(posts = page.posts, nextMaxId = page.nextMaxId) }
        }
    }

    private fun sameAccount() = loadedFor == c.session.activeId.value

    fun reload() {
        val s = _state.value
        when (s.mode) {
            BrowseMode.Profile -> s.username?.let { openProfile(it, force = true) }
            BrowseMode.Saved -> openSaved(force = true)
        }
    }

    /** Siguiente tanda de guardados. */
    fun loadMore() {
        val s = _state.value
        val next = s.nextMaxId ?: return
        if (s.mode != BrowseMode.Saved || s.loadingMore || job?.isActive == true) return
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            try {
                val page = c.feeds.saved(next)
                _state.update { st ->
                    val known = st.posts.map { it.shortcode }.toSet()
                    st.copy(posts = st.posts + page.posts.filter { it.shortcode !in known }, nextMaxId = page.nextMaxId)
                }
                refreshMarks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is IgException.SessionExpired) c.session.markExpired()
                _messages.tryEmit(e.message ?: "No se pudo cargar más")
            } finally {
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    private fun load(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                block()
                refreshMarks()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is IgException.SessionExpired) c.session.markExpired()
                _state.update { it.copy(error = e.message ?: "Algo falló") }
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    fun toggle(post: IgPost) = _state.update {
        val code = post.shortcode
        it.copy(selected = if (code in it.selected) it.selected - code else it.selected + code)
    }

    fun selectAll(all: Boolean) = _state.update { st ->
        st.copy(selected = if (all) st.posts.filter { st.marks[it.shortcode] != PostMark.Done }.map { it.shortcode }.toSet() else emptySet())
    }

    /** Todas las fotos y vídeos de cada publicación marcada, a la cola de descargas. */
    fun downloadSelected() {
        val s = _state.value
        val chosen = s.posts.filter { it.shortcode in s.selected }
        if (chosen.isEmpty()) return
        val n = chosen.sumOf { c.downloadCenter.enqueue(it, it.items.indices) }
        _messages.tryEmit(if (n == 0) "Eso ya está en camino." else "${DownloadCenter.files(n)} de ${chosen.size} ${if (chosen.size == 1) "publicación" else "publicaciones"} en camino al botín")
        _state.update { it.copy(selected = emptySet()) }
    }

    fun toggleFavorite() {
        val s = _state.value
        val user = s.user ?: return
        val newest = s.posts.maxOfOrNull { it.takenAt } ?: 0
        val on = c.favorites.toggle(user, newest)
        _messages.tryEmit(if (on) "@${user.username} está en tus favoritos" else "@${user.username} ya no está en favoritos")
    }

    private fun refreshMarks() {
        val states = c.downloadCenter.states.value
        val saved = c.history.entries.value.map { it.shortcode }.toSet()
        _state.update { st ->
            val marks = st.posts.mapNotNull { post ->
                val item = post.items.indices.mapNotNull { states[c.downloadCenter.key(post, it)]?.status }
                val mark = when {
                    item.any { it == DlStatus.Downloading } -> PostMark.Downloading
                    item.any { it == DlStatus.Queued } -> PostMark.Queued
                    item.any { it == DlStatus.Failed } -> PostMark.Failed
                    item.isNotEmpty() && item.all { it == DlStatus.Done } -> PostMark.Done
                    post.shortcode in saved -> PostMark.Done
                    else -> null
                }
                mark?.let { post.shortcode to it }
            }.toMap()
            st.copy(marks = marks)
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ValeforApp
                BrowseViewModel(app.container)
            }
        }
    }
}
