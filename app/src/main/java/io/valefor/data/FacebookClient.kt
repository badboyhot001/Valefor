package io.valefor.data

/** Resultado de abrir un enlace de Facebook. [selectedId] marca una historia concreta si venía en la URL. */
data class FbResult(val post: IgPost, val selectedId: String? = null)

/**
 * Vídeos, reels, historias y fotos de Facebook: abre la página real con [FacebookPageBridge] (igual que lo
 * haría una persona, con la sesión del navegador interno) y la convierte en [IgPost] con [FacebookParsers].
 */
class FacebookClient(
    private val bridge: FacebookPageBridge,
    private val throttle: Throttle,
    private val facebook: FacebookSessionStore,
) {
    suspend fun fetch(url: String): FbResult {
        if (!facebook.isLoggedIn()) throw FbException.NeedsLogin()
        throttle.await()
        val page = bridge.load(url)
        val post = FacebookParsers.parse(page.html, page.finalUrl)
        val selectedId = FbLinks.parseStory(page.finalUrl)?.cardId ?: FbLinks.parseStory(url)?.cardId
        return FbResult(post, selectedId)
    }

    /** Bandeja de amigos/cuentas con historias activas en Facebook (vista escritorio, sin marcar como vistas). */
    suspend fun tray(): List<StoryReel> {
        if (!facebook.isLoggedIn()) throw FbException.NeedsLogin()
        throttle.await()
        val first = bridge.load("${FacebookSession.BASE}/stories/", forceDesktop = true)
        updateOwnProfileFrom(first.html)
        val reels = FacebookParsers.parseStoryTray(first.html)
        if (reels.isNotEmpty()) return reels
        // Respaldo: la portada de escritorio también incrusta la bandeja si /stories/ vino sin ella.
        throttle.await()
        val home = bridge.load("${FacebookSession.BASE}/", forceDesktop = true)
        updateOwnProfileFrom(home.html)
        return FacebookParsers.parseStoryTray(home.html)
    }

    /** Historias activas de una persona de la bandeja de Facebook. */
    suspend fun reelStories(reel: StoryReel): IgPost {
        if (!facebook.isLoggedIn()) throw FbException.NeedsLogin()
        val card = reel.mediaIds.firstOrNull()?.let { "$it/" }.orEmpty()
        val url = "${FacebookSession.BASE}/stories/${reel.userId}/$card"
        throttle.await()
        val page = bridge.load(url, forceDesktop = true)
        return FacebookParsers.parse(page.html, page.finalUrl)
    }

    /**
     * Nombre y foto de la cuenta activa, para mostrarlos en Ajustes. Null si algo falla: no es crítico.
     * Usa vista de escritorio, que siempre incrusta CurrentUserInitialData y viewer.actor.profile_picture.
     */
    suspend fun fetchOwnProfile(): Pair<String?, String?> {
        if (!facebook.isLoggedIn()) return null to null
        val id = facebook.activeId.value ?: return null to null
        throttle.await()
        val page = runCatching { bridge.load("${FacebookSession.BASE}/$id", forceDesktop = true) }.getOrNull() ?: return null to null
        return FacebookParsers.parseOwnProfile(page.html, id)
    }

    private fun updateOwnProfileFrom(html: String) {
        val id = facebook.activeId.value ?: return
        val (name, pic) = FacebookParsers.parseOwnProfile(html, id)
        facebook.updateProfile(id, name, pic)
    }
}
