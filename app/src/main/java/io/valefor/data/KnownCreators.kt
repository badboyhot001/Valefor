package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject

/** Sugerencia de cuenta para buscar historias manualmente aunque no aparezca en los 120 de la bandeja. */
data class CreatorSuggestion(
    val username: String,
    val fullName: String? = null,
    val picUrl: String? = null,
    /** True si vino de una búsqueda manual reciente (permite quitarla con un toque en ×). */
    val removable: Boolean = false,
)

/**
 * Memoria local y autocompletado de cuentas de Instagram para el buscador de historias.
 * Combina búsquedas manuales, favoritos, creadores del botín y cuentas vistas antes en la bandeja,
 * sin hacer ninguna petición extra a Instagram.
 */
object StorySuggestions {
    const val MAX_MANUAL = 50
    const val MAX_SEEN = 300
    private val igUsernameRegex = Regex("^[A-Za-z0-9_.]{1,30}$")

    fun cleanUsername(raw: String): String? {
        val clean = raw.trim().removePrefix("@").trim()
        return clean.takeIf { igUsernameRegex.matches(it) }
    }

    /** Añade [username] al principio del historial manual (sin duplicados por mayúsculas). */
    fun rememberManual(current: List<String>, username: String): List<String> {
        val clean = cleanUsername(username) ?: return current
        return (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_MANUAL)
    }

    fun forgetManual(current: List<String>, username: String): List<String> =
        current.filterNot { it.equals(username.trim().removePrefix("@"), ignoreCase = true) }

    /** Mezcla las cuentas recibidas en la bandeja actual en la memoria local de cuentas conocidas. */
    fun mergeSeen(current: List<CreatorSuggestion>, tray: List<StoryReel>): List<CreatorSuggestion> {
        if (tray.isEmpty()) return current
        val fresh = tray.mapNotNull { r ->
            val u = cleanUsername(r.username) ?: return@mapNotNull null
            CreatorSuggestion(username = u, fullName = r.fullName?.takeIf { it.isNotBlank() })
        }
        val freshKeys = fresh.map { it.username.lowercase() }.toSet()
        return (fresh + current.filterNot { it.username.lowercase() in freshKeys }).take(MAX_SEEN)
    }

    /**
     * Genera sugerencias para el buscador de historias de Instagram.
     * - Con consulta vacía: devuelve las cuentas buscadas manualmente (que no estén ya duplicadas en otra parte).
     * - Con consulta escrita: filtra todas las fuentes (manuales, favoritos, historial y bandeja previa)
     *   excluyendo las que ya están visibles en [visibleInTray], priorizando coincidencias al principio.
     */
    fun suggest(
        query: String,
        manual: List<String>,
        favorites: List<Favorite>,
        historyOwners: List<String>,
        seenTray: List<CreatorSuggestion>,
        visibleInTray: Set<String>,
        limit: Int = 8,
    ): List<CreatorSuggestion> {
        val visibleLower = visibleInTray.mapTo(mutableSetOf()) { it.lowercase() }
        val metaByKey = LinkedHashMap<String, CreatorSuggestion>()
        seenTray.forEach { s -> metaByKey.putIfAbsent(s.username.lowercase(), s) }
        favorites.forEach { f ->
            val key = f.username.lowercase()
            metaByKey[key] = CreatorSuggestion(f.username, f.fullName, f.picUrl)
        }

        val tokens = StoryFilter.normalize(query)
            .split(' ')
            .map { it.removePrefix("@") }
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) {
            return manual.mapNotNull { u ->
                val clean = cleanUsername(u) ?: return@mapNotNull null
                val meta = metaByKey[clean.lowercase()]
                CreatorSuggestion(
                    username = meta?.username ?: clean,
                    fullName = meta?.fullName,
                    picUrl = meta?.picUrl,
                    removable = true,
                )
            }.take(limit)
        }

        val combined = LinkedHashMap<String, CreatorSuggestion>()
        fun add(item: CreatorSuggestion) {
            val key = item.username.lowercase()
            if (key in visibleLower) return
            val existing = combined[key]
            if (existing == null) {
                combined[key] = item
            } else {
                combined[key] = existing.copy(
                    fullName = existing.fullName ?: item.fullName,
                    picUrl = existing.picUrl ?: item.picUrl,
                    removable = existing.removable || item.removable,
                )
            }
        }

        manual.forEach { u ->
            cleanUsername(u)?.let { clean ->
                val meta = metaByKey[clean.lowercase()]
                add(CreatorSuggestion(meta?.username ?: clean, meta?.fullName, meta?.picUrl, removable = true))
            }
        }
        favorites.forEach { f ->
            cleanUsername(f.username)?.let { clean ->
                add(CreatorSuggestion(clean, f.fullName, f.picUrl))
            }
        }
        historyOwners.forEach { owner ->
            cleanUsername(owner)?.let { clean ->
                val meta = metaByKey[clean.lowercase()]
                add(CreatorSuggestion(meta?.username ?: clean, meta?.fullName, meta?.picUrl))
            }
        }
        seenTray.forEach { s -> add(s) }

        val firstToken = tokens.first()
        return combined.values
            .filter { c ->
                val hay = buildString {
                    append(StoryFilter.normalize(c.username))
                    c.fullName?.takeIf { it.isNotBlank() }?.let {
                        append(' ')
                        append(StoryFilter.normalize(it))
                    }
                }
                tokens.all { it in hay }
            }
            .sortedWith(
                compareByDescending<CreatorSuggestion> { it.removable }
                    .thenByDescending { StoryFilter.normalize(it.username).startsWith(firstToken) }
                    .thenBy { it.username.lowercase() },
            )
            .take(limit)
    }

    fun encodeManual(list: List<String>): String = JSONArray().apply {
        list.take(MAX_MANUAL).forEach(::put)
    }.toString()

    fun decodeManual(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> cleanUsername(arr.optString(i)) }.distinctBy { it.lowercase() }
        }.getOrDefault(emptyList())
    }

    fun encodeSeen(list: List<CreatorSuggestion>): String = JSONArray().apply {
        list.take(MAX_SEEN).forEach { s ->
            put(
                JSONObject().apply {
                    put("u", s.username)
                    if (!s.fullName.isNullOrBlank()) put("n", s.fullName)
                },
            )
        }
    }.toString()

    fun decodeSeen(raw: String?): List<CreatorSuggestion> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val u = cleanUsername(o.str("u").orEmpty()) ?: return@mapNotNull null
                CreatorSuggestion(username = u, fullName = o.str("n"))
            }.distinctBy { it.username.lowercase() }
        }.getOrDefault(emptyList())
    }
}
