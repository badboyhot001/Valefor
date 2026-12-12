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
 * La sesión de Instagram vive en las cookies del WebView de esta app, y solo en este móvil.
 * Nada se envía a servidores de terceros.
 */
class SessionStore(private val prefs: Prefs, val userAgent: String) {
    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    private val _profile = MutableStateFlow(prefs.profile)
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    init {
        refresh()
    }

    fun cookieHeader(): String? =
        runCatching { CookieManager.getInstance().getCookie(InstagramClient.BASE) }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun cookie(name: String): String? =
        cookieHeader()?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')?.takeIf { it.isNotBlank() }

    fun isLoggedIn(): Boolean = cookie("sessionid") != null
    fun csrfToken(): String? = cookie("csrftoken")
    fun userId(): String? = cookie("ds_user_id")

    fun refresh() {
        val active = isLoggedIn()
        _loggedIn.value = active
        if (!active && _profile.value != null) {
            prefs.profile = null
            _profile.value = null
        }
    }

    fun saveProfile(p: Profile) {
        prefs.profile = p
        _profile.value = p
    }

    suspend fun logout() {
        withContext(Dispatchers.Main) {
            val cm = CookieManager.getInstance()
            suspendCancellableCoroutine { cont -> cm.removeAllCookies { if (cont.isActive) cont.resume(Unit) } }
            cm.flush()
            WebStorage.getInstance().deleteAllData()
        }
        prefs.profile = null
        _profile.value = null
        _loggedIn.value = false
    }
}
