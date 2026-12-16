package io.valefor.data

import java.net.URI

/**
 * Parser mínimo de listas HLS fMP4 (`.m3u8`) que usa X para sus vídeos (pistas separadas de vídeo H.264
 * y audio AAC con `#EXT-X-MAP` + segmentos `.m4s`). Sin dependencias de Android: se prueba en JVM.
 */
object Hls {
    data class Stream(val url: String, val width: Int, val height: Int, val bandwidth: Long, val audioGroup: String?)
    data class Pick(val videoPlaylist: String, val audioPlaylist: String?, val width: Int, val height: Int)

    private val attrRegex = Regex("""([A-Z0-9-]+)=("([^"]*)"|([^,]*))""")

    /**
     * Elige la mejor pista de vídeo (y su pista de audio asociada, si viene aparte) de un playlist maestro.
     * Si el texto ya es un playlist de segmentos (`#EXTINF`), devuelve null.
     */
    fun pickMaster(m3u8: String, baseUrl: String, maxQuality: Boolean = true): Pick? {
        val lines = m3u8.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val audioGroups = mutableMapOf<String, String>()
        val streams = mutableListOf<Stream>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.startsWith("#EXT-X-MEDIA:") -> {
                    val attrs = parseAttrs(line.substringAfter(':'))
                    if (attrs["TYPE"] == "AUDIO") {
                        val group = attrs["GROUP-ID"]
                        val uri = attrs["URI"]
                        if (!group.isNullOrBlank() && !uri.isNullOrBlank()) {
                            audioGroups[group] = resolve(baseUrl, uri)
                        }
                    }
                }
                line.startsWith("#EXT-X-STREAM-INF:") -> {
                    val attrs = parseAttrs(line.substringAfter(':'))
                    val nextUrl = lines.getOrNull(i + 1)?.takeIf { !it.startsWith("#") }
                    if (nextUrl != null) {
                        val res = attrs["RESOLUTION"]?.split('x')
                        val w = res?.getOrNull(0)?.toIntOrNull() ?: 0
                        val h = res?.getOrNull(1)?.toIntOrNull() ?: 0
                        val bw = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                        streams += Stream(resolve(baseUrl, nextUrl), w, h, bw, attrs["AUDIO"])
                        i++
                    }
                }
            }
            i++
        }
        if (streams.isEmpty()) return null

        val sorted = streams.sortedWith(compareBy<Stream> { minOf(it.width, it.height) }.thenBy { it.bandwidth })
        val chosen = if (maxQuality) {
            sorted.last()
        } else {
            sorted.lastOrNull { minOf(it.width, it.height) in 1..720 } ?: sorted.last()
        }
        val audio = chosen.audioGroup?.let { audioGroups[it] }
            ?: audioGroups.values.lastOrNull()
        return Pick(chosen.url, audio, chosen.width, chosen.height)
    }

    /** Devuelve la lista ordenada de URLs a descargar de un playlist de segmentos (mapa inicial + chunks). */
    fun parseSegments(m3u8: String, baseUrl: String): List<String> {
        val out = mutableListOf<String>()
        for (raw in m3u8.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-MAP:")) {
                val uri = parseAttrs(line.substringAfter(':'))["URI"]
                if (!uri.isNullOrBlank()) out += resolve(baseUrl, uri)
            } else if (!line.startsWith("#")) {
                out += resolve(baseUrl, line)
            }
        }
        return out
    }

    private fun parseAttrs(raw: String): Map<String, String> =
        attrRegex.findAll(raw).associate { m ->
            val key = m.groupValues[1]
            val value = m.groupValues[3].ifEmpty { m.groupValues[4] }
            key to value
        }

    fun resolve(baseUrl: String, ref: String): String = runCatching {
        URI(baseUrl).resolve(ref).toString()
    }.getOrDefault(ref)
}
