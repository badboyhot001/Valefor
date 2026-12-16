package io.valefor.data

/**
 * Las 5 plataformas de Valefor, cada una en su propia pestaña inferior.
 * Permite cargar solo lo de la plataforma activa, filtrar el botín reciente por red
 * y saltar automáticamente a la pestaña correcta al compartir o pegar un enlace.
 */
enum class PlatformTab(val title: String, val key: String) {
    Instagram("Instagram", "ig"),
    Facebook("Facebook", "fb"),
    X("X", "x"),
    WhatsApp("WhatsApp", "wa"),
    Telegram("Telegram", "tg");

    companion object {
        fun fromKey(key: String?): PlatformTab =
            entries.firstOrNull { it.key == key } ?: Instagram

        /** Detecta a qué pestaña pertenece un enlace o entrada manual (incluye `@usuario` para Instagram). */
        fun forLink(raw: String): PlatformTab? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            if (XLinks.findUrl(trimmed) != null || XLinks.matches(trimmed)) return X
            if (FbLinks.findUrl(trimmed) != null || FbLinks.matches(trimmed)) return Facebook
            if (IgLinks.findUrl(trimmed) != null) return Instagram
            if (IgLinks.parse(trimmed) !is IgLinks.Link.Unknown) return Instagram
            return null
        }

        /** Plataforma a la que pertenece un resultado invocado. */
        fun forPost(post: IgPost): PlatformTab = when (post.source) {
            "Facebook" -> Facebook
            "X" -> X
            else -> Instagram
        }

        /** Plataforma a la que pertenece una entrada del historial ("Botín reciente"). */
        fun forHistory(entry: HistoryEntry): PlatformTab = when (entry.source) {
            "Facebook" -> Facebook
            "X" -> X
            "WhatsApp" -> WhatsApp
            "Telegram" -> Telegram
            null -> when {
                entry.shortcode.startsWith("wa:") || entry.owner == "WhatsApp" || entry.owner == "WhatsApp Business" -> WhatsApp
                entry.shortcode.startsWith("tg:") -> Telegram
                else -> Instagram
            }
            else -> Instagram
        }
    }
}
