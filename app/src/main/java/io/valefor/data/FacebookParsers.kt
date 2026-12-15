package io.valefor.data

/**
 * Convierte el HTML de una página de Facebook (vídeo, reel o publicación) en un [IgPost]. Sin dependencias
 * de Android: se prueba en JVM. El HTML ya trae el vídeo o la foto: no hace ninguna petición nueva.
 */
object FacebookParsers {

    private data class Rep(
        val url: String,
        val width: Int,
        val height: Int,
        val bandwidth: Long,
        val codecs: String,
        val isVideo: Boolean,
        val videoId: String?,
    )

    private val ogTitle = Regex("""<meta\s+(?:property="og:title"\s+content="([^"]*)"|content="([^"]*)"\s+property="og:title")""")
    private val ogDesc = Regex("""<meta\s+(?:property="og:description"\s+content="([^"]*)"|content="([^"]*)"\s+property="og:description")""")
    private val ogImage = Regex("""<meta\s+(?:property="og:image"\s+content="([^"]*)"|content="([^"]*)"\s+property="og:image")""")
    private val baseUrl = Regex(""""base_url"\s*:\s*"([^"]+)"""")
    private val widthField = Regex(""""width"\s*:\s*(\d+)""")
    private val heightField = Regex(""""height"\s*:\s*(\d+)""")
    private val bandwidthField = Regex(""""bandwidth"\s*:\s*(\d+)""")
    private val codecsField = Regex(""""codecs"\s*:\s*"([^"]+)"""")
    private val mimeField = Regex(""""mime_type"\s*:\s*"([^"]+)"""")
    private val idInUrl = Regex("""(\d{6,})""")
    private val loginForm = Regex("""name="email"[\s\S]{0,400}?name="pass"|name="pass"[\s\S]{0,400}?name="email"""")
    private val efgParam = Regex("""[?&]efg=([^&"]+)""")
    private val videoIdField = Regex(""""video_id"\s*:\s*(\d+)""")
    private val pageTitle = Regex("""<title>([^<]*)</title>""")
    private val profilePic = Regex(""""(https://[^"]*?t1\.6435-9[^"]*)"""")

    /**
     * @usuario y foto de la página del perfil propio (`facebook.com/<id>`, el id numérico de la sesión):
     * esta página no trae og:title ni og:image (no es un vídeo ni una foto compartible), así que el nombre
     * sale del `<title>` y la foto, del único `t1.6435-9` de la página: así etiqueta Facebook la propia,
     * mostrada en grande en la cabecera del perfil, a diferencia de las miniaturas de otras personas.
     */
    fun parseOwnProfile(rawHtml: String): Pair<String?, String?> {
        val html = decode(rawHtml)
        val name = firstGroup(pageTitle, html)?.let(::decode)?.trim()?.takeIf { it.isNotBlank() }
        val pic = firstGroup(profilePic, html)?.let(::decode)?.takeIf { it.isNotBlank() }
        return name to pic
    }

    /**
     * La página de un vídeo de Facebook puede traer, además del pedido, los manifiestos DASH de otros vídeos
     * (sugeridos/relacionados): el parámetro `efg` de cada `base_url` es un JSON en base64 con el "video_id"
     * al que pertenece esa representación. Sirve para no mezclar su vídeo con el audio de otro.
     */
    private fun efgVideoId(url: String): String? {
        val efg = efgParam.find(url)?.groupValues?.get(1) ?: return null
        return runCatching {
            val padded = efg.replace("%3D", "=").replace("%2B", "+").replace("%2F", "/")
            val json = String(java.util.Base64.getDecoder().decode(padded))
            videoIdField.find(json)?.groupValues?.get(1)
        }.getOrNull()
    }

    /**
     * [rawHtml] es el `outerHTML` tal cual lo serializa el navegador: dentro de un atributo, cualquier
     * comilla del JSON que trae embebido sale escapada como entidad (`&quot;`, `&amp;`…). Se decodifica
     * entero una sola vez, antes de buscar nada, para no tener que repetirlo en cada campo.
     * [finalUrl] es la dirección tras redirecciones (p. ej. watch/?v=X -> reel/X/): de ahí sale el id.
     */
    fun parse(rawHtml: String, finalUrl: String): IgPost {
        val html = decode(rawHtml)
        if (loginForm.containsMatchIn(html)) throw FbException.NeedsLogin()

        val title = firstGroup(ogTitle, html)?.let(::decode)?.trim()
        val description = firstGroup(ogDesc, html)?.let(::decode)?.trim()
        val image = firstGroup(ogImage, html)?.let(::decode)

        val matches = baseUrl.findAll(html).toList()
        val allReps = matches.mapIndexedNotNull { i, m ->
            // Cada ventana va del final del "base_url" anterior al principio del siguiente: así nunca se
            // leen los campos de otra representación, aunque el orden de los campos cambie.
            val from = if (i == 0) 0 else matches[i - 1].range.last + 1
            val to = if (i == matches.lastIndex) html.length else matches[i + 1].range.first
            repAround(html, m, from, to)
        }
        // La página puede traer, además del vídeo pedido, los de otros vídeos sugeridos: si se reconoce su
        // id (por la URL) se usan solo esas representaciones, para no unir el vídeo de uno con el audio de
        // otro. Si no, las del primero que aparece en la página, que es el pedido.
        val targetId = idInUrl.find(finalUrl)?.groupValues?.get(1)
        val reps = when {
            targetId != null && allReps.any { it.videoId == targetId } -> allReps.filter { it.videoId == targetId }
            allReps.firstOrNull()?.videoId != null -> allReps.filter { it.videoId == allReps.first().videoId }
            else -> allReps
        }
        val videos = reps.filter { it.isVideo }
        val item = when {
            videos.isNotEmpty() -> {
                val best = videos.maxByOrNull { minOf(it.width, it.height) * 10_000L + it.bandwidth }!!
                MediaItem(
                    index = 0,
                    isVideo = true,
                    url = best.url,
                    thumbUrl = image ?: best.url,
                    width = 0,
                    height = 0,
                    dash = toDashXml(reps),
                    requiresDash = true,
                )
            }
            image != null -> MediaItem(index = 0, isVideo = false, url = image, thumbUrl = image, width = 0, height = 0)
            else -> throw FbException.NotFound()
        }

        return IgPost(
            shortcode = idInUrl.find(finalUrl)?.groupValues?.get(1) ?: System.currentTimeMillis().toString(),
            owner = title?.takeIf { it.isNotBlank() } ?: "Facebook",
            ownerPic = null,
            caption = description?.takeIf { it.isNotBlank() && it != title },
            takenAt = 0,
            items = listOf(item),
            source = "Facebook",
        )
    }

    /**
     * Campos de esta representación, sin mezclarlos con los de la vecina: "codecs" y "height" vienen antes
     * de "base_url" (se busca el más cercano hacia atrás, dentro de [from, inicio]) y el resto, después
     * (el más cercano hacia delante, dentro de [fin, to]).
     */
    private fun repAround(html: String, m: MatchResult, from: Int, to: Int): Rep? {
        val before = html.substring(from, m.range.first)
        val after = html.substring(m.range.last + 1, to)
        val mime = firstGroup(mimeField, after)?.replace("\\/", "/") ?: return null
        val codecs = lastGroup(codecsField, before) ?: return null
        val isVideo = mime.startsWith("video")
        val isAudio = mime.startsWith("audio")
        if (!isVideo && !isAudio) return null
        val url = decode(m.groupValues[1])
        return Rep(
            url = url,
            width = firstGroup(widthField, after)?.toIntOrNull() ?: 0,
            height = lastGroup(heightField, before)?.toIntOrNull() ?: 0,
            bandwidth = firstGroup(bandwidthField, after)?.toLongOrNull() ?: 0,
            codecs = codecs,
            isVideo = isVideo,
            videoId = efgVideoId(url),
        )
    }

    /** Manifiesto DASH sintético (mismo formato que ya lee [Dash]) a partir de las representaciones sueltas. */
    private fun toDashXml(reps: List<Rep>): String {
        fun set(kind: String, list: List<Rep>): String {
            if (list.isEmpty()) return ""
            val items = list.joinToString("") { r ->
                """<Representation bandwidth="${r.bandwidth}" width="${r.width}" height="${r.height}" codecs="${xmlEscape(r.codecs)}"><BaseURL>${xmlEscape(r.url)}</BaseURL></Representation>"""
            }
            return """<AdaptationSet contentType="$kind" mimeType="$kind/mp4">$items</AdaptationSet>"""
        }
        return "<MPD><Period>" + set("video", reps.filter { it.isVideo }) + set("audio", reps.filter { !it.isVideo }) + "</Period></MPD>"
    }

    private fun xmlEscape(s: String) = s.replace("&", "&amp;")

    private fun firstGroup(regex: Regex, text: String): String? =
        regex.find(text)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }

    private fun lastGroup(regex: Regex, text: String): String? =
        regex.findAll(text).lastOrNull()?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }

    /** Entidades HTML (&amp; &quot; &#x2F; …) y escapes JSON (\/ &) que trae el HTML servido por Facebook. */
    private fun decode(raw: String): String =
        raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#x27;", "'")
            .replace("&#x2F;", "/")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("\\/", "/")
            .replace("\\u0026", "&")
}
