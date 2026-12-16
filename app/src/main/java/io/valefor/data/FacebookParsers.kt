package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Convierte el HTML de una página de Facebook (vídeo, reel, historia o publicación) en un [IgPost]. Sin
 * dependencias de Android: se prueba en JVM. El HTML ya trae el vídeo o la foto: no hace ninguna petición nueva.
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
    private val jsonScript = Regex("""<script[^>]*type="application/json"[^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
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
    private val genericFbTitle = Regex("""^(?:\(\d+\+?\)\s*)?Facebook$""", RegexOption.IGNORE_CASE)
    private val profilePic = Regex(""""(https://[^"]*?t1\.6435-9[^"]*)"""")

    /**
     * Nombre y foto de la cuenta activa de Facebook.
     *
     * En la vista de escritorio cualquier página de Facebook incrusta en `<script type="application/json">`
     * dos bloques fiables con los datos del usuario conectado:
     * - `CurrentUserInitialData` (`NAME`, `USER_ID`/`ACCOUNT_ID`)
     * - `viewer.actor` (`id`, `profile_picture.uri`)
     * Si no están (HTML móvil clásico), recurre al `<title>` (descartando títulos genéricos como
     * «Facebook» o «(20+) Facebook») y a la foto `t1.6435-9` de la cabecera.
     */
    fun parseOwnProfile(rawHtml: String, userId: String? = null): Pair<String?, String?> {
        var name: String? = null
        var pic: String? = null

        for (m in jsonScript.findAll(rawHtml)) {
            val body = m.groupValues[1]
            val hasUser = "CurrentUserInitialData" in body
            val hasViewer = "\"viewer\"" in body && "\"actor\"" in body && "profile_picture" in body
            if (!hasUser && !hasViewer) continue
            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
            if (name == null && hasUser) name = findCurrentUserName(root, userId)
            if (pic == null && hasViewer) pic = findViewerAvatar(root, userId)
            if (name != null && pic != null) return name to pic
        }

        val html = decode(rawHtml)
        if (name == null) {
            name = firstGroup(pageTitle, html)?.let(::decode)?.trim()
                ?.replace(Regex("""^\(\d+\+?\)\s*"""), "")
                ?.removeSuffix(" | Facebook")
                ?.trim()
                ?.takeIf { it.isNotBlank() && !genericFbTitle.matches(it) }
        }
        if (pic == null) {
            pic = firstGroup(profilePic, html)?.let(::decode)?.takeIf { it.isNotBlank() }
        }
        return name to pic
    }

    private fun findCurrentUserName(value: Any?, userId: String?): String? {
        when (value) {
            is JSONArray -> {
                if (value.length() >= 3 && value.optString(0) == "CurrentUserInitialData") {
                    val data = value.optJSONObject(2)
                    val uid = data?.str("USER_ID") ?: data?.str("ACCOUNT_ID")
                    if (userId == null || uid == null || uid == userId) {
                        data?.str("NAME")?.let { return it }
                    }
                }
                for (i in 0 until value.length()) {
                    findCurrentUserName(value.opt(i), userId)?.let { return it }
                }
            }
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    findCurrentUserName(value.opt(keys.next()), userId)?.let { return it }
                }
            }
        }
        return null
    }

    private fun findViewerAvatar(value: Any?, userId: String?): String? {
        when (value) {
            is JSONObject -> {
                val actor = value.optJSONObject("viewer")?.optJSONObject("actor")
                if (actor != null) {
                    val aid = actor.str("id")
                    if (userId == null || aid == null || aid == userId) {
                        actor.optJSONObject("profile_picture")?.str("uri")?.let { return it }
                    }
                }
                val keys = value.keys()
                while (keys.hasNext()) {
                    findViewerAvatar(value.opt(keys.next()), userId)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    findViewerAvatar(value.opt(i), userId)?.let { return it }
                }
            }
        }
        return null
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

        // Historias: Facebook entrega el contenedor completo en <script type="application/json"> (vista escritorio).
        // Se lee desde rawHtml antes de decode() para no romper el JSON ni el XML DASH incrustado.
        val storyRef = FbLinks.parseStory(finalUrl)
        if (storyRef != null) {
            return parseStories(rawHtml, storyRef) ?: throw FbException.NotFound()
        }

        val title = firstGroup(ogTitle, html)?.let(::decode)?.trim()
        val description = firstGroup(ogDesc, html)?.let(::decode)?.trim()
        val image = firstGroup(ogImage, html)?.let(::decode)

        // Álbumes y publicaciones multi-foto (o foto única en vista escritorio): vienen en <script type="application/json">.
        parseAlbum(rawHtml, finalUrl, title, description)?.let { return it }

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
     * Bandeja de historias activas de Facebook (`unified_stories_buckets`) incrustada en `<script type="application/json">`
     * de la vista de escritorio. Descarta contenedores sin tarjetas activas (como el propio cuando no publicaste).
     */
    fun parseStoryTray(rawHtml: String): List<StoryReel> {
        if (loginForm.containsMatchIn(decode(rawHtml))) throw FbException.NeedsLogin()
        val seenIds = mutableSetOf<String>()
        val reels = mutableListOf<StoryReel>()
        for (m in jsonScript.findAll(rawHtml)) {
            val body = m.groupValues[1]
            if ("unified_stories_buckets" !in body) continue
            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
            val bucketLists = mutableListOf<JSONArray>()
            collectBucketEdges(root, bucketLists)
            for (edges in bucketLists) {
                for (edge in edges.objects()) {
                    val node = edge.optJSONObject("node") ?: continue
                    val id = node.str("id") ?: continue
                    val cardEdges = bucketEdges(node)
                    if (cardEdges.isEmpty()) continue
                    if (!seenIds.add(id)) continue
                    val ownerObj = node.optJSONObject("story_bucket_owner") ?: node.optJSONObject("owner")
                    val name = ownerObj?.str("name") ?: continue
                    val pic = node.optJSONObject("owner")?.optJSONObject("profile_picture")?.str("uri")
                        ?: ownerObj.optJSONObject("profile_picture")?.str("uri")
                        ?: ownerObj.optJSONObject("placeholder_picture")?.str("uri")
                    val cardNodes = cardEdges.mapNotNull { it.optJSONObject("node") }
                    val mediaIds = cardNodes.mapNotNull { it.str("id") }
                    val latestAt = cardNodes.maxOfOrNull { it.optLong("creation_time") } ?: 0L
                    val seen = cardNodes.isNotEmpty() && cardNodes.all {
                        it.optJSONObject("story_card_seen_state")?.optBoolean("is_seen_by_viewer", false) == true
                    }
                    reels += StoryReel(
                        userId = id,
                        username = name,
                        picUrl = pic,
                        latestAt = latestAt,
                        seen = seen,
                        count = cardNodes.size,
                        mediaIds = mediaIds,
                    )
                }
            }
        }
        return reels
    }

    private fun collectBucketEdges(value: Any?, out: MutableList<JSONArray>) {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("unified_stories_buckets")?.optJSONArray("edges")?.let { out += it }
                val keys = value.keys()
                while (keys.hasNext()) collectBucketEdges(value.opt(keys.next()), out)
            }
            is JSONArray -> {
                for (i in 0 until value.length()) collectBucketEdges(value.opt(i), out)
            }
        }
    }

    private data class AlbumCandidate(
        val postId: String?,
        val owner: String?,
        val ownerPic: String?,
        val caption: String?,
        val takenAt: Long,
        val items: List<MediaItem>,
        val matched: Boolean,
    )

    /**
     * Álbumes y publicaciones de varias fotos (o foto única en vista escritorio) de Facebook:
     * busca en `<script type="application/json">` los `all_subattachments` / `subattachments` del post
     * que coincida con la URL (descartando anuncios y publicaciones sugeridas).
     */
    private fun parseAlbum(rawHtml: String, finalUrl: String, ogTitle: String?, ogDesc: String?): IgPost? {
        val token = FbLinks.postToken(finalUrl)
        val candidates = mutableListOf<AlbumCandidate>()
        for (m in jsonScript.findAll(rawHtml)) {
            val body = m.groupValues[1]
            if ("all_subattachments" !in body && "subattachments" !in body && "viewer_image" !in body && "photo_image" !in body) continue
            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
            collectAlbumCandidates(root, token, candidates)
        }
        if (candidates.isEmpty()) return null

        val best = candidates.filter { it.matched }.maxByOrNull { it.items.size }
            ?: candidates.filter { it.items.size >= 2 }.maxByOrNull { it.items.size }
            ?: return null

        val owner = best.owner?.takeIf { it.isNotBlank() }
            ?: ogTitle?.takeIf { it.isNotBlank() && !genericFbTitle.matches(it) }
            ?: "Facebook"
        val caption = best.caption?.takeIf { it.isNotBlank() && it != owner }
            ?: ogDesc?.takeIf { it.isNotBlank() && it != owner }

        return IgPost(
            shortcode = best.postId ?: token ?: idInUrl.find(finalUrl)?.groupValues?.get(1) ?: System.currentTimeMillis().toString(),
            owner = owner,
            ownerPic = best.ownerPic,
            caption = caption,
            takenAt = best.takenAt,
            items = best.items.mapIndexed { i, it -> it.copy(index = i, takenAt = best.takenAt) },
            source = "Facebook",
        )
    }

    private fun collectAlbumCandidates(value: Any?, token: String?, out: MutableList<AlbumCandidate>) {
        when (value) {
            is JSONObject -> {
                if (value.has("rhc_ad") || (!value.isNull("sponsored_data") && value.opt("sponsored_data") != null)) {
                    return
                }
                val atts = value.optJSONArray("attachments")?.objects()
                if (!atts.isNullOrEmpty()) {
                    extractAlbumFromStory(value, atts, token)?.let { out += it }
                }
                val keys = value.keys()
                while (keys.hasNext()) {
                    collectAlbumCandidates(value.opt(keys.next()), token, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) collectAlbumCandidates(value.opt(i), token, out)
            }
        }
    }

    private fun extractAlbumFromStory(story: JSONObject, atts: List<JSONObject>, token: String?): AlbumCandidate? {
        val postId = story.str("post_id")
        val storyUrl = story.str("url")
        val takenAt = story.optLong("creation_time")
        var matched = token != null && (postId == token || storyUrl?.contains(token) == true)
        val seenKeys = mutableSetOf<String>()
        val items = mutableListOf<MediaItem>()

        for (att in atts) {
            val inner = att.optJSONObject("styles")?.optJSONObject("attachment") ?: att
            val attUrl = inner.str("url") ?: att.str("url")
            if (token != null && attUrl?.contains(token) == true) matched = true

            val subNodes = (inner.optJSONObject("all_subattachments") ?: inner.optJSONObject("subattachments")
                ?: att.optJSONObject("all_subattachments") ?: att.optJSONObject("subattachments"))
                ?.optJSONArray("nodes")?.objects().orEmpty()

            if (subNodes.isNotEmpty()) {
                for (n in subNodes) {
                    if (!n.isNull("ad_creative_image") && n.opt("ad_creative_image") != null) continue
                    val nodeUrl = n.str("url")
                    val media = n.optJSONObject("media") ?: continue
                    val mid = media.str("id")
                    if (token != null && (mid == token || nodeUrl?.contains(token) == true)) matched = true
                    val item = albumMediaItem(media, items.size, takenAt) ?: continue
                    val dedupKey = mid ?: item.url.substringBefore('?')
                    if (seenKeys.add(dedupKey)) items += item
                }
            } else {
                // Publicación de una sola foto (p. ej. /share/p/...) en vista escritorio.
                val media = inner.optJSONObject("media") ?: att.optJSONObject("media")
                if (media != null) {
                    val mid = media.str("id")
                    if (token != null && mid == token) matched = true
                    if (matched) {
                        val item = albumMediaItem(media, items.size, takenAt)
                        if (item != null && seenKeys.add(mid ?: item.url.substringBefore('?'))) {
                            items += item
                        }
                    }
                }
            }
        }

        if (items.isEmpty()) return null
        if (!matched && items.size < 2) return null

        val actor = story.optJSONArray("actors")?.optJSONObject(0)
        val owningProfile = story.optJSONObject("feedback")?.optJSONObject("owning_profile")
        val owner = actor?.str("name") ?: owningProfile?.str("name")
        val ownerPic = actor?.optJSONObject("profile_picture")?.str("uri")
        val caption = findStoryMessage(story)
        return AlbumCandidate(postId, owner, ownerPic, caption, takenAt, items, matched)
    }

    private fun albumMediaItem(media: JSONObject, index: Int, takenAt: Long): MediaItem? {
        val type = media.str("__typename")
        val vdr = media.optJSONObject("videoDeliveryResponseFragment")?.optJSONObject("videoDeliveryResponseResult")
        if (type == "Video" || vdr != null || media.str("dash_manifest") != null || media.str("playable_url") != null) {
            return storyMediaItem(media, index, media.str("id"), null, takenAt, null)?.copy(fileKey = null)
        }
        val img = media.optJSONObject("viewer_image")
            ?: media.optJSONObject("photo_image")
            ?: media.optJSONObject("image")
        val uri = img?.str("uri") ?: return null
        return MediaItem(
            index = index,
            isVideo = false,
            url = uri,
            thumbUrl = media.optJSONObject("image")?.str("uri") ?: uri,
            width = img.optInt("width"),
            height = img.optInt("height"),
            id = media.str("id"),
            takenAt = takenAt,
        )
    }

    private fun findStoryMessage(story: JSONObject): String? {
        story.optJSONObject("message")?.str("text")?.let { return it }
        val sections = story.optJSONObject("comet_sections") ?: return null
        return findMessageText(sections)
    }

    private fun findMessageText(value: Any?): String? {
        when (value) {
            is JSONObject -> {
                value.optJSONObject("message")?.str("text")?.let { return it }
                val keys = value.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "comments" || k == "feedback") continue
                    findMessageText(value.opt(k))?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) findMessageText(value.opt(i))?.let { return it }
            }
        }
        return null
    }

    /**
     * Historias de Facebook: la vista de escritorio incrusta en `<script type="application/json">` el objeto
     * del contenedor (`unified_stories_with_notes` o `unified_stories`) con todas las tarjetas activas, sus
     * vídeos (DASH + MP4 progresivo) y sus fotos, sin llegar a reproducir la historia.
     */
    private fun parseStories(rawHtml: String, ref: FbLinks.StoryRef): IgPost? {
        val buckets = mutableListOf<JSONObject>()
        for (m in jsonScript.findAll(rawHtml)) {
            val body = m.groupValues[1]
            if ("unified_stories_with_notes" !in body && "unified_stories" !in body) continue
            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
            collectStoryBuckets(root, buckets)
        }
        if (buckets.isEmpty()) return null

        val bucket = buckets.firstOrNull { it.str("id") == ref.bucketId }
            ?: ref.cardId?.let { cid -> buckets.firstOrNull { bucketEdges(it).any { e -> e.optJSONObject("node")?.str("id") == cid } } }
            ?: buckets.first()

        val ownerObj = bucket.optJSONObject("story_bucket_owner") ?: bucket.optJSONObject("owner")
        val ownerName = ownerObj?.str("name") ?: "Facebook"
        val ownerPic = ownerObj?.optJSONObject("profile_picture")?.str("uri")
        val ownerId = ownerObj?.str("id")
        val seenIds = mutableSetOf<String>()
        val items = mutableListOf<MediaItem>()

        for (edge in bucketEdges(bucket)) {
            val node = edge.optJSONObject("node") ?: continue
            val cardId = node.str("id")
            if (cardId != null && !seenIds.add(cardId)) continue
            val info = node.optJSONObject("story_card_info")
            val cardNum = info?.str("story_card_id") ?: cardId?.replace(Regex("[^A-Za-z0-9_-]"), "")
            val takenAt = node.optLong("creation_time")
            val storyThumb = info?.optJSONObject("story_thumbnail")?.str("uri")
            val attachments = node.optJSONArray("attachments")?.objects().orEmpty()
            for (att in attachments) {
                val media = att.optJSONObject("media") ?: continue
                val item = storyMediaItem(media, items.size, cardId, cardNum, takenAt, storyThumb) ?: continue
                items += item
                break
            }
        }
        if (items.isEmpty()) return null

        return IgPost(
            shortcode = bucket.str("id") ?: ref.bucketId,
            owner = ownerName,
            ownerPic = ownerPic,
            caption = null,
            takenAt = items.maxOfOrNull { it.takenAt } ?: 0,
            items = items,
            source = "Facebook",
            kind = PostKind.Stories,
            ownerId = ownerId,
        )
    }

    private fun bucketEdges(bucket: JSONObject): List<JSONObject> =
        (bucket.optJSONObject("unified_stories_with_notes") ?: bucket.optJSONObject("unified_stories"))
            ?.optJSONArray("edges")
            ?.objects()
            .orEmpty()

    /** Busca recursivamente contenedores de historias que ya traigan `attachments` (descarta resúmenes de la bandeja). */
    private fun collectStoryBuckets(value: Any?, out: MutableList<JSONObject>) {
        when (value) {
            is JSONObject -> {
                if (value.has("unified_stories_with_notes") || value.has("unified_stories")) {
                    val hasAttachments = bucketEdges(value).any { e ->
                        (e.optJSONObject("node")?.optJSONArray("attachments")?.length() ?: 0) > 0
                    }
                    if (hasAttachments) out += value
                }
                val keys = value.keys()
                while (keys.hasNext()) {
                    collectStoryBuckets(value.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) collectStoryBuckets(value.opt(i), out)
            }
        }
    }

    private fun storyMediaItem(
        media: JSONObject,
        index: Int,
        cardId: String?,
        cardNum: String?,
        takenAt: Long,
        storyThumb: String?,
    ): MediaItem? {
        val type = media.str("__typename")
        val vdr = media.optJSONObject("videoDeliveryResponseFragment")?.optJSONObject("videoDeliveryResponseResult")
        val dashXml = vdr?.optJSONArray("dash_manifests")?.objects()?.firstNotNullOfOrNull { it.str("manifest_xml") }
            ?: media.str("dash_manifest")
        val progressive = vdr?.optJSONArray("progressive_urls")?.objects().orEmpty()
        val directMp4 = progressive.firstOrNull {
            it.optJSONObject("metadata")?.str("quality").equals("HD", ignoreCase = true)
        }?.str("progressive_url")
            ?: progressive.firstNotNullOfOrNull { it.str("progressive_url") }
            ?: media.str("playable_url_quality_hd")
            ?: media.str("browser_native_hd_url")
            ?: media.str("playable_url")
            ?: media.str("browser_native_sd_url")

        val isVideo = type == "Video" || dashXml != null || directMp4 != null
        val fileKey = "historia_${cardNum?.takeIf { it.isNotBlank() } ?: (index + 1)}"

        if (isVideo) {
            val fallbackUrl = directMp4 ?: dashXml?.let { Dash.best(it, 0)?.video?.url } ?: return null
            val thumb = storyThumb
                ?: media.optJSONObject("preferred_thumbnail")?.optJSONObject("image")?.str("uri")
                ?: media.optJSONObject("previewImage")?.str("uri")
                ?: media.optJSONObject("blurred_image")?.str("uri")
                ?: fallbackUrl
            // width/height = 0 para que Dash.best elija siempre la mayor resolución del DASH cuando maxQuality está activo.
            return MediaItem(
                index = index,
                isVideo = true,
                url = fallbackUrl,
                thumbUrl = thumb,
                width = 0,
                height = 0,
                id = cardId,
                takenAt = takenAt,
                fileKey = fileKey,
                dash = dashXml,
                requiresDash = directMp4 == null,
            )
        }

        val imgObj = media.optJSONObject("image")
            ?: media.optJSONObject("photo_image")
            ?: media.optJSONObject("previewImage")
        val photoUrl = imgObj?.str("uri") ?: storyThumb ?: return null
        return MediaItem(
            index = index,
            isVideo = false,
            url = photoUrl,
            thumbUrl = storyThumb ?: photoUrl,
            width = imgObj?.optInt("width") ?: media.optInt("width"),
            height = imgObj?.optInt("height") ?: media.optInt("height"),
            id = cardId,
            takenAt = takenAt,
            fileKey = fileKey,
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
