package io.valefor.data

/** Reconoce enlaces de Facebook (vídeos, reels, historias, fotos y publicaciones). */
object FbLinks {
    private val IC = setOf(RegexOption.IGNORE_CASE)
    private val urlRegex = Regex("""https?://(?:[a-z0-9-]+\.)?(?:facebook\.com|fb\.watch)/\S*""", IC)
    private val storyRegex = Regex("""facebook\.com/stories/([^/?#]+)(?:/([^/?#]+))?""", IC)

    data class StoryRef(val bucketId: String, val cardId: String?)

    /** Si el texto (pegado o compartido) contiene un enlace de Facebook. */
    fun matches(text: String): Boolean = urlRegex.containsMatchIn(text.trim())

    /** Primer enlace de Facebook dentro de un texto; compartir desde la app trae texto extra alrededor. */
    fun findUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')

    /** Extrae el id del contenedor de historias y, si viene, el de la historia concreta. */
    fun parseStory(url: String): StoryRef? {
        val m = storyRegex.find(url) ?: return null
        val bucket = m.groupValues[1].takeIf { it.isNotBlank() } ?: return null
        val card = m.groupValues[2].takeIf { it.isNotBlank() }
        return StoryRef(bucket, card)
    }
}
