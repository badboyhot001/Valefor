package io.valefor.data

import io.valefor.data.InstagramClient.Companion.BASE
import java.net.URLEncoder

/**
 * Historias y destacadas. Todo con tu sesión: Instagram no enseña historias sin iniciar sesión.
 * Valefor solo las lee; no envía el aviso de "visto", así que la otra persona no te ve en su lista.
 */
class StoriesRepository(private val ig: InstagramClient, private val session: SessionStore) {

    private fun requireLogin() {
        if (!session.isLoggedIn()) throw IgException.NeedsLogin()
    }

    /** Cuentas que sigues con historias activas. */
    suspend fun tray(): List<StoryReel> {
        requireLogin()
        return MediaParsers.trayReels(ig.getJson("$BASE/api/v1/feed/reels_tray/"))
    }

    /** Historias activas de una cuenta. Sin archivos si no tiene, o si es privada y no la sigues. */
    suspend fun userStories(userId: String, usernameHint: String?): IgPost {
        requireLogin()
        val json = ig.getJson("$BASE/api/v1/feed/reels_media/?reel_ids=$userId")
        val reel = MediaParsers.reelFrom(json, userId)
            ?: return IgPost(userId, usernameHint ?: "instagram", null, null, 0, emptyList(), SOURCE, PostKind.Stories)
        val post = MediaParsers.storyReel(reel, PostKind.Stories, SOURCE)
        return if (post.owner == "instagram" && usernameHint != null) post.copy(owner = usernameHint) else post
    }

    /**
     * Historias de @usuario. Si el enlace traía una historia concreta, la cuenta se saca de esa historia
     * (una petición directa) y solo si falla se busca por nombre.
     */
    suspend fun storiesFor(username: String, storyPk: String?): IgPost {
        requireLogin()
        val fromStory = storyPk?.let { pk ->
            ig.getJsonOrNull("$BASE/api/v1/media/$pk/info/")
                ?.optJSONArray("items")?.optJSONObject(0)?.optJSONObject("user")
                ?.let { u -> u.str("pk") ?: u.str("pk_id") ?: u.str("id") }
        }
        return userStories(fromStory ?: userId(username), username)
    }

    suspend fun highlight(id: String): IgPost {
        requireLogin()
        val reelId = "highlight:$id"
        val json = ig.getJson("$BASE/api/v1/feed/reels_media/?reel_ids=${URLEncoder.encode(reelId, "UTF-8")}")
        val reel = MediaParsers.reelFrom(json, reelId) ?: throw IgException.NotFound()
        return MediaParsers.storyReel(reel, PostKind.Highlight, SOURCE)
    }

    /** @usuario -> id numérico de la cuenta. */
    suspend fun userId(username: String): String {
        requireLogin()
        val user = ig.lookupUser(username) ?: throw IgException.AccountNotFound(username)
        return user.str("pk") ?: user.str("pk_id") ?: user.str("id") ?: throw IgException.AccountNotFound(username)
    }

    private companion object {
        const val SOURCE = "sesión"
    }
}
