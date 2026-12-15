package io.valefor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Direcciones de Facebook y el aviso de si hay sesión, sin depender de las cuentas guardadas. */
object FacebookSession {
    const val BASE = "https://www.facebook.com"
    const val LOGIN_URL = "https://m.facebook.com/login/"

    /** "c_user" (id de la cuenta) y "xs" aparecen al entrar. */
    fun isLoggedIn(): Boolean {
        val cookies = CookieJar.header(BASE).orEmpty()
        return Regex("(^|;\\s*)c_user=\\d+").containsMatchIn(cookies) && "xs=" in cookies
    }
}

/**
 * Sesiones de Facebook, en pruebas: igual que [SessionStore] para Instagram, varias cuentas guardadas y
 * cifradas con [Vault], cambiando de una a otra sin repetir el login. Vive en el mismo navegador interno,
 * así que cambiar de cuenta de Facebook preserva la sesión de Instagram (y al revés).
 */
class FacebookSessionStore(private val prefs: Prefs) {
    private val lock = Any()

    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    private val _accounts = MutableStateFlow(loadAccounts())
    val accounts: StateFlow<List<FbAccount>> = _accounts.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    private var returnTo: String? = null

    init {
        refresh()
    }

    private fun cookie(name: String): String? =
        CookieJar.header(FacebookSession.BASE)?.let(::parseCookies)?.firstOrNull { it.first == name }?.second?.takeIf { it.isNotBlank() }

    fun isLoggedIn(): Boolean = cookie("c_user") != null && cookie("xs") != null
    private fun userId(): String? = cookie("c_user")

    fun refresh() = synchronized(lock) {
        val active = isLoggedIn()
        _loggedIn.value = active
        val uid = if (active) userId() else null
        if (uid == null) {
            _activeId.value = null
            return@synchronized
        }
        val cookies = CookieJar.header(FacebookSession.BASE).orEmpty()
        val list = _accounts.value
        val existing = list.firstOrNull { it.id == uid }
        val account = if (existing != null) {
            val renewed = parseCookies(cookies).firstOrNull { it.first == "xs" }?.second != existing.sessionCookie
            existing.copy(cookies = cookies, expired = existing.expired && !renewed)
        } else {
            FbAccount(uid, null, null, cookies, System.currentTimeMillis())
        }
        if (existing != account) save(if (existing == null) list + account else list.map { if (it.id == uid) account else it })
        prefs.activeFbAccount = uid
        _activeId.value = uid
    }

    /** @usuario y foto propios, ya obtenidos de su perfil: se guardan para mostrarlos en Ajustes. */
    fun updateProfile(id: String, name: String?, pic: String?) = synchronized(lock) {
        if (name == null && pic == null) return@synchronized
        val list = _accounts.value
        val existing = list.firstOrNull { it.id == id } ?: return@synchronized
        val updated = existing.copy(name = name ?: existing.name, picUrl = pic ?: existing.picUrl)
        if (updated != existing) save(list.map { if (it.id == id) updated else it })
    }

    /** Facebook rechazó la sesión activa: se marca para pedir que se vuelva a entrar. */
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
            CookieJar.restore(FacebookSession.BASE, ".facebook.com", target.cookies, HTTP_ONLY)
        }
        returnTo = null
        refresh()
        return isLoggedIn() && userId() == id
    }

    /** Deja el navegador sin sesión de Facebook para entrar con otra cuenta. La actual queda guardada. */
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

    /** Olvida una cuenta en este móvil. Si era la activa, pasa a otra vinculada o se queda sin sesión. */
    suspend fun remove(id: String) {
        val wasActive = _activeId.value == id
        synchronized(lock) { save(_accounts.value.filterNot { it.id == id }) }
        if (!wasActive) return
        withContext(Dispatchers.Main) { clearBrowser() }
        refresh()
        val next = _accounts.value.firstOrNull { it.hasSession }
        if (next != null) switchTo(next.id)
    }

    /** Borra Facebook del navegador interno, preservando la sesión de Instagram si la hay. */
    private suspend fun clearBrowser() {
        val ig = CookieJar.header(InstagramClient.BASE)
        CookieJar.clearAll()
        if (!ig.isNullOrBlank()) CookieJar.restore(InstagramClient.BASE, ".instagram.com", ig, setOf("sessionid"))
    }

    private fun loadAccounts(): List<FbAccount> =
        prefs.fbAccountsSealed?.let(Vault::open)?.let(FbAccountCodec::decode).orEmpty()

    private fun save(list: List<FbAccount>) {
        _accounts.value = list
        prefs.fbAccountsSealed = runCatching { Vault.seal(FbAccountCodec.encode(list)) }.getOrNull()
    }

    private companion object {
        val HTTP_ONLY = setOf("xs", "fr", "datr")
    }
}
