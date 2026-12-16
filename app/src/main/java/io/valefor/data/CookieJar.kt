package io.valefor.data

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Cookies del navegador interno, compartido entre Instagram, Facebook y X. Android solo deja borrar
 * TODAS las cookies de golpe (no por sitio), así que al cambiar de cuenta de una red hay que guardar antes
 * las cookies de las otras redes y devolvérselas después.
 */
object CookieJar {
    private const val MAX_AGE = 365L * 24 * 3600

    enum class Site(val baseUrl: String, val domain: String, val httpOnly: Set<String>) {
        Instagram(InstagramClient.BASE, ".instagram.com", setOf("sessionid")),
        Facebook(FacebookSession.BASE, ".facebook.com", setOf("xs", "fr", "datr")),
        X(XSession.BASE, ".x.com", setOf("auth_token", "kdt")),
    }

    fun header(baseUrl: String): String? =
        runCatching { CookieManager.getInstance().getCookie(baseUrl) }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Borra las cookies de [site] preservando intactas las sesiones del resto de redes. */
    suspend fun clearSite(site: Site) {
        val keep = Site.entries.filter { it != site }.mapNotNull { s ->
            header(s.baseUrl)?.let { s to it }
        }
        clearAll()
        for ((s, cookies) in keep) restore(s.baseUrl, s.domain, cookies, s.httpOnly)
    }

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
