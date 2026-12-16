package io.valefor.data

import java.security.MessageDigest

/** Reglas puras para historias de Telegram Web (sin dependencias de Android: se prueban en JVM). */
object TgRules {
    const val SUBDIR = "Telegram"
    const val WEB_URL = "https://web.telegram.org/k/"

    fun safeOwner(raw: String?): String =
        raw.orEmpty()
            .replace(Regex("""[/\\:*?"<>|\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(40)
            .ifBlank { "Telegram" }

    fun mimeFor(isVideo: Boolean, rawMime: String?): String {
        val clean = rawMime?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            clean == "video/mp4" -> "video/mp4"
            clean == "video/webm" -> "video/webm"
            clean == "image/jpeg" || clean == "image/jpg" -> "image/jpeg"
            clean == "image/png" -> "image/png"
            clean == "image/webp" -> "image/webp"
            isVideo -> "video/mp4"
            else -> "image/jpeg"
        }
    }

    fun extFor(isVideo: Boolean, mime: String): String = when (mime) {
        "video/webm" -> "webm"
        "video/mp4" -> "mp4"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/jpeg" -> "jpg"
        else -> if (isVideo) "mp4" else "jpg"
    }

    /** Nombre estable en DCIM/Valefor/Telegram: `<autor>_estado_<hash>.<ext>` para evitar duplicados. */
    fun fileName(owner: String, mediaKey: String, isVideo: Boolean, rawMime: String?): String {
        val mime = mimeFor(isVideo, rawMime)
        val ext = extFor(isVideo, mime)
        val baseOwner = safeOwner(owner)
        val hash = shortHash(mediaKey)
        return "${baseOwner}_estado_$hash.$ext"
    }

    fun shortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}
