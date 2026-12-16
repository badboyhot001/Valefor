package io.valefor.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Locale

/**
 * Convierte respuestas de X (endpoint público de embeds y GraphQL de la propia web) en [IgPost].
 * Sin dependencias de Android: se prueba en JVM.
 */
object XParsers {

    sealed interface PublicResult {
        data class Found(val post: IgPost) : PublicResult
        /** Post público válido pero solo de texto (sin fotos ni vídeos). */
        data object NoMedia : PublicResult
        /** Tombstone, sensible (+18), cuenta privada o inaccesible sin sesión. */
        data object Restricted : PublicResult
    }

    /** Respuesta de `cdn.syndication.twimg.com/tweet-result`. */
    fun fromSyndication(json: JSONObject): PublicResult {
        if (json.str("__typename") == "TweetTombstone" || json.has("tombstone")) return PublicResult.Restricted
        val id = json.str("id_str") ?: return PublicResult.Restricted
        val user = json.optJSONObject("user")
        val owner = user?.str("screen_name") ?: "x"
        val ownerPic = user?.str("profile_image_url_https")?.replace("_normal.", "_400x400.")
        val ownerId = user?.str("id_str")
        val caption = cleanCaption(json.str("text"))
        val takenAt = parseIsoTime(json.str("created_at"))

        var items = syndicationMedia(json)
        if (items.isEmpty()) {
            json.optJSONObject("quoted_tweet")?.let { quoted ->
                items = syndicationMedia(quoted)
            }
        }
        if (items.isEmpty()) return PublicResult.NoMedia

        return PublicResult.Found(
            IgPost(
                shortcode = id,
                owner = owner,
                ownerPic = ownerPic,
                caption = caption,
                takenAt = takenAt,
                items = items.mapIndexed { i, m -> m.copy(index = i, takenAt = takenAt) },
                source = "X",
                ownerId = ownerId,
            ),
        )
    }

    private fun syndicationMedia(obj: JSONObject): List<MediaItem> {
        val details = obj.optJSONArray("mediaDetails")?.objects().orEmpty()
        if (details.isNotEmpty()) {
            return details.mapNotNull(::parseMediaEntity)
        }
        val out = mutableListOf<MediaItem>()
        obj.optJSONArray("photos")?.objects().orEmpty().forEach { p ->
            val raw = p.str("url") ?: return@forEach
            val orig = origPhotoUrl(raw)
            out += MediaItem(0, false, orig, raw, p.optInt("width"), p.optInt("height"))
        }
        obj.optJSONObject("video")?.let { v ->
            val variants = v.optJSONArray("variants")?.objects().orEmpty()
            val mp4 = variants
                .filter { it.str("type")?.startsWith("video/mp4") == true && it.str("src") != null }
                .lastOrNull()
                ?.str("src")
            if (mp4 != null) {
                val poster = v.str("poster") ?: mp4
                out += MediaItem(0, true, mp4, poster, 0, 0)
            }
        }
        return out
    }

    /**
     * Respuesta JSON de GraphQL que la propia web de X recibe al abrir un post
     * (`TweetDetail` o `TweetResultByRestId`). Busca el nodo con `rest_id == tweetId`.
     */
    fun fromGraphQl(payload: String, tweetId: String): IgPost? {
        val root = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        val tweet = findTweetNode(root, tweetId) ?: return null
        return parseGraphQlTweet(tweet, tweetId)
    }

    private fun parseGraphQlTweet(raw: JSONObject, fallbackId: String): IgPost? {
        val tweet = unwrapTweet(raw) ?: return null
        val legacy = tweet.optJSONObject("legacy") ?: return null
        val id = tweet.str("rest_id") ?: legacy.str("id_str") ?: fallbackId

        val userResult = tweet.optJSONObject("core")?.optJSONObject("user_results")?.optJSONObject("result")
        val userCore = userResult?.optJSONObject("core")
        val userLegacy = userResult?.optJSONObject("legacy")
        val owner = userCore?.str("screen_name") ?: userLegacy?.str("screen_name") ?: "x"
        val ownerPic = (userResult?.optJSONObject("avatar")?.str("image_url")
            ?: userLegacy?.str("profile_image_url_https"))
            ?.replace("_normal.", "_400x400.")
        val ownerId = userResult?.str("rest_id") ?: legacy.str("user_id_str")

        val noteText = tweet.optJSONObject("note_tweet")
            ?.optJSONObject("note_tweet_results")
            ?.optJSONObject("result")
            ?.str("text")
        val caption = cleanCaption(noteText ?: legacy.str("full_text"))
        val takenAt = parseTwitterDate(legacy.str("created_at"))

        var items = graphQlMedia(legacy)
        if (items.isEmpty()) {
            tweet.optJSONObject("quoted_status_result")?.optJSONObject("result")?.let { q ->
                unwrapTweet(q)?.optJSONObject("legacy")?.let { qLegacy ->
                    items = graphQlMedia(qLegacy)
                }
            }
        }
        if (items.isEmpty()) return null

        return IgPost(
            shortcode = id,
            owner = owner,
            ownerPic = ownerPic,
            caption = caption,
            takenAt = takenAt,
            items = items.mapIndexed { i, m -> m.copy(index = i, takenAt = takenAt) },
            source = "X",
            ownerId = ownerId,
        )
    }

    private fun graphQlMedia(legacy: JSONObject): List<MediaItem> {
        val list = legacy.optJSONObject("extended_entities")?.optJSONArray("media")?.objects()
            ?: legacy.optJSONObject("entities")?.optJSONArray("media")?.objects()
            ?: emptyList()
        return list.mapNotNull(::parseMediaEntity)
    }

    private fun parseMediaEntity(m: JSONObject): MediaItem? {
        val type = m.str("type").orEmpty()
        val id = m.str("id_str")
        val origInfo = m.optJSONObject("original_info")
        val w = origInfo?.optInt("width") ?: 0
        val h = origInfo?.optInt("height") ?: 0
        val thumb = m.str("media_url_https") ?: m.str("media_url")

        if (type == "video" || type == "animated_gif" || m.has("video_info")) {
            val variants = m.optJSONObject("video_info")?.optJSONArray("variants")?.objects().orEmpty()
            val bestMp4 = variants
                .filter { it.str("content_type")?.startsWith("video/mp4") == true && it.str("url") != null }
                .maxByOrNull { it.optLong("bitrate", 0L) }
                ?.str("url")
                ?: return null
            return MediaItem(
                index = 0,
                isVideo = true,
                url = bestMp4,
                thumbUrl = thumb ?: bestMp4,
                width = w,
                height = h,
                id = id,
            )
        }

        val photo = thumb ?: return null
        return MediaItem(
            index = 0,
            isVideo = false,
            url = origPhotoUrl(photo),
            thumbUrl = photo,
            width = w,
            height = h,
            id = id,
        )
    }

    private fun unwrapTweet(obj: JSONObject): JSONObject? {
        if (obj.str("__typename") == "TweetWithVisibilityResults") {
            return obj.optJSONObject("tweet")
        }
        return obj
    }

    private fun findTweetNode(value: Any?, tweetId: String): JSONObject? {
        when (value) {
            is JSONObject -> {
                val unwrapped = unwrapTweet(value)
                if (unwrapped != null && unwrapped.str("rest_id") == tweetId && unwrapped.has("legacy")) {
                    return unwrapped
                }
                val keys = value.keys()
                while (keys.hasNext()) {
                    findTweetNode(value.opt(keys.next()), tweetId)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    findTweetNode(value.opt(i), tweetId)?.let { return it }
                }
            }
        }
        return null
    }

    /**
     * Saca `@screen_name`, nombre y foto del usuario conectado desde `window.__INITIAL_STATE__`
     * o desde una respuesta JSON de usuario.
     */
    fun parseOwnProfile(jsonText: String, userId: String?): Triple<String?, String?, String?> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return Triple(null, null, null)
        // 1) Formato directo `{screen_name, name, profile_image_url_https}` (o `entities.users.entities[userId]`).
        val users = root.optJSONObject("entities")?.optJSONObject("users")?.optJSONObject("entities")
        val target = when {
            users != null && userId != null -> users.optJSONObject(userId)
            users != null -> users.keys().asSequence().mapNotNull { users.optJSONObject(it) }.firstOrNull()
            else -> root
        }
        val screenName = target?.str("screen_name")
        val name = target?.str("name")
        val pic = target?.str("profile_image_url_https")?.replace("_normal.", "_400x400.")
        return Triple(screenName, name, pic)
    }

    private val titleUserRegex = Regex("""^(?:\(\d+\+?\)\s*)?(.+?)\s*\(@([A-Za-z0-9_]{1,30})\)""")
    private val pathUserRegex = Regex("""x\.com/([A-Za-z0-9_]{1,30})(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
    private val reservedPaths = setOf("home", "i", "login", "explore", "notifications", "messages", "settings", "search")

    /**
     * Extrae `@usuario`, nombre y foto 400×400 de la página de perfil `x.com/i/user/<id>`
     * (que redirige a `x.com/<usuario>` con `og:title` y `og:image`).
     */
    fun parseProfilePage(
        finalUrl: String,
        ogTitle: String?,
        ogImage: String?,
        fallbackImg: String? = null,
    ): Triple<String?, String?, String?> {
        val titleMatch = ogTitle?.let { titleUserRegex.find(it.trim()) }
        val fromPath = pathUserRegex.find(finalUrl)?.groupValues?.get(1)
            ?.takeIf { it.lowercase() !in reservedPaths }
        val username = titleMatch?.groupValues?.get(2) ?: fromPath
        val fullName = titleMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
        val rawPic = ogImage?.takeIf { "profile_images" in it }
            ?: fallbackImg?.takeIf { "profile_images" in it }
        val pic = rawPic?.replace("_normal.", "_400x400.")
        return Triple(username, fullName, pic)
    }

    /**
     * Arma un [IgPost] a partir de la vista ya renderizada en `x.com/.../status/<id>` (metadatos OG,
     * fotos del post principal y URL de vídeo `.m3u8`/`.mp4` observada por el navegador interno).
     */
    fun fromPageSnapshot(
        tweetId: String,
        finalUrl: String,
        ogTitle: String?,
        ogDesc: String?,
        publishedTime: String?,
        avatarUrl: String?,
        videoUrl: String?,
        videoPoster: String?,
        photoUrls: List<String>,
    ): IgPost? {
        val owner = pathUserRegex.find(finalUrl)?.groupValues?.get(1)
            ?.takeIf { it.lowercase() !in reservedPaths }
            ?: ogTitle?.let { titleUserRegex.find(it.trim())?.groupValues?.get(2) }
            ?: "x"
        val ownerPic = avatarUrl?.takeIf { "profile_images" in it }?.replace("_normal.", "_400x400.")
        val caption = cleanCaption(ogDesc)
        val takenAt = parseIsoTime(publishedTime)

        val items = mutableListOf<MediaItem>()
        val posterKey = videoPoster?.substringBefore('?')
        if (!videoUrl.isNullOrBlank()) {
            val thumb = videoPoster?.takeIf { it.isNotBlank() } ?: photoUrls.firstOrNull() ?: videoUrl
            items += MediaItem(
                index = 0,
                isVideo = true,
                url = videoUrl,
                thumbUrl = thumb,
                width = 0,
                height = 0,
                takenAt = takenAt,
            )
        }
        val seenPhotos = mutableSetOf<String>()
        for (raw in photoUrls) {
            val base = raw.substringBefore('?')
            if (base == posterKey || !seenPhotos.add(base)) continue
            items += MediaItem(
                index = items.size,
                isVideo = false,
                url = origPhotoUrl(raw),
                thumbUrl = raw,
                width = 0,
                height = 0,
                takenAt = takenAt,
            )
        }
        if (items.isEmpty()) return null

        return IgPost(
            shortcode = tweetId,
            owner = owner,
            ownerPic = ownerPic,
            caption = caption,
            takenAt = takenAt,
            items = items,
            source = "X",
        )
    }

    /** Pide la imagen en resolución original (`name=orig`) manteniendo el formato real. */
    fun origPhotoUrl(url: String): String {
        if ("pbs.twimg.com/media/" !in url) return url
        if ("?" in url) {
            return if (Regex("""[?&]name=[^&]+""").containsMatchIn(url)) {
                url.replace(Regex("""([?&])name=[^&]+"""), "$1name=orig")
            } else {
                "$url&name=orig"
            }
        }
        val dot = url.lastIndexOf('.')
        val slash = url.lastIndexOf('/')
        if (dot > slash) {
            val base = url.substring(0, dot)
            val ext = url.substring(dot + 1)
            return "$base?format=$ext&name=orig"
        }
        return "$url?name=orig"
    }

    private val trailingTco = Regex("""\s*https://t\.co/[A-Za-z0-9]+$""")

    private fun cleanCaption(raw: String?): String? =
        raw?.replace(trailingTco, "")?.trim()?.takeIf { it.isNotBlank() }

    private fun parseIsoTime(raw: String?): Long =
        raw?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() } ?: 0L

    private fun parseTwitterDate(raw: String?): Long =
        raw?.let {
            runCatching {
                SimpleDateFormat("EEE MMM dd HH:mm:ss Z yyyy", Locale.US).parse(it)?.time?.div(1000)
            }.getOrNull()
        } ?: 0L
}
