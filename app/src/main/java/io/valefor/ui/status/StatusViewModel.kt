package io.valefor.ui.status

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.valefor.AppContainer
import io.valefor.ValeforApp
import io.valefor.data.HistoryEntry
import io.valefor.data.WaApp
import io.valefor.data.WaRules
import io.valefor.data.WaStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StatusUiState(
    val app: WaApp = WaApp.WhatsApp,
    /** Apps de WhatsApp instaladas (si no hay ninguna, se muestran las dos igualmente). */
    val apps: List<WaApp> = WaApp.entries,
    val hasAccess: Boolean = false,
    val loading: Boolean = false,
    val items: List<WaStatus> = emptyList(),
    /** URIs marcadas. */
    val selected: Set<String> = emptySet(),
    /** Nombres en la galería ya guardados (ver [WaRules.savedName]). */
    val saved: Set<String> = emptySet(),
    val saving: Boolean = false,
    val error: String? = null,
)

/** Estados de WhatsApp: leer la carpeta concedida, marcar y copiar a DCIM/Valefor/WhatsApp. */
class StatusViewModel(private val c: AppContainer) : ViewModel() {
    private val wa = c.whatsapp
    private val _state = MutableStateFlow(StatusUiState())
    val state: StateFlow<StatusUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private var job: Job? = null

    /** Al entrar en la pantalla: elige la app instalada y carga sus estados. */
    fun open() {
        val installed = WaApp.entries.filter(wa::isInstalled)
        val apps = installed.ifEmpty { WaApp.entries }
        val app = _state.value.app.takeIf { it in apps } ?: apps.first()
        _state.update { it.copy(apps = apps) }
        select(app)
    }

    fun select(app: WaApp) {
        _state.update { it.copy(app = app, selected = emptySet(), items = emptyList(), error = null) }
        refresh()
    }

    fun refresh() {
        val app = _state.value.app
        val access = wa.access(app) != null
        _state.update { it.copy(hasAccess = access) }
        if (!access) return
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val items = wa.list(app)
                val saved = c.downloads.savedNames(SUBDIR)
                _state.update { s ->
                    s.copy(
                        loading = false,
                        items = items,
                        saved = saved,
                        selected = s.selected.filter { u -> items.any { it.uri.toString() == u } }.toSet(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                wa.revoke(app)
                _state.update { it.copy(loading = false, hasAccess = false, error = "Valefor perdió el acceso a la carpeta. Vuelve a dárselo.") }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "No pude leer los estados: ${e.message ?: e.javaClass.simpleName}") }
            }
        }
    }

    fun accessIntent(): Intent = wa.accessIntent(_state.value.app)

    /** Resultado del selector de carpetas. */
    fun onAccessResult(tree: Uri?) {
        if (tree == null) return
        val app = _state.value.app
        if (wa.grant(app, tree)) {
            refresh()
        } else {
            _messages.tryEmit("Esa no es la carpeta de estados de ${app.label}. Vuelve a intentarlo y toca «Usar esta carpeta» sin moverte.")
        }
    }

    fun isSaved(item: WaStatus): Boolean = WaRules.savedName(_state.value.app, item.name) in _state.value.saved

    fun toggle(item: WaStatus) {
        val key = item.uri.toString()
        _state.update { s -> s.copy(selected = if (key in s.selected) s.selected - key else s.selected + key) }
    }

    /** Marca todos los que faltan por guardar, o quita la selección. */
    fun selectAll(on: Boolean) {
        _state.update { s ->
            s.copy(selected = if (on) s.items.filterNot(::isSaved).map { it.uri.toString() }.toSet() else emptySet())
        }
    }

    fun saveSelected() {
        val s = _state.value
        val picked = s.items.filter { it.uri.toString() in s.selected }
        if (picked.isEmpty() || s.saving) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            var ok = 0
            var failed = 0
            for (item in picked) {
                val name = WaRules.savedName(s.app, item.name)
                try {
                    val file = c.downloads.saveLocal(
                        source = item.uri,
                        name = name,
                        mime = WaRules.mime(item.name),
                        isVideo = item.isVideo,
                        subdir = SUBDIR,
                        takenAt = item.modified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    )
                    c.history.add(
                        HistoryEntry(
                            uri = file.uri.toString(),
                            name = name,
                            mime = file.mime,
                            owner = s.app.label,
                            shortcode = "wa:${item.name}",
                            isVideo = item.isVideo,
                            time = System.currentTimeMillis(),
                            source = "WhatsApp",
                        ),
                    )
                    ok++
                    _state.update { it.copy(saved = it.saved + name, selected = it.selected - item.uri.toString()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                }
            }
            _state.update { it.copy(saving = false) }
            _messages.tryEmit(
                when {
                    failed == 0 -> if (ok == 1) "Estado guardado en la galería (Valefor/WhatsApp)" else "$ok estados guardados en la galería (Valefor/WhatsApp)"
                    ok == 0 -> "No pude guardar los estados. Puede que WhatsApp los haya borrado: recarga."
                    else -> "$ok guardados, $failed fallaron (puede que WhatsApp los haya borrado)"
                },
            )
        }
    }

    companion object {
        /** DCIM/Valefor/WhatsApp */
        const val SUBDIR = "WhatsApp"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ValeforApp
                StatusViewModel(app.container)
            }
        }
    }
}
