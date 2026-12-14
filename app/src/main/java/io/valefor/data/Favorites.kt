package io.valefor.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Una cuenta marcada con la estrella. [newestSeen] es la publicación más reciente que ya viste en su perfil;
 * [newestKnown], la más reciente que Valefor sabe que existe. Si la segunda es mayor, hay algo nuevo.
 */
data class Favorite(
    val username: String,
    val pk: String? = null,
    val fullName: String? = null,
    val picUrl: String? = null,
    val newestSeen: Long = 0,
    val newestKnown: Long = 0,
    val checkedAt: Long = 0,
) {
    val hasNew: Boolean get() = newestKnown > newestSeen
}

/** Lectura y escritura en JSON. Sin Android: se prueba en JVM. */
object FavoritesCodec {
    fun encode(list: List<Favorite>): String = JSONArray().apply {
        list.forEach {
            put(
                JSONObject().put("u", it.username).put("pk", it.pk).put("n", it.fullName).put("pic", it.picUrl)
                    .put("seen", it.newestSeen).put("known", it.newestKnown).put("checked", it.checkedAt),
            )
        }
    }.toString()

    fun decode(text: String?): List<Favorite> = runCatching {
        JSONArray(text ?: return emptyList()).objects().mapNotNull { o ->
            Favorite(
                username = o.str("u") ?: return@mapNotNull null,
                pk = o.str("pk"),
                fullName = o.str("n"),
                picUrl = o.str("pic"),
                newestSeen = o.optLong("seen"),
                newestKnown = o.optLong("known"),
                checkedAt = o.optLong("checked"),
            )
        }
    }.getOrDefault(emptyList())
}

/** Favoritos guardados en este móvil. Son los mismos para todas tus cuentas. */
class FavoritesStore(private val prefs: Prefs) {
    private val _list = MutableStateFlow(FavoritesCodec.decode(prefs.favorites))
    val list: StateFlow<List<Favorite>> = _list.asStateFlow()

    fun get(username: String): Favorite? = _list.value.firstOrNull { it.username.equals(username, ignoreCase = true) }

    /** Añade o quita la estrella. Devuelve si queda como favorito. */
    @Synchronized
    fun toggle(user: IgUser, newest: Long): Boolean {
        val now = get(user.username)
        if (now != null) {
            save(_list.value - now)
            return false
        }
        val fav = Favorite(user.username, user.pk, user.fullName, user.picUrl, newestSeen = newest, newestKnown = newest, checkedAt = System.currentTimeMillis())
        save(listOf(fav) + _list.value)
        return true
    }

    /** Abriste su perfil: lo que había ya está visto, y de paso se refrescan foto y nombre. */
    @Synchronized
    fun seen(user: IgUser, newest: Long) = update(user.username) {
        val top = maxOf(newest, it.newestKnown)
        it.copy(pk = user.pk ?: it.pk, fullName = user.fullName ?: it.fullName, picUrl = user.picUrl ?: it.picUrl,
            newestSeen = top, newestKnown = top, checkedAt = System.currentTimeMillis())
    }

    /** Revisión de novedades: se apunta lo más reciente que hay, sin marcarlo como visto. */
    @Synchronized
    fun known(user: IgUser, newest: Long) = update(user.username) {
        it.copy(pk = user.pk ?: it.pk, fullName = user.fullName ?: it.fullName, picUrl = user.picUrl ?: it.picUrl,
            newestKnown = maxOf(newest, it.newestKnown), checkedAt = System.currentTimeMillis())
    }

    @Synchronized
    fun remove(username: String) = save(_list.value.filterNot { it.username.equals(username, ignoreCase = true) })

    private fun update(username: String, f: (Favorite) -> Favorite) {
        val cur = get(username) ?: return
        save(_list.value.map { if (it === cur) f(it) else it })
    }

    private fun save(list: List<Favorite>) {
        _list.value = list
        prefs.favorites = FavoritesCodec.encode(list)
    }
}
