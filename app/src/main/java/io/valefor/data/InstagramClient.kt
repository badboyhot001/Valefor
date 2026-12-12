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

    /** Usuario, nombre y foto de la cuenta vinculada, solo con rutas de la web. */
    suspend fun fetchProfile(): Profile? {
        val form = runCatching { getJson("$BASE/api/v1/accounts/edit/web_form_data/").optJSONObject("form_data") }.getOrNull()
        val username = form?.str("username") ?: return null
        val user = runCatching { lookupUser(username) }.getOrNull()
        DiagLog.note("perfil: @$username, foto ${if (user?.str("profile_pic_url") != null) "sí" else "no"}")
        return Profile(
            username = username,
            fullName = form.str("first_name") ?: user?.str("full_name"),
            picUrl = user?.str("profile_pic_url_hd") ?: user?.str("profile_pic_url"),
        )
    }

    private suspend fun execute(method: String, url: String, body: String?, extra: Map<String, String>, retried: Boolean = false): JSONObject {
        throttle.await()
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
            return execute(method, url, body, extra, retried = true)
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
