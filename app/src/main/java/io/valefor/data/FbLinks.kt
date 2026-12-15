package io.valefor.data

/** Reconoce enlaces de Facebook (vídeos, reels, fotos y publicaciones). */
object FbLinks {
    private val IC = setOf(RegexOption.IGNORE_CASE)
    private val urlRegex = Regex("""https?://(?:[a-z0-9-]+\.)?(?:facebook\.com|fb\.watch)/\S*""", IC)

    /** Si el texto (pegado o compartido) contiene un enlace de Facebook. */
    fun matches(text: String): Boolean = urlRegex.containsMatchIn(text.trim())

    /** Primer enlace de Facebook dentro de un texto; compartir desde la app trae texto extra alrededor. */
    fun findUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')
}
