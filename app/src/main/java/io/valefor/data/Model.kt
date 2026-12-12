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
)

/** [username] puede faltar: Instagram ya no lo da en la ruta web del perfil; entonces se muestra el nombre. */
data class Profile(val username: String?, val fullName: String?, val picUrl: String?) {
    val displayName: String? get() = username?.let { "@$it" } ?: fullName
}
