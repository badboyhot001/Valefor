package io.valefor.data

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Cookies del navegador interno, compartido entre Instagram y Facebook. Android solo deja borrar
 * TODAS las cookies de golpe (no por sitio), así que al cambiar de cuenta de una red hay que guardar antes
 * las cookies de la otra y devolvérselas después. Lo usan [SessionStore] y [FacebookSessionStore], cada uno
 * preservando el dominio del otro.
 */
object CookieJar {
    private const val MAX_AGE = 365L * 24 * 3600

    fun header(baseUrl: String): String? =
        runCatching { CookieManager.getInstance().getCookie(baseUrl) }.getOrNull()?.takeIf { it.isNotBlank() }

    suspend fun clearAll() {
        val cm = CookieManager.getInstance()
        suspendCancellableCoroutine<Unit> { cont -> cm.removeAllCookies { if (cont.isActive) cont.resume(Unit) } }
        cm.flush()
        WebStorage.getInstance().deleteAllData()
    }

    /** Vuelve a poner cada cookie de [cookies] para [baseUrl]. [httpOnly] son los nombres que llevan ese aviso. */
    suspend fun restore(baseUrl: String, domain: String, cookies: String, httpOnly: Set<String>) {
        val cm = CookieManager.getInstance()
        for ((name, value) in parseCookies(cookies)) {
            val line = buildString {
                append("$name=$value; Domain=$domain; Path=/; Max-Age=$MAX_AGE; Secure")
                if (name in httpOnly) append("; HttpOnly")
            }
            suspendCancellableCoroutine<Unit> { cont -> cm.setCookie(baseUrl, line) { if (cont.isActive) cont.resume(Unit) } }
        }
        cm.flush()
    }
}
