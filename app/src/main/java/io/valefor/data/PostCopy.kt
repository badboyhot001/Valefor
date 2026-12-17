package io.valefor.data

/**
 * Formatea el `@creador` y el texto copiado de una publicación para todas las plataformas.
 * Sin dependencias de Android: se prueba en JVM.
 */
object PostCopy {
    private val genericOwners = setOf("instagram", "facebook", "x", "whatsapp", "whatsapp business", "telegram")

    /** Devuelve `@creador` si hay un nombre real del creador, o null si es vacío o genérico. */
    fun creatorHandle(owner: String?, source: String? = null): String? {
        val clean = owner?.trim()?.removePrefix("@")?.trim().orEmpty()
        if (clean.isEmpty() || clean.lowercase() in genericOwners) return null
        return "@$clean"
    }

    /** Texto listo para copiar: `@creador\n<texto>` (sin duplicar si el texto ya empieza por ese `@creador`). */
    fun textWithCreator(owner: String?, caption: String?, source: String? = null): String? {
        val handle = creatorHandle(owner, source)
        val text = caption?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            handle != null && text != null -> {
                val alreadyPrefixed = text.startsWith(handle, ignoreCase = true) &&
                    (text.length == handle.length || !text[handle.length].isLetterOrDigit())
                if (alreadyPrefixed) text else "$handle\n$text"
            }
            text != null -> text
            else -> handle
        }
    }

    fun textWithCreator(post: IgPost): String? = textWithCreator(post.owner, post.caption, post.source)
}
