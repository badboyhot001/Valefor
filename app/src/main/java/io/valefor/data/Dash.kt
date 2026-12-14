package io.valefor.data

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Manifiesto DASH de un vídeo de Instagram (`video_dash_manifest`). Instagram da el MP4 directo a 720p como
 * mucho; en el DASH suele haber 1080p, con la imagen y el audio en archivos separados que luego se unen.
 * Sin dependencias de Android: se prueba en JVM.
 */
object Dash {
    data class Rep(val url: String, val bandwidth: Long, val width: Int, val height: Int, val codecs: String, val isVideo: Boolean)

    data class Pick(val video: Rep, val audio: Rep?)

    /** Códecs que el MP4 de Android sabe meter sin recodificar. */
    private val MUXABLE_VIDEO = listOf("avc1", "avc3", "hvc1", "hev1")
    private val MUXABLE_AUDIO = listOf("mp4a")

    fun parse(xml: String): List<Rep> = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // Sin entidades externas: el XML viene de fuera.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val sets = doc.getElementsByTagName("AdaptationSet")
        buildList {
            for (i in 0 until sets.length) {
                val set = sets.item(i) as Element
                val reps = set.getElementsByTagName("Representation")
                for (j in 0 until reps.length) {
                    val rep = reps.item(j) as Element
                    val url = rep.getElementsByTagName("BaseURL").item(0)?.textContent?.trim().orEmpty()
                    if (url.isEmpty()) continue
                    val mime = rep.attr("mimeType") ?: set.attr("mimeType").orEmpty()
                    val type = set.attr("contentType") ?: mime.substringBefore('/')
                    add(
                        Rep(
                            url = url,
                            bandwidth = rep.attr("bandwidth")?.toLongOrNull() ?: 0,
                            width = rep.attr("width")?.toIntOrNull() ?: set.attr("width")?.toIntOrNull() ?: 0,
                            height = rep.attr("height")?.toIntOrNull() ?: set.attr("height")?.toIntOrNull() ?: 0,
                            codecs = rep.attr("codecs") ?: set.attr("codecs").orEmpty(),
                            isVideo = type == "video",
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    /**
     * El mejor vídeo que Android pueda unir (más alto y, a igual altura, más bitrate) y el mejor audio.
     * Null si el DASH no mejora lo que ya da el MP4 directo, cuyo lado corto es [currentShortSide]
     * (720 en un reel vertical de 720x1280).
     */
    fun best(xml: String, currentShortSide: Int): Pick? {
        val reps = parse(xml)
        val video = reps.filter { r -> r.isVideo && MUXABLE_VIDEO.any { r.codecs.startsWith(it) } }
            .maxWithOrNull(compareBy<Rep> { minOf(it.width, it.height) }.thenBy { it.bandwidth })
            ?: return null
        if (minOf(video.width, video.height) <= currentShortSide) return null
        val audio = reps.filter { r -> !r.isVideo && MUXABLE_AUDIO.any { r.codecs.startsWith(it) } }.maxByOrNull { it.bandwidth }
        return Pick(video, audio)
    }

    private fun Element.attr(name: String): String? = getAttribute(name).takeIf { it.isNotEmpty() }
}
