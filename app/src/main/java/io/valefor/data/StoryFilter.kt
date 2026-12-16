package io.valefor.data

import java.text.Normalizer

/**
 * Filtra cuentas en la bandeja de historias (Instagram, Facebook…) por @usuario o nombre visible.
 * Ignora mayúsculas, tildes y el prefijo `@`, y admite varias palabras sueltas.
 */
object StoryFilter {
    private val combiningMarks = Regex("\\p{Mn}+")

    fun filter(tray: List<StoryReel>, query: String): List<StoryReel> {
        val tokens = normalize(query)
            .split(' ')
            .map { it.removePrefix("@") }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return tray
        return tray.filter { reel ->
            val haystack = buildString {
                append(normalize(reel.username))
                reel.fullName?.takeIf { it.isNotBlank() }?.let {
                    append(' ')
                    append(normalize(it))
                }
            }
            tokens.all { it in haystack }
        }
    }

    internal fun normalize(text: String): String =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .lowercase()
}
