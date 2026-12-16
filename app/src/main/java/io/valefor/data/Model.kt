package io.valefor.data

/** Un archivo (foto o vídeo) dentro de una publicación o de unas historias. */
data class MediaItem(
    val index: Int,
    val isVideo: Boolean,
    val url: String,
    val thumbUrl: String,
    val width: Int,
    val height: Int,
    /** Id de Instagram del archivo (pk). En historias sirve para marcar la que venía en el enlace. */
    val id: String? = null,
    /** Segundos Unix. En historias, cuándo se publicó cada una. */
    val takenAt: Long = 0,
    /** Si no es null, el archivo se guarda como `usuario_<fileKey>`. Lo usan las historias. */
    val fileKey: String? = null,
    /** Manifiesto DASH del vídeo (XML). Trae calidades mayores que el MP4 directo, con imagen y audio aparte. */
    val dash: String? = null,
    /** Si es true, [url] por sí solo no tiene audio (vídeos de Facebook): hace falta unir con [dash] siempre. */
    val requiresDash: Boolean = false,
)

enum class PostKind { Post, Stories, Highlight }

/** Post, reel, carrusel, historias o destacada ya resueltos. [source] dice qué vía lo consiguió. */
data class IgPost(
    val shortcode: String,
    val owner: String,
    val ownerPic: String?,
    val caption: String?,
    val takenAt: Long,
    val items: List<MediaItem>,
    val source: String,
    val kind: PostKind = PostKind.Post,
    /** Id (pk) de la cuenta dueña, si se conoce. Sirve para pedir sus destacadas. */
    val ownerId: String? = null,
)

/** Una cuenta con historias activas en tu bandeja (la fila de círculos de Instagram). */
data class StoryReel(
    val userId: String,
    val username: String,
    val picUrl: String?,
    val latestAt: Long,
    val seen: Boolean,
    val count: Int,
    /** Ids de cada historia activa. Con ellos se pide cada una (la web ya no da el lote completo). */
    val mediaIds: List<String> = emptyList(),
    /** Nombre visible de la cuenta (opcional, sirve para buscar creadores por nombre real). */
    val fullName: String? = null,
)

/** Una cuenta de Instagram tal como sale en su perfil o en sus publicaciones. */
data class IgUser(
    val pk: String?,
    val username: String,
    val fullName: String?,
    val picUrl: String?,
    val isPrivate: Boolean = false,
)

/** Una tanda de publicaciones (perfil o guardados). [nextMaxId] pide la siguiente, si la hay. */
data class FeedPage(
    val user: IgUser?,
    val posts: List<IgPost>,
    val nextMaxId: String? = null,
)

/** [username] puede faltar: Instagram ya no lo da en la ruta web del perfil; entonces se muestra el nombre. */
data class Profile(val username: String?, val fullName: String?, val picUrl: String?) {
    val displayName: String? get() = username?.let { "@$it" } ?: fullName
}
