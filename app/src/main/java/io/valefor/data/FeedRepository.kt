package io.valefor.data

import io.valefor.data.InstagramClient.Companion.BASE
import java.net.URLEncoder

/**
 * Perfil de una cuenta y tus guardados, con tu sesión.
 *
 * Perfil: desde 2026 la web ya no responde a las rutas clásicas (feed/user, topsearch, web_profile_info dan 404)
 * y pide el resto con consultas internas protegidas. Lo que sí hace, como cualquier navegador, es traer las
 * 12 publicaciones más recientes dentro de la propia página del perfil: eso es lo que se usa.
 */
class FeedRepository(private val ig: InstagramClient, private val session: SessionStore) {

    suspend fun profile(username: String): FeedPage {
        if (!session.isLoggedIn()) throw IgException.NeedsLogin()
        val name = username.trim().removePrefix("@").trimEnd('/')
        val html = try {
            ig.getPage("$BASE/${URLEncoder.encode(name, "UTF-8")}/")
        } catch (e: IgException.NotFound) {
            throw IgException.AccountNotFound(name)
        }
        val timeline = ProfileParser.timeline(html)
        val posts = timeline?.let { MediaParsers.profileTimeline(it, SOURCE) }.orEmpty()
        val user = ProfileParser.user(html, name)
            ?: timeline?.optJSONArray("edges")?.objects()?.firstOrNull()?.optJSONObject("node")?.let(MediaParsers::userOf)
            ?: throw IgException.AccountNotFound(name)
        return FeedPage(user = user, posts = posts)
    }

    /** Tus publicaciones guardadas en Instagram, de más reciente a más antigua. */
    suspend fun saved(maxId: String? = null): FeedPage {
        if (!session.isLoggedIn()) throw IgException.NeedsLogin()
        val q = maxId?.let { "?max_id=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        return MediaParsers.savedFeed(ig.getJson("$BASE/api/v1/feed/saved/posts/$q"), "guardados")
    }

    private companion object {
        const val SOURCE = "perfil"
    }
}
