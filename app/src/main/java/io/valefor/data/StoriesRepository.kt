package io.valefor.data

import io.valefor.data.InstagramClient.Companion.BASE
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Historias y destacadas. Todo con tu sesión: Instagram no enseña historias sin iniciar sesión.
 * Valefor solo las lee; no envía el aviso de "visto", así que la otra persona no te ve en su lista.
 *
 * Cómo funciona desde 2026: la web ya no siempre da el lote de historias por `reels_media` (suele responder 500),
 * pero la página SSR `instagram.com/stories/<usuario>/` incrusta todas las historias activas del creador
 * (sigas o no a esa cuenta pública) y la bandeja trae los ids para pedirlas por `/api/v1/media/<id>/info/`.
 */
class StoriesRepository(private val ig: InstagramClient, private val session: SessionStore) {

    private fun requireLogin() {
        if (!session.isLoggedIn()) throw IgException.NeedsLogin()
    }

    /** Cuentas que sigues con historias activas, con los ids de cada historia. */
    suspend fun tray(): List<StoryReel> {
        requireLogin()
        val json = ig.getJson("$BASE/api/v1/feed/reels_tray/")
        val rawCount = json.optJSONArray("tray")?.length() ?: 0
        val reels = MediaParsers.trayReels(json)
        DiagLog.note("tray: ${reels.size}/$rawCount cuentas")
        return reels
    }

    /**
     * Historias de una cuenta de la bandeja. Si la bandeja no trajo todos los ids, intenta la página SSR primero
     * y si no, pide cada historia por separado con pausas cortas.
     */
    suspend fun reelStories(reel: StoryReel, onProgress: (Int, Int) -> Unit = { _, _ -> }): IgPost {
        requireLogin()
        if (reel.mediaIds.isEmpty() || (reel.count > 0 && reel.mediaIds.size < reel.count)) {
            storyFromPage(reel.username, reel.userId, null).post?.let { pagePost ->
                if (pagePost.items.size >= reel.mediaIds.size && pagePost.items.isNotEmpty()) return pagePost
            }
        }
        val items = mutableListOf<JSONObject>()
        reel.mediaIds.forEachIndexed { i, id ->
            onProgress(i, reel.mediaIds.size)
            mediaItem(id)?.let(items::add)
        }
        onProgress(reel.mediaIds.size, reel.mediaIds.size)
        if (items.isEmpty()) {
            reelsMediaFallback(reel.userId, reel.username)?.let { return it }
        }
        return MediaParsers.storyPost(items, reel.userId, reel.username, reel.picUrl, source = SOURCE)
    }

    /**
     * Historias activas completas de un creador a partir de un enlace compartido (`/stories/<usuario>/<pk>/` o `/stories/<usuario>/`).
     * Intenta traer TODAS las historias activas del creador (sigas o no a la cuenta):
     * 1) Página SSR de sus historias (`xdt_api__v1__feed__reels_media__connection` / `xdt_api__v1__feed__reels_media`).
     * 2) Bandeja de seguidos (caché y, si falta o está desactualizada, recarga fresca de `reels_tray`).
     * 3) Si hay [storyPk], obtiene la historia suelta para descubrir el `userId`/`username` real y probar bandeja, SSR y `reels_media`.
     * 4) Último respaldo: la historia suelta compartida.
     */
    suspend fun storiesForLink(
        username: String,
        storyPk: String?,
        cachedTray: List<StoryReel>,
        refreshTray: suspend () -> List<StoryReel>,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): IgPost {
        requireLogin()
        val cachedReel = findReel(cachedTray, username, null)

        // 1) Página SSR de historias: 1 sola petición, trae todas las historias activas incluso si no sigues al creador.
        val pageRes = storyFromPage(username, cachedReel?.userId, storyPk)
        val pagePost = pageRes.post
        if (pagePost != null && pagePost.items.isNotEmpty()) {
            val trayHasMore = cachedReel != null && cachedReel.mediaIds.size > pagePost.items.size
            if (!trayHasMore) {
                return ensureSharedIncluded(pagePost, storyPk)
            }
        }

        // 2) Bandeja de seguidos: usar caché si tiene al creador y la historia; si no, refrescar la bandeja una vez.
        var freshTray: List<StoryReel>? = null
        var reel = cachedReel
        val needsRefresh = reel == null || reel.mediaIds.isEmpty() || (storyPk != null && storyPk !in reel.mediaIds)
        if (needsRefresh) {
            freshTray = runCatching { refreshTray() }.getOrNull()
            if (freshTray != null) reel = findReel(freshTray, username, null) ?: reel
        }
        if (reel != null && reel.mediaIds.isNotEmpty()) {
            val post = fetchReelWithExtra(reel, storyPk, knownItem = null, onProgress = onProgress)
            if (post.items.isNotEmpty()) return post
        }
        if (pagePost != null && pagePost.items.isNotEmpty()) {
            return ensureSharedIncluded(pagePost, storyPk)
        }

        // 3) Si el enlace traía una historia concreta, pedirla para sacar el id/usuario real y buscar el resto de sus historias.
        if (storyPk != null) {
            val singleItem = mediaItem(storyPk)
            if (singleItem != null) {
                val user = singleItem.optJSONObject("user")
                val ownerId = user?.str("pk") ?: user?.str("pk_id") ?: user?.str("id")
                val realUsername = user?.str("username")

                if (ownerId != null) {
                    val trayToSearch = freshTray ?: cachedTray
                    val byId = findReel(trayToSearch, realUsername ?: username, ownerId)
                    if (byId != null && byId.mediaIds.isNotEmpty()) {
                        val post = fetchReelWithExtra(byId, storyPk, knownItem = singleItem, onProgress = onProgress)
                        if (post.items.isNotEmpty()) return post
                    }
                    if (realUsername != null && !realUsername.equals(username, ignoreCase = true)) {
                        storyFromPage(realUsername, ownerId, storyPk).post?.takeIf { it.items.isNotEmpty() }?.let { post ->
                            return MediaParsers.mergeStoryItem(post, singleItem)
                        }
                    }
                    reelsMediaFallback(ownerId, realUsername ?: username)?.let { post ->
                        return MediaParsers.mergeStoryItem(post, singleItem)
                    }
                }

                return MediaParsers.storyPost(
                    items = listOf(singleItem),
                    reelId = ownerId ?: storyPk,
                    owner = realUsername ?: username,
                    ownerPic = user?.str("profile_pic_url"),
                    source = SOURCE,
                )
            }
        } else {
            // Enlace /stories/<usuario>/ sin pk: probar reels_media usando el userId sacado del HTML o del perfil.
            val uid = reel?.userId
                ?: pageRes.resolvedUserId
                ?: ig.lookupUser(username)?.let { it.str("pk") ?: it.str("pk_id") ?: it.str("id") }
            if (uid != null) {
                reelsMediaFallback(uid, username)?.let { return it }
            }
        }

        return IgPost(
            shortcode = reel?.userId ?: storyPk ?: username,
            owner = username,
            ownerPic = reel?.picUrl,
            caption = null,
            takenAt = 0,
            items = emptyList(),
            source = SOURCE,
            kind = PostKind.Stories,
            ownerId = reel?.userId,
        )
    }

    /** Una historia concreta (enlace /stories/usuario/<id>/). */
    suspend fun singleStory(storyPk: String, usernameHint: String): IgPost {
        requireLogin()
        val item = mediaItem(storyPk)
        val user = item?.optJSONObject("user")
        return MediaParsers.storyPost(
            items = listOfNotNull(item),
            reelId = user?.str("pk") ?: storyPk,
            owner = user?.str("username") ?: usernameHint,
            ownerPic = user?.str("profile_pic_url"),
            source = SOURCE,
        )
    }

    private data class PageStoryResult(val post: IgPost?, val resolvedUserId: String?)

    private suspend fun storyFromPage(username: String, userId: String?, storyPk: String?): PageStoryResult {
        val encUser = URLEncoder.encode(username, "UTF-8")
        val urls = if (storyPk != null) {
            listOf("$BASE/stories/$encUser/", "$BASE/stories/$encUser/$storyPk/")
        } else {
            listOf("$BASE/stories/$encUser/")
        }
        var best: IgPost? = null
        var resolvedUid: String? = userId
        for (url in urls) {
            val html = try {
                ig.getPage(url)
            } catch (e: IgException.NotFound) {
                null
            } catch (e: IgException.Parse) {
                null
            } ?: continue
            if (resolvedUid == null) {
                resolvedUid = ProfileParser.user(html, username)?.pk
            }
            val node = ProfileParser.storyReel(html, username, resolvedUid, storyPk)
            if (node == null) {
                val hasConn = "xdt_api__v1__feed__reels_media__connection" in html
                val hasMedia = "xdt_api__v1__feed__reels_media" in html
                DiagLog.note("storyPage @$username sin nodo (conn=$hasConn, media=$hasMedia, uid=$resolvedUid)")
                continue
            }
            var post = MediaParsers.storyReel(node, PostKind.Stories, SOURCE)
            if (post.owner == "instagram") {
                val fixed = post.ownerId?.let { ProfileParser.fromEditPage(html, it) }
                val fallbackOwner = username.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
                post = post.copy(
                    owner = fixed?.username ?: fallbackOwner ?: post.owner,
                    ownerPic = post.ownerPic ?: fixed?.picUrl,
                )
            }
            if (post.items.isNotEmpty() && (best == null || post.items.size > best.items.size)) {
                best = post
            }
            if (best != null && (best.items.size > 1 || storyPk == null || best.items.any { it.id == storyPk })) {
                return PageStoryResult(best, resolvedUid)
            }
        }
        return PageStoryResult(best, resolvedUid)
    }

    private suspend fun ensureSharedIncluded(post: IgPost, storyPk: String?): IgPost {
        if (storyPk == null || post.items.any { it.id == storyPk }) return post
        val extra = mediaItem(storyPk) ?: return post
        return MediaParsers.mergeStoryItem(post, extra)
    }

    private suspend fun fetchReelWithExtra(
        reel: StoryReel,
        storyPk: String?,
        knownItem: JSONObject?,
        onProgress: (Int, Int) -> Unit,
    ): IgPost {
        val ids = if (storyPk != null && storyPk !in reel.mediaIds) reel.mediaIds + storyPk else reel.mediaIds
        val items = mutableListOf<JSONObject>()
        ids.forEachIndexed { i, id ->
            onProgress(i, ids.size)
            val item = if (knownItem != null && id == storyPk) knownItem else mediaItem(id)
            item?.let(items::add)
        }
        onProgress(ids.size, ids.size)
        return MediaParsers.storyPost(items, reel.userId, reel.username, reel.picUrl, source = SOURCE)
    }

    private suspend fun reelsMediaFallback(userId: String, usernameHint: String): IgPost? {
        val reel = ig.getJsonOrNull("$BASE/api/v1/feed/reels_media/?reel_ids=${URLEncoder.encode(userId, "UTF-8")}")
            ?.let { MediaParsers.reelFrom(it, userId) }
            ?: return null
        val post = MediaParsers.storyReel(reel, PostKind.Stories, SOURCE)
        if (post.items.isEmpty()) return null
        return if (post.owner == "instagram" && usernameHint.isNotBlank()) post.copy(owner = usernameHint) else post
    }

    private fun findReel(tray: List<StoryReel>, username: String, userId: String?): StoryReel? =
        tray.firstOrNull {
            it.username.equals(username, ignoreCase = true) ||
                it.userId == username ||
                (userId != null && it.userId == userId)
        }

    private suspend fun mediaItem(id: String): JSONObject? =
        ig.getJsonQuick("$BASE/api/v1/media/$id/info/")?.optJSONArray("items")?.optJSONObject(0)

    /**
     * Una destacada por su enlace: primero lee el HTML de `instagram.com/stories/highlights/<id>/` (que trae
     * incrustado `xdt_api__v1__feed__reels_media__connection` igual que los perfiles) y deja `reels_media`
     * como respaldo.
     */
    suspend fun highlight(id: String): IgPost {
        requireLogin()
        val reelId = "highlight:$id"
        val html = ig.getPage("$BASE/stories/highlights/$id/")
        ProfileParser.highlightReel(html, reelId)?.let { node ->
            var post = MediaParsers.storyReel(node, PostKind.Highlight, SOURCE)
            if (post.owner == "instagram" && post.ownerId != null) {
                ProfileParser.fromEditPage(html, post.ownerId!!)?.let { p ->
                    post = post.copy(owner = p.username ?: post.owner, ownerPic = post.ownerPic ?: p.picUrl)
                }
            }
            if (post.items.isNotEmpty()) return post
        }
        return ig.getJsonOrNull("$BASE/api/v1/feed/reels_media/?reel_ids=${URLEncoder.encode(reelId, "UTF-8")}")
            ?.let { MediaParsers.reelFrom(it, reelId) }
            ?.let { MediaParsers.storyReel(it, PostKind.Highlight, SOURCE) }
            ?.takeIf { it.items.isNotEmpty() }
            ?: throw IgException.NotFound()
    }

    private companion object {
        const val SOURCE = "sesión"
    }
}
