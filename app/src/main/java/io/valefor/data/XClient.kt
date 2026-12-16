package io.valefor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/**
 * Descarga de posts de X (antes Twitter) con dos vías:
 * 1) Vía pública (`cdn.syndication.twimg.com`): rápida y sin iniciar sesión para posts públicos normales.
 * 2) Vía con tu sesión (`XPageBridge`): respaldo automático para posts sensibles (+18) o cuentas privadas
 *    que sigues, leyendo lo que recibe la propia web de X en el navegador interno.
 */
class XClient(
    private val http: OkHttpClient,
    private val bridge: XPageBridge,
    private val throttle: Throttle,
    private val xSession: XSessionStore,
) {
    suspend fun fetch(rawUrl: String): IgPost {
        val url = if (XLinks.isShortLink(rawUrl)) resolveShort(rawUrl) else rawUrl
        val tweetId = XLinks.statusId(url) ?: throw XException.NotFound()

        // 1) Vía pública: instantánea y sin gastar sesión.
        val pub = fetchPublic(tweetId)
        if (pub is XParsers.PublicResult.Found) {
            DiagLog.note("X público OK ($tweetId, ${pub.post.items.size} archivos)")
            return pub.post
        }
        if (pub is XParsers.PublicResult.NoMedia) {
            throw XException.NotFound()
        }

        // 2) Restringido (+18, privado o no disponible en embeds): usar sesión propia si hay cuenta vinculada.
        if (!xSession.isLoggedIn()) {
            throw XException.NeedsLogin()
        }
        throttle.await()
        val post = try {
            bridge.loadTweet(tweetId)
        } catch (e: XException.NeedsLogin) {
            xSession.markExpired()
            throw e
        } catch (e: IOException) {
            throw XException.Network(e)
        }
        DiagLog.note("X sesión ($tweetId) → ${post?.items?.size ?: 0} archivos")
        return post ?: throw XException.NotFound()
    }

    suspend fun fetchOwnProfile(): Triple<String?, String?, String?> {
        if (!xSession.isLoggedIn()) return Triple(null, null, null)
        val id = xSession.activeId.value ?: return Triple(null, null, null)
        throttle.await()
        return runCatching { bridge.loadOwnProfile(id) }.getOrDefault(Triple(null, null, null))
    }

    private suspend fun fetchPublic(tweetId: String): XParsers.PublicResult = withContext(Dispatchers.IO) {
        val token = XLinks.syndicationToken(tweetId)
        val req = Request.Builder()
            .url("https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=es&token=$token")
            .header("Accept", "application/json")
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    DiagLog.note("X syndication $tweetId → HTTP ${resp.code}")
                    return@withContext XParsers.PublicResult.Restricted
                }
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                    ?: return@withContext XParsers.PublicResult.Restricted
                XParsers.fromSyndication(json)
            }
        } catch (e: IOException) {
            DiagLog.note("X syndication error: ${e.message}")
            if (xSession.isLoggedIn()) XParsers.PublicResult.Restricted else throw XException.Network(e)
        }
    }

    private suspend fun resolveShort(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).get().build()
        try {
            http.newCall(req).execute().use { it.request.url.toString() }
        } catch (e: IOException) {
            throw XException.Network(e)
        }
    }
}
