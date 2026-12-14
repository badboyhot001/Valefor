package io.valefor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * Habla con Instagram como su propia web: las peticiones salen del navegador interno ([WebBridge]) con
 * tus cookies. Todo lo que dependa de Instagram está aquí, en [Extractors] y en [StoriesRepository]:
 * si Instagram cambia algo, se arregla en esos archivos.
 */
class InstagramClient(
    private val http: OkHttpClient,
    private val session: SessionStore,
    private val throttle: Throttle,
    private val bridge: WebBridge,
) {
    companion object {
        const val BASE = "https://www.instagram.com"
        // Ids públicos de la web de Instagram: escritorio y móvil. Si responde "useragent mismatch", se cambia.
        private val APP_IDS = listOf("936619743392459", "1217981644879628")
        private const val ASBD_ID = "129477"
        private const val QUICK_PAUSE_MS = 1200L
    }

    @Volatile
    private var appIdIndex = 0

    private fun apiHeaders(): Map<String, String> = mapOf(
        "Accept" to "*/*",
        "X-IG-App-ID" to APP_IDS[appIdIndex],
        "X-ASBD-ID" to ASBD_ID,
        "X-Requested-With" to "XMLHttpRequest",
    )

    suspend fun getJson(url: String): JSONObject = execute("GET", url, null, emptyMap())

    /**
     * Para lotes cortos de la misma vista (las historias de una cuenta): pausa más corta, como la web
     * cuando vas pasando historias. Null si esa historia ya no existe.
     */
    suspend fun getJsonQuick(url: String): JSONObject? = try {
        execute("GET", url, null, emptyMap(), quick = true)
    } catch (e: IgException.NotFound) {
        null
    } catch (e: IgException.Parse) {
        null
    }

    suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String> = emptyMap()): JSONObject {
        val body = form.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        return execute("POST", url, body, headers)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Los enlaces /share/... redirigen al post real; seguimos la redirección y devolvemos la URL final. */
    suspend fun resolveShareUrl(url: String): String = withContext(Dispatchers.IO) {
        throttle.await()
        val request = Request.Builder().url(url)
            .header("User-Agent", session.userAgent)
            .also { b -> session.cookieHeader()?.let { b.header("Cookie", it) } }
            .get().build()
        try {
            http.newCall(request).execute().use {
                DiagLog.note("share ${request.url.encodedPath} → ${it.code} ${it.request.url.encodedPath}")
                it.request.url.toString()
            }
        } catch (e: IOException) {
            throw IgException.Network(e)
        }
    }

    /** Como [getJson], pero null si Instagram dice que no existe o responde algo raro. Los bloqueos sí se lanzan. */
    suspend fun getJsonOrNull(url: String): JSONObject? = try {
        getJson(url)
    } catch (e: IgException.NotFound) {
        null
    } catch (e: IgException.Parse) {
        null
    }

    /**
     * Datos públicos de una cuenta (id, foto…) a partir del @usuario. Primero el buscador de la web,
     * que funciona con sesión; web_profile_info queda de respaldo (hoy responde 404 desde el móvil).
     */
    suspend fun lookupUser(username: String): JSONObject? {
        val wanted = username.lowercase()
        getJsonOrNull("$BASE/web/search/topsearch/?context=blended&query=${enc(username)}&include_reel=true")
            ?.optJSONArray("users")?.objects()
            ?.mapNotNull { it.optJSONObject("user") }
            ?.firstOrNull { it.str("username")?.lowercase() == wanted }
            ?.let { return it }
        return getJsonOrNull("$BASE/api/v1/users/web_profile_info/?username=${enc(username)}")
            ?.optJSONObject("data")?.optJSONObject("user")
    }

    /**
     * Nombre (y si se puede @usuario y foto) de la cuenta vinculada, solo con rutas de la web.
     * Desde 2026 web_form_data ya no trae el @usuario; solo el nombre.
     */
    suspend fun fetchProfile(): Profile? {
        // 1) La página de "Editar perfil" trae @usuario, nombre y foto de la cuenta propia.
        session.userId()?.let { uid ->
            val page = runCatching { getPage("$BASE/accounts/edit/") }.getOrNull()
            page?.let { ProfileParser.fromEditPage(it, uid) }?.let {
                DiagLog.note("perfil: ${it.displayName}")
                return it
            }
        }
        // 2) Respaldo: web_form_data, que hoy solo trae el nombre.
        val form = runCatching { getJson("$BASE/api/v1/accounts/edit/web_form_data/").optJSONObject("form_data") }.getOrNull()
            ?: return null
        val profile = Profile(username = form.str("username"), fullName = form.str("first_name"), picUrl = null)
        DiagLog.note("perfil (solo nombre): ${profile.displayName ?: "sin nombre"}")
        return profile.takeIf { it.displayName != null }
    }

    /** Una página HTML de instagram.com, pedida desde el navegador interno con la sesión. */
    suspend fun getPage(url: String): String {
        throttle.await()
        val r = try {
            bridge.fetch("GET", url, mapOf("Accept" to "text/html,application/xhtml+xml"), null)
        } catch (e: IOException) {
            DiagLog.note("GET $url → ${e.message}")
            throw IgException.Network(e)
        }
        val finalPath = r.finalUrl.toHttpUrlOrNull()?.encodedPath ?: r.finalUrl
        DiagLog.add(
            DiagLog.Entry(
                time = System.currentTimeMillis(),
                method = "GET",
                path = url.toHttpUrlOrNull()?.encodedPath ?: url,
                code = r.status,
                contentType = r.contentType.substringBefore(';'),
                finalPath = finalPath,
                snippet = "(página, ${r.body.length / 1024} KB)",
            ),
        )
        if (finalPath.startsWith("/accounts/login")) throw IgException.SessionExpired()
        if (r.status == 429) throw IgException.RateLimited()
        if (r.status == 404) throw IgException.NotFound()
        if (r.status !in 200..299) throw IgException.Parse("HTTP ${r.status}")
        return r.body
    }

    private suspend fun execute(
        method: String,
        url: String,
        body: String?,
        extra: Map<String, String>,
        retried: Boolean = false,
        quick: Boolean = false,
    ): JSONObject {
        throttle.await(if (quick) QUICK_PAUSE_MS else null)
        val r = try {
            bridge.fetch(method, url, apiHeaders() + extra, body)
        } catch (e: IOException) {
            DiagLog.note("$method $url → ${e.message}")
            throw IgException.Network(e)
        }
        // Algunas respuestas de Meta llevan el prefijo anti-secuestro "for (;;);" delante del JSON.
        val text = r.body.removePrefix("for (;;);")
        val requested = url.toHttpUrlOrNull()
        val path = requested?.let { it.encodedPath + (it.encodedQuery?.let { q -> "?$q" } ?: "") } ?: url
        val finalPath = r.finalUrl.toHttpUrlOrNull()?.encodedPath ?: r.finalUrl
        DiagLog.add(
            DiagLog.Entry(
                time = System.currentTimeMillis(),
                method = method,
                path = path,
                code = r.status,
                contentType = r.contentType.substringBefore(';'),
                finalPath = finalPath,
                snippet = DiagLog.snippet(text),
            ),
        )

        val json = runCatching { JSONObject(text) }.getOrNull()
        val message = listOfNotNull(json?.str("message"), json?.str("error_type")).joinToString(" ").lowercase()

        if ("useragent mismatch" in message && !retried) {
            appIdIndex = (appIdIndex + 1) % APP_IDS.size
            DiagLog.note("useragent mismatch: pruebo X-IG-App-ID ${APP_IDS[appIdIndex]}")
            return execute(method, url, body, extra, retried = true, quick = quick)
        }

        return when {
            r.status == 429 || "please wait" in message || "feedback_required" in message || "rate_limit" in message ->
                throw IgException.RateLimited()
            "checkpoint" in message || "challenge" in message ->
                throw IgException.Checkpoint()
            "login_required" in message || r.status == 401 || finalPath.startsWith("/accounts/login") ->
                throw if (session.isLoggedIn()) IgException.SessionExpired() else IgException.NeedsLogin()
            r.status == 404 || "not found" in message || "unavailable" in message ->
                throw IgException.NotFound()
            json == null -> throw IgException.Parse(
                "HTTP ${r.status}, no es JSON: ${DiagLog.snippet(text, 50)}… · detalles en Ajustes › Diagnóstico",
            )
            r.status !in 200..299 -> throw IgException.Parse("HTTP ${r.status} $message".trim())
            else -> json
        }
    }
}
