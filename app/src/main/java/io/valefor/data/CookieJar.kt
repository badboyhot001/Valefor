package io.valefor.data

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Cookies del navegador interno, compartido entre Instagram, Facebook y X. Android solo deja borrar
 * TODAS las cookies de golpe (no por sitio), así que al cambiar de cuenta de una red hay que guardar antes
 * las cookies de las otras redes y devolvérselas después.
 *
 * El almacenamiento web (`WebStorage`: localStorage/IndexedDB) solo se limpia por origen para no borrar
 * nunca la sesión de Telegram Web (`https://web.telegram.org`) al cambiar de cuenta en otra red.
 */
object CookieJar {
    private const val MAX_AGE = 365L * 24 * 3600
    const val TELEGRAM_ORIGIN = "https://web.telegram.org"

    enum class Site(
        val baseUrl: String,
        val domain: String,
        val httpOnly: Set<String>,
        val origins: List<String>,
    ) {
        Instagram(InstagramClient.BASE, ".instagram.com", setOf("sessionid"), listOf(InstagramClient.BASE)),
        Facebook(
            FacebookSession.BASE,
            ".facebook.com",
            setOf("xs", "fr", "datr"),
            listOf(FacebookSession.BASE, "https://m.facebook.com"),
        ),
        X(XSession.BASE, ".x.com", setOf("auth_token", "kdt"), listOf(XSession.BASE, "https://twitter.com")),
    }

    fun header(baseUrl: String): String? =
        runCatching { CookieManager.getInstance().getCookie(baseUrl) }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Borra las cookies y el almacenamiento web de [site] preservando las sesiones de las demás redes (y Telegram). */
    suspend fun clearSite(site: Site) {
        val keep = Site.entries.filter { it != site }.mapNotNull { s ->
            header(s.baseUrl)?.let { s to it }
        }
        clearCookiesOnly()
        val ws = WebStorage.getInstance()
        site.origins.forEach { runCatching { ws.deleteOrigin(it) } }
        for ((s, cookies) in keep) restore(s.baseUrl, s.domain, cookies, s.httpOnly)
    }

    /** Borra únicamente el almacenamiento local de Telegram Web, sin tocar Instagram, Facebook ni X. */
    fun clearTelegramStorage() {
        runCatching { WebStorage.getInstance().deleteOrigin(TELEGRAM_ORIGIN) }
    }

    suspend fun clearCookiesOnly() {
        val cm = CookieManager.getInstance()
        suspendCancellableCoroutine<Unit> { cont -> cm.removeAllCookies { if (cont.isActive) cont.resume(Unit) } }
        cm.flush()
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
