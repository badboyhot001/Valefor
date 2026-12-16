package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Convierte las respuestas de Instagram en [IgPost]. Sin dependencias de Android: se prueba en JVM. */
object MediaParsers {

    private data class Candidate(val url: String, val width: Int, val height: Int) {
        val area get() = width.toLong() * height
    }

    // ---- API v1 (/api/v1/media/{id}/info/), la que usa la web con sesión ----

    fun fromApiItem(item: JSONObject, source: String): IgPost {
        val user = item.optJSONObject("user")
        val nodes = item.optJSONArray("carousel_media")?.objects() ?: listOf(item)
        val media = nodes.mapNotNull(::apiNode).mapIndexed { i, m -> m.copy(index = i) }
        if (media.isEmpty()) throw IgException.Parse("publicación sin archivos")
        return IgPost(
            shortcode = item.str("code").orEmpty(),
            owner = user?.str("username") ?: "instagram",
            ownerPic = user?.str("profile_pic_url"),
            caption = item.optJSONObject("caption")?.str("text"),
            takenAt = item.optLong("taken_at"),
            items = media,
            source = source,
            ownerId = user?.str("pk") ?: user?.str("pk_id"),
        )
    }

    private fun apiNode(n: JSONObject): MediaItem? {
        val images = candidates(n.optJSONObject("image_versions2")?.optJSONArray("candidates"), "url", "width", "height")
        val bestImage = images.maxByOrNull { it.area }
        // Miniatura: la más pequeña que aún se vea bien (ahorra datos en la vista previa).
        val thumb = images.filter { it.width >= 320 }.minByOrNull { it.width } ?: bestImage
        val video = candidates(n.optJSONArray("video_versions"), "url", "width", "height").maxByOrNull { it.area }
        val isVideo = n.optInt("media_type") == 2 || video != null
        val id = n.str("pk") ?: n.str("id")?.substringBefore('_')
        val takenAt = n.optLong("taken_at")
        return when {
            isVideo && video != null ->
                MediaItem(0, true, video.url, thumb?.url ?: video.url, video.width, video.height, id, takenAt, dash = n.str("video_dash_manifest"))
            bestImage != null ->
                MediaItem(0, false, bestImage.url, thumb?.url ?: bestImage.url, bestImage.width, bestImage.height, id, takenAt)
            else -> null
        }
    }

    // ---- Perfil (HTML de instagram.com/<usuario>/) y guardados (/api/v1/feed/saved/posts/) ----

    /** Publicaciones de la conexión "user_timeline" incrustada en la página del perfil. */
    fun profileTimeline(timeline: JSONObject, source: String): List<IgPost> =
        timeline.optJSONArray("edges")?.objects().orEmpty()
            .mapNotNull { it.optJSONObject("node") }
            .mapNotNull { runCatching { fromApiItem(it, source) }.getOrNull() }

    /** Dueño de una publicación en formato API (también vale para el perfil). */
    fun userOf(item: JSONObject): IgUser? {
        val u = item.optJSONObject("user") ?: return null
        val username = u.str("username") ?: return null
        return IgUser(
            pk = u.str("pk") ?: u.str("pk_id") ?: u.str("id"),
            username = username,
            fullName = u.str("full_name"),
            picUrl = u.optJSONObject("hd_profile_pic_url_info")?.str("url") ?: u.str("profile_pic_url"),
            isPrivate = u.optBoolean("is_private"),
        )
    }

    /** Tus guardados: cada elemento trae la publicación dentro de "media". */
    fun savedFeed(json: JSONObject, source: String): FeedPage {
        val posts = json.optJSONArray("items")?.objects().orEmpty()
            .mapNotNull { it.optJSONObject("media") }
            .mapNotNull { runCatching { fromApiItem(it, source) }.getOrNull() }
        val next = json.str("next_max_id")?.takeIf { json.optBoolean("more_available") }
        return FeedPage(user = null, posts = posts, nextMaxId = next)
    }

    // ---- Historias (/api/v1/feed/reels_tray/ y /api/v1/feed/reels_media/) ----

    /** Bandeja de historias: primero las no vistas, luego por más recientes. */
    fun trayReels(json: JSONObject): List<StoryReel> =
        json.optJSONArray("tray")?.objects().orEmpty().mapNotNull { r ->
            val user = r.optJSONObject("user") ?: return@mapNotNull null
            val username = user.str("username") ?: return@mapNotNull null
            val id = user.str("pk") ?: user.str("pk_id") ?: r.str("id") ?: return@mapNotNull null
            val latest = r.optLong("latest_reel_media")
            val ids = r.optJSONArray("media_ids")
            StoryReel(
                userId = id,
                username = username,
                picUrl = user.str("profile_pic_url"),
                latestAt = latest,
                seen = latest > 0 && r.optLong("seen") >= latest,
                count = r.optInt("media_count"),
                // Los ids no caben en un double: se leen como texto/Long, nunca como número de coma flotante.
                mediaIds = digitIds(ids),
                fullName = user.str("full_name"),
            )
        }.sortedWith(compareBy<StoryReel> { it.seen }.thenByDescending { it.latestAt })

    /** El "reel" pedido dentro de una respuesta de reels_media (viene como mapa o como lista según la versión). */
    fun reelFrom(json: JSONObject, reelId: String): JSONObject? =
        json.optJSONObject("reels")?.optJSONObject(reelId)
            ?: json.optJSONArray("reels_media")?.objects()?.firstOrNull()

    /** Historias de una cuenta o una destacada. Puede volver sin archivos (no hay historias activas). */
    fun storyReel(reel: JSONObject, kind: PostKind, source: String): IgPost {
        val items = reel.optJSONArray("items")?.objects().orEmpty()
        val user = reel.optJSONObject("user")
        val itemUser = items.firstNotNullOfOrNull { it.optJSONObject("user") }
        val owner = user?.str("username") ?: itemUser?.str("username") ?: "instagram"
        val ownerPic = user?.str("profile_pic_url") ?: itemUser?.str("profile_pic_url")
        val ownerId = user?.str("pk") ?: user?.str("pk_id") ?: user?.str("id")
            ?: itemUser?.str("pk") ?: itemUser?.str("pk_id") ?: itemUser?.str("id")
        return storyPost(
            items = items,
            reelId = reel.str("id").orEmpty(),
            owner = owner,
            ownerPic = ownerPic,
            caption = if (kind == PostKind.Highlight) reel.str("title") else null,
            kind = kind,
            source = source,
            ownerId = ownerId,
        )
    }

    /** Arma unas historias a partir de sus archivos sueltos (cada uno de /api/v1/media/{id}/info/). */
    fun storyPost(
        items: List<JSONObject>,
        reelId: String,
        owner: String,
        ownerPic: String?,
        caption: String? = null,
        kind: PostKind = PostKind.Stories,
        source: String,
        ownerId: String? = if (kind == PostKind.Stories) reelId else null,
    ): IgPost {
        val prefix = if (kind == PostKind.Highlight) "destacada" else "historia"
        val media = items
            .mapNotNull(::apiNode)
            .sortedBy { it.takenAt }
            .mapIndexed { i, m -> m.copy(index = i, fileKey = "${prefix}_${stamp(m.takenAt)}_${m.id ?: i}") }
        return IgPost(
            shortcode = reelId,
            owner = owner,
            ownerPic = ownerPic,
            caption = caption,
            takenAt = media.maxOfOrNull { it.takenAt } ?: 0,
            items = media,
            source = source,
            kind = kind,
            ownerId = ownerId,
        )
    }

    /** Añade una historia suelta a un lote ya cargado si aún no estaba (deduplica por pk y reordena por fecha). */
    fun mergeStoryItem(post: IgPost, itemJson: JSONObject): IgPost {
        val extra = apiNode(itemJson) ?: return post
        val extraId = extra.id
        if (extraId != null && post.items.any { it.id == extraId }) return post
        val prefix = if (post.kind == PostKind.Highlight) "destacada" else "historia"
        val merged = (post.items + extra)
            .sortedBy { it.takenAt }
            .mapIndexed { i, m -> m.copy(index = i, fileKey = "${prefix}_${stamp(m.takenAt)}_${m.id ?: i}") }
        val user = itemJson.optJSONObject("user")
        val owner = if (post.owner == "instagram") user?.str("username") ?: post.owner else post.owner
        val ownerPic = post.ownerPic ?: user?.str("profile_pic_url")
        val ownerId = post.ownerId ?: user?.str("pk") ?: user?.str("pk_id")
        return post.copy(
            owner = owner,
            ownerPic = ownerPic,
            ownerId = ownerId,
            takenAt = merged.maxOfOrNull { it.takenAt } ?: post.takenAt,
            items = merged,
        )
    }

    /** Ids grandes como texto: no caben en un double. */
    private fun digitIds(a: JSONArray?): List<String> =
        a?.let { (0 until it.length()).mapNotNull { i -> it.opt(i)?.toString()?.takeIf { s -> s.isNotEmpty() && s.all(Char::isDigit) } } }.orEmpty()

    private fun stamp(seconds: Long): String =
        if (seconds <= 0) "0" else SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(seconds * 1000))

    // ---- GraphQL web (xdt_shortcode_media), respaldo para posts públicos ----

    fun fromGraphQl(media: JSONObject, source: String): IgPost {
        val owner = media.optJSONObject("owner")
        val caption = media.optJSONObject("edge_media_to_caption")?.optJSONArray("edges")
            ?.optJSONObject(0)?.optJSONObject("node")?.str("text")
        val nodes = media.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")
            ?.objects()?.mapNotNull { it.optJSONObject("node") }
            ?: listOf(media)
        val items = nodes.mapNotNull(::graphNode).mapIndexed { i, m -> m.copy(index = i) }
        if (items.isEmpty()) throw IgException.Parse("publicación sin archivos")
        return IgPost(
            shortcode = media.str("shortcode").orEmpty(),
            owner = owner?.str("username") ?: "instagram",
            ownerPic = owner?.str("profile_pic_url"),
            caption = caption,
            takenAt = media.optLong("taken_at_timestamp"),
            items = items,
            source = source,
        )
    }

    private fun graphNode(n: JSONObject): MediaItem? {
        val dims = n.optJSONObject("dimensions")
        val w = dims?.optInt("width") ?: 0
        val h = dims?.optInt("height") ?: 0
        val display = candidates(n.optJSONArray("display_resources"), "src", "config_width", "config_height")
            .maxByOrNull { it.area }?.url ?: n.str("display_url")
        val thumb = n.str("display_url") ?: display
        return if (n.optBoolean("is_video")) {
            val video = n.str("video_url") ?: return null
            MediaItem(0, true, video, thumb ?: video, w, h)
        } else {
            val image = display ?: return null
            MediaItem(0, false, image, thumb ?: image, w, h)
        }
    }

    private fun candidates(arr: JSONArray?, urlKey: String, wKey: String, hKey: String): List<Candidate> =
        arr?.objects()?.mapNotNull { c ->
            c.str(urlKey)?.let { Candidate(it, c.optInt(wKey), c.optInt(hKey)) }
        }.orEmpty()
}
