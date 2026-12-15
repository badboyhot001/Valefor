package io.valefor.data

import org.json.JSONObject

/**
 * Saca el perfil propio (@usuario, nombre, foto) del HTML de instagram.com/accounts/edit/.
 * La página lleva incrustado un objeto JSON con "id":"<ds_user_id>", "username", "full_name" y
 * "profile_pic_url_hd". Desde 2026 es la única vía web fiable: web_form_data ya no trae el @usuario
 * y users/<id>/info responde 429.
 */
object ProfileParser {
    private const val MAX_BACK = 20_000
    private const val MAX_TRIES = 40

    fun fromEditPage(html: String, userId: String): Profile? {
        val needle = "\"id\":\"$userId\""
        var at = html.indexOf(needle)
        while (at >= 0) {
            enclosingObject(html, at)?.let { o ->
                val username = o.str("username")
                if (o.str("id") == userId && username != null) {
                    return Profile(
                        username = username,
                        fullName = o.str("full_name"),
                        picUrl = o.str("profile_pic_url_hd") ?: o.str("profile_pic_url"),
                    )
                }
            }
            at = html.indexOf(needle, at + needle.length)
        }
        return null
    }

    private const val TIMELINE = "\"xdt_api__v1__feed__user_timeline_graphql_connection\":"
    private const val REELS_MEDIA_CONN = "\"xdt_api__v1__feed__reels_media__connection\":"

    /**
     * Las publicaciones que trae incrustadas la página de un perfil (instagram.com/<usuario>/): las 12 más
     * recientes, en el mismo formato que la API (code, carousel_media, video_versions...). Null si no hay.
     */
    fun timeline(html: String): JSONObject? {
        val at = html.indexOf(TIMELINE)
        if (at < 0) return null
        val start = html.indexOf('{', at + TIMELINE.length)
        if (start < 0) return null
        val end = matchingBrace(html, start) ?: return null
        return runCatching { JSONObject(html.substring(start, end + 1)) }.getOrNull()
    }

    /**
     * Destacada incrustada en la página `instagram.com/stories/highlights/<id>/`
     * (`xdt_api__v1__feed__reels_media__connection`). Devuelve el `node` con `id`, `title`, `user` e `items`.
     */
    fun highlightReel(html: String, reelId: String): JSONObject? {
        var at = html.indexOf(REELS_MEDIA_CONN)
        var fallback: JSONObject? = null
        while (at >= 0) {
            val start = html.indexOf('{', at + REELS_MEDIA_CONN.length)
            if (start >= 0) {
                matchingBrace(html, start)?.let { end ->
                    val conn = runCatching { JSONObject(html.substring(start, end + 1)) }.getOrNull()
                    val nodes = conn?.optJSONArray("edges")?.objects().orEmpty().mapNotNull { it.optJSONObject("node") }
                    nodes.firstOrNull { it.str("id") == reelId && (it.optJSONArray("items")?.length() ?: 0) > 0 }?.let { return it }
                    if (fallback == null) {
                        fallback = nodes.firstOrNull { (it.optJSONArray("items")?.length() ?: 0) > 0 }
                    }
                }
            }
            at = html.indexOf(REELS_MEDIA_CONN, at + REELS_MEDIA_CONN.length)
        }
        return fallback
    }

    /** Datos de la cuenta [username] en la página de su perfil (aunque no tenga publicaciones visibles). */
    fun user(html: String, username: String): IgUser? {
        val needle = "\"username\":\"$username\""
        var at = html.indexOf(needle)
        if (at < 0) {
            // El enlace pudo venir con otras mayúsculas: Instagram las ignora.
            val m = Regex("\"username\":\"(${Regex.escape(username)})\"", RegexOption.IGNORE_CASE).find(html) ?: return null
            return user(html, m.groupValues[1])
        }
        var tries = 0
        while (at >= 0 && tries < MAX_TRIES) {
            tries++
            enclosingObject(html, at)?.let { o ->
                val pic = o.optJSONObject("hd_profile_pic_url_info")?.str("url") ?: o.str("profile_pic_url_hd") ?: o.str("profile_pic_url")
                if (o.str("username") == username && (pic != null || o.has("full_name"))) {
                    return IgUser(
                        pk = o.str("pk") ?: o.str("pk_id") ?: o.str("id"),
                        username = username,
                        fullName = o.str("full_name"),
                        picUrl = pic,
                        isPrivate = o.optBoolean("is_private"),
                    )
                }
            }
            at = html.indexOf(needle, at + needle.length)
        }
        return null
    }

    /**
     * El objeto JSON más cercano que contiene la posición [at]. Prueba cada '{' hacia atrás y se queda con
     * el primero que se cierra después de [at] y parsea: así un '{' dentro de un texto (la biografía) no lo rompe.
     */
    private fun enclosingObject(s: String, at: Int): JSONObject? {
        var i = at
        val stop = maxOf(0, at - MAX_BACK)
        var tries = 0
        while (i > stop && tries < MAX_TRIES) {
            i = s.lastIndexOf('{', i - 1)
            if (i < stop) return null
            tries++
            val end = matchingBrace(s, i) ?: continue
            if (end <= at) continue
            runCatching { JSONObject(s.substring(i, end + 1)) }.getOrNull()?.let { return it }
        }
        return null
    }

    /** Índice de la '}' que cierra la '{' en [start], respetando cadenas y escapes. */
    private fun matchingBrace(s: String, start: Int): Int? {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }
}
