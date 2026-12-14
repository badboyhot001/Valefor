package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Una cuenta de Instagram vinculada en este móvil. [cookies] es la sesión completa ("a=b; c=d"), tal cual la
 * guarda el navegador interno; se usa para volver a esa cuenta sin repetir el login. Nunca sale del móvil y se
 * guarda cifrada con una clave del Android Keystore ([Vault]).
 */
data class Account(
    val id: String,
    val username: String?,
    val fullName: String?,
    val picUrl: String?,
    val cookies: String,
    val addedAt: Long,
    /** Instagram rechazó esta sesión (la cerraste en otro sitio o caducó): hay que volver a entrar. */
    val expired: Boolean = false,
) {
    val profile: Profile get() = Profile(username, fullName, picUrl)
    val label: String get() = profile.displayName ?: "Cuenta $id"

    /** Sin la cookie de sesión no se puede volver a ella: hay que entrar de nuevo. */
    val hasSession: Boolean get() = sessionCookie != null && !expired

    val sessionCookie: String? get() = parseCookies(cookies).firstOrNull { it.first == "sessionid" }?.second?.takeIf { it.isNotBlank() }
}

object AccountCodec {
    fun encode(list: List<Account>): String = JSONArray().apply {
        list.forEach { a ->
            put(
                JSONObject()
                    .put("id", a.id)
                    .put("username", a.username ?: JSONObject.NULL)
                    .put("full_name", a.fullName ?: JSONObject.NULL)
                    .put("pic", a.picUrl ?: JSONObject.NULL)
                    .put("cookies", a.cookies)
                    .put("added", a.addedAt)
                    .put("expired", a.expired),
            )
        }
    }.toString()

    fun decode(text: String): List<Account> = runCatching {
        JSONArray(text).objects().mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            Account(
                id = id,
                username = o.str("username"),
                fullName = o.str("full_name"),
                picUrl = o.str("pic"),
                cookies = o.optString("cookies"),
                addedAt = o.optLong("added"),
                expired = o.optBoolean("expired"),
            )
        }
    }.getOrDefault(emptyList())
}

/** "a=b; c=d=e" -> [(a,b), (c,d=e)]. Ignora trozos sin nombre. */
fun parseCookies(header: String): List<Pair<String, String>> =
    header.split(';')
        .map { it.trim() }
        .filter { '=' in it }
        .map { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        .filter { it.first.isNotEmpty() }
