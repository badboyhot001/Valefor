package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Una cuenta de X (antes Twitter) vinculada en este móvil, igual que [Account] y [FbAccount]:
 * la sesión completa se guarda cifrada con [Vault] y nunca sale del móvil.
 */
data class XAccount(
    val id: String,
    val username: String?,
    val fullName: String?,
    val picUrl: String?,
    val cookies: String,
    val addedAt: Long,
    /** X rechazó esta sesión (cierre en otro sitio, caducada): hay que volver a entrar. */
    val expired: Boolean = false,
) {
    val label: String get() = username?.let { "@$it" } ?: fullName ?: "Cuenta $id"
    val hasSession: Boolean get() = sessionCookie != null && !expired
    val sessionCookie: String? get() = parseCookies(cookies).firstOrNull { it.first == "auth_token" }?.second?.takeIf { it.isNotBlank() }
}

object XAccountCodec {
    fun encode(list: List<XAccount>): String = JSONArray().apply {
        list.forEach { a ->
            put(
                JSONObject()
                    .put("id", a.id)
                    .put("user", a.username ?: JSONObject.NULL)
                    .put("name", a.fullName ?: JSONObject.NULL)
                    .put("pic", a.picUrl ?: JSONObject.NULL)
                    .put("cookies", a.cookies)
                    .put("added", a.addedAt)
                    .put("expired", a.expired),
            )
        }
    }.toString()

    fun decode(text: String): List<XAccount> = runCatching {
        JSONArray(text).objects().mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            XAccount(
                id = id,
                username = o.str("user"),
                fullName = o.str("name"),
                picUrl = o.str("pic"),
                cookies = o.optString("cookies"),
                addedAt = o.optLong("added"),
                expired = o.optBoolean("expired"),
            )
        }
    }.getOrDefault(emptyList())
}
