package io.valefor.data

import kotlin.math.PI

/** Reconoce enlaces de X (antes Twitter) y calcula el token del endpoint público de embeds. */
object XLinks {
    private val IC = setOf(RegexOption.IGNORE_CASE)
    private val urlRegex = Regex(
        """https?://(?:(?:www|mobile|m)\.)?(?:x\.com|twitter\.com|vxtwitter\.com|fxtwitter\.com|fixupx\.com|t\.co)/\S*""",
        IC,
    )
    private val statusRegex = Regex(
        """(?:x\.com|twitter\.com|vxtwitter\.com|fxtwitter\.com|fixupx\.com)/(?:i(?:/web)?|[A-Za-z0-9_]+)/status(?:es)?/(\d+)""",
        IC,
    )
    private val shortRegex = Regex("""https?://t\.co/[A-Za-z0-9]+""", IC)

    /** Si el texto (pegado o compartido) contiene un enlace de X / Twitter. */
    fun matches(text: String): Boolean = urlRegex.containsMatchIn(text.trim())

    /** Primer enlace de X dentro de un texto (compartir desde la app suele traer texto extra). */
    fun findUrl(text: String): String? =
        urlRegex.find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')

    /** Id numérico del post (`/status/<id>`). Null si no apunta a un post concreto. */
    fun statusId(url: String): String? = statusRegex.find(url)?.groupValues?.get(1)

    fun isShortLink(url: String): Boolean = shortRegex.containsMatchIn(url)

    /**
     * Token determinista que calcula el propio script oficial de embeds de X (`widgets.js`):
     * `((Number(id) / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, '')`.
     */
    fun syndicationToken(id: String): String {
        val n = id.toDoubleOrNull() ?: return ""
        val value = (n / 1e15) * PI
        val digits = "0123456789abcdefghijklmnopqrstuvwxyz"
        val sb = StringBuilder()
        val intPart = value.toLong()
        sb.append(intPart.toString(36))
        var frac = value - intPart
        repeat(12) {
            frac *= 36.0
            val d = frac.toInt().coerceIn(0, 35)
            sb.append(digits[d])
            frac -= d
        }
        return sb.toString().replace("0", "")
    }
}
