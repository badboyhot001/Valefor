package io.valefor.data

import io.valefor.data.InstagramClient.Companion.BASE
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Historias y destacadas. Todo con tu sesión: Instagram no enseña historias sin iniciar sesión.
 * Valefor solo las lee; no envía el aviso de "visto", así que la otra persona no te ve en su lista.
 *
 * Cómo funciona desde 2026: la web ya no da el lote de historias de una cuenta (reels_media responde 500),
 * pero la bandeja trae los ids de cada historia y la ruta de información de un medio sirve también para
 * historias. Así que se pide cada historia por separado, con pausas cortas.
 */
class StoriesRepository(private val ig: InstagramClient, private val session: SessionStore) {

    private fun requireLogin() {
        if (!session.isLoggedIn()) throw IgException.NeedsLogin()
    }

    /** Cuentas que sigues con historias activas, con los ids de cada historia. */
    suspend fun tray(): List<StoryReel> {
        requireLogin()
        return MediaParsers.trayReels(ig.getJson("$BASE/api/v1/feed/reels_tray/"))
    }

    /**
     * Historias de una cuenta de la bandeja, una petición por historia.
     * [onProgress] recibe (hechas, total) para enseñar el avance.
     */
    suspend fun reelStories(reel: StoryReel, onProgress: (Int, Int) -> Unit = { _, _ -> }): IgPost {
        requireLogin()
        val items = mutableListOf<JSONObject>()
        reel.mediaIds.forEachIndexed { i, id ->
            onProgress(i, reel.mediaIds.size)
            mediaItem(id)?.let(items::add)
        }
        onProgress(reel.mediaIds.size, reel.mediaIds.size)
        return MediaParsers.storyPost(items, reel.userId, reel.username, reel.picUrl, source = SOURCE)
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
