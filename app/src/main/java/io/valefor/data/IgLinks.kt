package io.valefor.data

import java.math.BigInteger
import java.net.URLDecoder
import java.util.Base64

/** Reconoce enlaces de Instagram (y @usuario) y convierte el código de un post en su id numérico. */
object IgLinks {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val IC = setOf(RegexOption.IGNORE_CASE)

    private val urlRegex = Regex("""https?://(?:[a-z0-9-]+\.)?(?:instagram\.com|instagr\.am)/\S*""", IC)
    private val postRegex = Regex("""(?:instagram\.com|instagr\.am)/(?:[A-Za-z0-9_.]+/)?(?:p|reels?|tv)/([A-Za-z0-9_-]{5,})""", IC)
    private val shareRegex = Regex("""instagram\.com/share/""", IC)
    private val highlightRegex = Regex("""instagram\.com/stories/highlights/(\d+)""", IC)
    private val storyRegex = Regex("""instagram\.com/stories/([A-Za-z0-9_.]+)(?:/(\d+))?""", IC)
    private val shortStoryRegex = Regex("""instagram\.com/s/([A-Za-z0-9_\-=%]+)""", IC)
    private val usernameRegex = Regex("""^@([A-Za-z0-9_.]{1,30})$""")

    sealed interface Link {
        data class Post(val shortcode: String) : Link
        data class Share(val url: String) : Link
        /** Historias de una cuenta. [storyPk] es la historia concreta del enlace, si venía. */
        data class Story(val username: String, val storyPk: String? = null) : Link
        data class Highlight(val id: String) : Link
        data object Unknown : Link
    }

    /** Primer enlace de Instagram dentro de un texto (lo que comparte la app trae texto extra). */
    fun findUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')

    fun parse(input: String): Link {
        val text = input.trim()
        usernameRegex.find(text)?.let { return Link.Story(it.groupValues[1]) }
        // El orden importa: "share/reel/X" o "stories/highlights/X" encajarían también en las reglas genéricas.
        if (shareRegex.containsMatchIn(text)) return Link.Share(text)
        highlightRegex.find(text)?.let { return Link.Highlight(it.groupValues[1]) }
        storyRegex.find(text)?.let { m ->
            return Link.Story(m.groupValues[1], m.groupValues[2].takeIf { it.isNotEmpty() })
        }
        shortStoryRegex.find(text)?.let { m -> decodeShortHighlight(m.groupValues[1])?.let { return Link.Highlight(it) } }
        postRegex.find(text)?.let { return Link.Post(it.groupValues[1]) }
        return Link.Unknown
    }

    /** Los enlaces cortos /s/<código> de destacadas son "highlight:<id>" en base64. */
    private fun decodeShortHighlight(code: String): String? = runCatching {
        val clean = URLDecoder.decode(code, "UTF-8").trimEnd('=')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        val decoded = String(Base64.getUrlDecoder().decode(padded.replace('+', '-').replace('/', '_')))
        decoded.removePrefix("highlight:").takeIf { decoded.startsWith("highlight:") && it.all(Char::isDigit) }
    }.getOrNull()

    /** Código del post (base64 de Instagram) -> id del medio. Los posts privados traen más de 11 letras. */
    fun shortcodeToPk(shortcode: String): BigInteger {
        val base = BigInteger.valueOf(64)
        var pk = BigInteger.ZERO
        for (c in shortcode.take(11)) {
            val i = ALPHABET.indexOf(c)
            require(i >= 0) { "Código de publicación inválido" }
            pk = pk.multiply(base).add(BigInteger.valueOf(i.toLong()))
        }
        return pk
    }
}
