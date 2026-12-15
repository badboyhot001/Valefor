package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Una cuenta de Facebook vinculada en este móvil, igual que [Account] para Instagram: la sesión completa
 * cifrada con [Vault], nunca sale del móvil.
 */
data class FbAccount(
    val id: String,
    val name: String?,
    val picUrl: String?,
    val cookies: String,
    val addedAt: Long,
    /** Facebook rechazó esta sesión (checkpoint, cierre en otro sitio, caducada): hay que volver a entrar. */
    val expired: Boolean = false,
) {
    val label: String get() = name ?: "Cuenta $id"
    val hasSession: Boolean get() = sessionCookie != null && !expired
    val sessionCookie: String? get() = parseCookies(cookies).firstOrNull { it.first == "xs" }?.second?.takeIf { it.isNotBlank() }
}

object FbAccountCodec {
    fun encode(list: List<FbAccount>): String = JSONArray().apply {
        list.forEach { a ->
            put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name ?: JSONObject.NULL)
                    .put("pic", a.picUrl ?: JSONObject.NULL)
                    .put("cookies", a.cookies)
                    .put("added", a.addedAt)
                    .put("expired", a.expired),
            )
        }
    }.toString()

    fun decode(text: String): List<FbAccount> = runCatching {
        JSONArray(text).objects().mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            FbAccount(
                id = id,
                name = o.str("name"),
                picUrl = o.str("pic"),
                cookies = o.optString("cookies"),
                addedAt = o.optLong("added"),
                expired = o.optBoolean("expired"),
            )
        }
    }.getOrDefault(emptyList())
}
