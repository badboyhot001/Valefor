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
