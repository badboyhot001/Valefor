package io.valefor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Direcciones de X (Twitter) y comprobación rápida de sesión en las cookies del navegador interno. */
object XSession {
    const val BASE = "https://x.com"
    const val LOGIN_URL = "https://x.com/i/flow/login"

    private val twidDigits = Regex("""(?:%3D|=)(\d+)""", RegexOption.IGNORE_CASE)

    /** `auth_token` y `ct0` aparecen al entrar con éxito en X. */
    fun isLoggedIn(): Boolean {
        val cookies = CookieJar.header(BASE).orEmpty()
        val parsed = parseCookies(cookies)
        return parsed.any { it.first == "auth_token" && it.second.isNotBlank() } &&
            parsed.any { it.first == "ct0" && it.second.isNotBlank() }
    }

    /** Extrae el id numérico de la cookie `twid` (`u%3D12345` o `u=12345`). */
    fun extractUserId(cookies: String): String? {
        val raw = parseCookies(cookies).firstOrNull { it.first == "twid" }?.second ?: return null
        return twidDigits.find(raw)?.groupValues?.get(1)
    }
}

/**
 * Sesiones de X (Twitter): varias cuentas guardadas y cifradas con [Vault], cambiando entre ellas
 * sin repetir el login y preservando las sesiones de Instagram y Facebook.
 */
class XSessionStore(private val prefs: Prefs) {
    private val lock = Any()

    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    private val _accounts = MutableStateFlow(loadAccounts())
    val accounts: StateFlow<List<XAccount>> = _accounts.asStateFlow()

    private val _activeId = MutableStateFlow<String?>(null)
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    private var returnTo: String? = null

    init {
        refresh()
    }

    private fun cookie(name: String): String? =
        CookieJar.header(XSession.BASE)?.let(::parseCookies)?.firstOrNull { it.first == name }?.second?.takeIf { it.isNotBlank() }

    fun isLoggedIn(): Boolean = cookie("auth_token") != null && cookie("ct0") != null

    fun userId(): String? {
        val cookies = CookieJar.header(XSession.BASE) ?: return null
        return XSession.extractUserId(cookies)
            ?: cookie("auth_token")?.take(12)
    }

    fun refresh() = synchronized(lock) {
        val active = isLoggedIn()
        _loggedIn.value = active
        val uid = if (active) userId() else null
        if (uid == null) {
            _activeId.value = null
            return@synchronized
        }
        val cookies = CookieJar.header(XSession.BASE).orEmpty()
        val list = _accounts.value
        val existing = list.firstOrNull { it.id == uid }
        val account = if (existing != null) {
            val renewed = parseCookies(cookies).firstOrNull { it.first == "auth_token" }?.second != existing.sessionCookie
            existing.copy(cookies = cookies, expired = existing.expired && !renewed)
        } else {
            XAccount(uid, null, null, null, cookies, System.currentTimeMillis())
        }
        if (existing != account) save(if (existing == null) list + account else list.map { if (it.id == uid) account else it })
        prefs.activeXAccount = uid
        _activeId.value = uid
    }

    fun updateProfile(id: String, username: String?, fullName: String?, pic: String?) = synchronized(lock) {
        if (username == null && fullName == null && pic == null) return@synchronized
        val list = _accounts.value
        val existing = list.firstOrNull { it.id == id } ?: return@synchronized
        val updated = existing.copy(
            username = username ?: existing.username,
            fullName = fullName ?: existing.fullName,
            picUrl = pic ?: existing.picUrl,
        )
        if (updated != existing) save(list.map { if (it.id == id) updated else it })
    }

    fun markExpired() = synchronized(lock) {
        val uid = _activeId.value ?: return@synchronized
        if (_accounts.value.any { it.id == uid && !it.expired }) {
            save(_accounts.value.map { if (it.id == uid) it.copy(expired = true) else it })
        }
    }

    suspend fun switchTo(id: String): Boolean {
        refresh()
        val target = _accounts.value.firstOrNull { it.id == id } ?: return false
        withContext(Dispatchers.Main) {
            clearBrowser()
            CookieJar.restore(CookieJar.Site.X.baseUrl, CookieJar.Site.X.domain, target.cookies, CookieJar.Site.X.httpOnly)
        }
        returnTo = null
        refresh()
        return isLoggedIn() && userId() == id
    }

    suspend fun startAdding() {
        refresh()
        returnTo = _activeId.value
        withContext(Dispatchers.Main) { clearBrowser() }
        refresh()
    }

    suspend fun cancelAdding() {
        val back = returnTo ?: return
        returnTo = null
        if (!isLoggedIn()) switchTo(back)
    }

    suspend fun remove(id: String) {
        val wasActive = _activeId.value == id
        synchronized(lock) { save(_accounts.value.filterNot { it.id == id }) }
        if (!wasActive) return
        withContext(Dispatchers.Main) { clearBrowser() }
        refresh()
        val next = _accounts.value.firstOrNull { it.hasSession }
        if (next != null) switchTo(next.id)
    }

    private suspend fun clearBrowser() = CookieJar.clearSite(CookieJar.Site.X)

    private fun loadAccounts(): List<XAccount> =
        prefs.xAccountsSealed?.let(Vault::open)?.let(XAccountCodec::decode).orEmpty()

    private fun save(list: List<XAccount>) {
        _accounts.value = list
        prefs.xAccountsSealed = runCatching { Vault.seal(XAccountCodec.encode(list)) }.getOrNull()
    }
}
