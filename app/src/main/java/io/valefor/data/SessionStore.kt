package io.valefor.data

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Sesiones de Instagram. La activa vive en las cookies del navegador interno de esta app; las demás cuentas
 * vinculadas se guardan cifradas ([Vault]) para cambiar de una a otra sin repetir el login.
 * Todo se queda en este móvil: nada se envía a servidores de terceros.
 */
class SessionStore(private val prefs: Prefs, val userAgent: String) {
    private val lock = Any()

    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    private val _accounts = MutableStateFlow(loadAccounts())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    private val _profile = MutableStateFlow<Profile?>(null)
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    /** Cuenta activa al pulsar "Añadir cuenta": si el login se cancela, se vuelve a ella. */
    private var returnTo: String? = null

    init {
        refresh()
    }

    fun cookieHeader(): String? =
        runCatching { CookieManager.getInstance().getCookie(InstagramClient.BASE) }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun cookie(name: String): String? =
        cookieHeader()?.let(::parseCookies)?.firstOrNull { it.first == name }?.second?.takeIf { it.isNotBlank() }

    fun isLoggedIn(): Boolean = cookie("sessionid") != null
    fun csrfToken(): String? = cookie("csrftoken")
    fun userId(): String? = cookie("ds_user_id")

    /**
     * Lee el estado del navegador interno. Si hay sesión, la guarda (o actualiza) como cuenta: Instagram
     * renueva cookies a menudo y así el cambio de cuenta siempre restaura las últimas.
     */
    fun refresh() = synchronized(lock) {
        val active = isLoggedIn()
        _loggedIn.value = active
        val uid = if (active) userId() else null
        if (uid == null) {
            _activeId.value = null
            _profile.value = null
            return@synchronized
        }
        val cookies = cookieHeader().orEmpty()
        val list = _accounts.value
        val existing = list.firstOrNull { it.id == uid }
        val account = if (existing != null) {
            // Si cambió la cookie de sesión es que se volvió a entrar: deja de estar caducada.
            val renewed = parseCookies(cookies).firstOrNull { it.first == "sessionid" }?.second != existing.sessionCookie
            existing.copy(cookies = cookies, expired = existing.expired && !renewed)
        } else {
            // Primera vez (o venimos de la 0.2.0, que guardaba un solo perfil suelto).
            val legacy = prefs.profile
            prefs.profile = null
            Account(uid, legacy?.username, legacy?.fullName, legacy?.picUrl, cookies, System.currentTimeMillis())
        }
        if (existing != account) save(if (existing == null) list + account else list.map { if (it.id == uid) account else it })
        prefs.activeAccount = uid
        _activeId.value = uid
        _profile.value = account.profile.takeIf { it.displayName != null }
    }

    fun saveProfile(p: Profile) = synchronized(lock) {
        val uid = userId() ?: return@synchronized
        save(
            _accounts.value.map {
                if (it.id != uid) it
                else it.copy(username = p.username ?: it.username, fullName = p.fullName ?: it.fullName, picUrl = p.picUrl ?: it.picUrl)
            },
        )
        _profile.value = _accounts.value.firstOrNull { it.id == uid }?.profile
    }

    /** Instagram rechazó la sesión activa: se marca para pedir que se vuelva a entrar. */
    fun markExpired() = synchronized(lock) {
        val uid = _activeId.value ?: return@synchronized
        if (_accounts.value.any { it.id == uid && !it.expired }) {
            save(_accounts.value.map { if (it.id == uid) it.copy(expired = true) else it })
        }
    }

    /** Pasa a otra cuenta guardada. False si su sesión ya no vale (hay que volver a entrar con ella). */
    suspend fun switchTo(id: String): Boolean {
        refresh()
        val target = _accounts.value.firstOrNull { it.id == id } ?: return false
        withContext(Dispatchers.Main) {
            clearBrowser()
            restore(target.cookies)
        }
        returnTo = null
        refresh()
        return isLoggedIn() && userId() == id
    }

    /** Deja el navegador sin sesión para entrar con otra cuenta. La actual queda guardada. */
    suspend fun startAdding() {
        refresh()
        returnTo = _activeId.value
        withContext(Dispatchers.Main) { clearBrowser() }
        refresh()
    }

    /** Se cerró el login sin entrar: se vuelve a la cuenta que había. */
    suspend fun cancelAdding() {
        val back = returnTo ?: return
        returnTo = null
        if (!isLoggedIn()) switchTo(back)
    }

    fun finishAdding() {
        returnTo = null
        refresh()
    }

    /**
     * Olvida una cuenta en este móvil (borra su sesión guardada). Si era la activa, pasa a otra
     * vinculada o se queda sin sesión.
     */
    suspend fun remove(id: String) {
        val wasActive = _activeId.value == id
        synchronized(lock) { save(_accounts.value.filterNot { it.id == id }) }
        if (!wasActive) return
        withContext(Dispatchers.Main) { clearBrowser() }
        refresh()
        val next = _accounts.value.firstOrNull { it.hasSession }
        if (next != null) switchTo(next.id)
    }

    /** Cierra la sesión activa. */
    suspend fun logout() {
        val id = _activeId.value
        if (id != null) {
            remove(id)
        } else {
            withContext(Dispatchers.Main) { clearBrowser() }
            refresh()
        }
    }

    private suspend fun clearBrowser() {
        val cm = CookieManager.getInstance()
        suspendCancellableCoroutine { cont -> cm.removeAllCookies { if (cont.isActive) cont.resume(Unit) } }
        cm.flush()
        WebStorage.getInstance().deleteAllData()
    }

    private suspend fun restore(cookies: String) {
        val cm = CookieManager.getInstance()
        for ((name, value) in parseCookies(cookies)) {
            val line = buildString {
                append("$name=$value; Domain=.instagram.com; Path=/; Max-Age=$COOKIE_MAX_AGE; Secure")
                if (name == "sessionid") append("; HttpOnly")
            }
            suspendCancellableCoroutine { cont -> cm.setCookie(InstagramClient.BASE, line) { if (cont.isActive) cont.resume(Unit) } }
        }
        cm.flush()
    }

    private fun loadAccounts(): List<Account> =
        prefs.accountsSealed?.let(Vault::open)?.let(AccountCodec::decode).orEmpty()

    private fun save(list: List<Account>) {
        _accounts.value = list
        prefs.accountsSealed = runCatching { Vault.seal(AccountCodec.encode(list)) }.getOrNull()
    }

    private companion object {
        const val COOKIE_MAX_AGE = 365L * 24 * 3600
    }
}
