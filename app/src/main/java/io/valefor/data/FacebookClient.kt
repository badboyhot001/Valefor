package io.valefor.data

/**
 * Vídeos, reels y fotos de Facebook: abre la página real con [FacebookPageBridge] (igual que lo haría una
 * persona, con la sesión del navegador interno) y la convierte en [IgPost] con [FacebookParsers]. En
 * pruebas: no toca historias ni álbumes completos.
 */
class FacebookClient(
    private val bridge: FacebookPageBridge,
    private val throttle: Throttle,
    private val facebook: FacebookSessionStore,
) {
    suspend fun fetch(url: String): IgPost {
        if (!facebook.isLoggedIn()) throw FbException.NeedsLogin()
        throttle.await()
        val page = bridge.load(url)
        return FacebookParsers.parse(page.html, page.finalUrl)
    }

    /**
     * @usuario y foto de la cuenta activa, para mostrarlos en Ajustes. Null si algo falla: no es crítico.
     * Va directa a `facebook.com/<id>` porque "/me/" termina en el muro general, sin datos del perfil.
     */
    suspend fun fetchOwnProfile(): Pair<String?, String?> {
        if (!facebook.isLoggedIn()) return null to null
        val id = facebook.activeId.value ?: return null to null
        throttle.await()
        val page = runCatching { bridge.load("${FacebookSession.BASE}/$id") }.getOrNull() ?: return null to null
        return FacebookParsers.parseOwnProfile(page.html)
    }
}
