package io.valefor.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Las dos apps de WhatsApp y dónde guardan los estados que ya viste. */
enum class WaApp(val label: String, val pkg: String, val statusPath: String, val prefix: String) {
    WhatsApp("WhatsApp", "com.whatsapp", "Android/media/com.whatsapp/WhatsApp/Media/.Statuses", "whatsapp"),
    Business(
        "WhatsApp Business",
        "com.whatsapp.w4b",
        "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
        "wabusiness",
    ),
}

/** Un estado en la carpeta de WhatsApp. [modified] en milisegundos. */
data class WaStatus(val uri: Uri, val name: String, val isVideo: Boolean, val modified: Long, val size: Long)

/** Reglas puras (sin Android), con tests. */
object WaRules {
    private val IMAGE = setOf("jpg", "jpeg", "png", "webp")
    private val VIDEO = setOf("mp4", "3gp", "mkv")

    private fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

    /** Solo fotos y vídeos: fuera ".nomedia" y archivos a medio bajar. */
    fun isMedia(name: String): Boolean = !name.startsWith(".") && (ext(name) in IMAGE || ext(name) in VIDEO)

    fun isVideo(name: String): Boolean = ext(name) in VIDEO

    fun mime(name: String): String = when (ext(name)) {
        "mp4" -> "video/mp4"
        "3gp" -> "video/3gpp"
        "mkv" -> "video/x-matroska"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }

    /** Nombre en la galería: "whatsapp_estado_<nombre original>". El original ya es único (un id de WhatsApp). */
    fun savedName(app: WaApp, name: String): String = "${app.prefix}_estado_$name"

    /** Id del documento de la carpeta de estados (almacenamiento interno, volumen "primary"). */
    fun statusDocId(app: WaApp): String = "primary:${app.statusPath}"

    /**
     * La carpeta elegida sirve si es la de estados o una que la contiene (por ejemplo, Media/): desde ahí se
     * puede bajar hasta .Statuses. Una carpeta distinta no sirve.
     */
    fun covers(treeDocId: String, app: WaApp): Boolean {
        val target = statusDocId(app)
        return target == treeDocId || target.startsWith(treeDocId.trimEnd('/') + "/")
    }
}

/**
 * Estados de WhatsApp: WhatsApp guarda en el móvil los que ya abriste. Valefor solo los lee de esa carpeta,
 * con el permiso que le das una vez eligiéndola (Android no deja leerla de otra forma). Sin internet.
 */
class WhatsAppStatuses(private val context: Context, private val prefs: Prefs) {

    fun isInstalled(app: WaApp): Boolean = runCatching {
        context.packageManager.getPackageInfo(app.pkg, 0)
        true
    }.getOrDefault(false)

    /** La carpeta concedida, si el permiso sigue vigente. */
    fun access(app: WaApp): Uri? {
        val saved = prefs.waTree(app.pkg)?.let(Uri::parse) ?: return null
        val held = context.contentResolver.persistedUriPermissions.any { it.uri == saved && it.isReadPermission }
        return saved.takeIf { held }
    }

    /** Abre el selector de carpetas ya dentro de la carpeta de estados: basta con tocar "Usar esta carpeta". */
    fun accessIntent(app: WaApp): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(EXTERNAL_AUTHORITY, WaRules.statusDocId(app)),
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }

    /** Guarda el permiso si la carpeta elegida es la buena. Si no, devuelve false y no guarda nada. */
    fun grant(app: WaApp, tree: Uri): Boolean {
        if (tree.authority != EXTERNAL_AUTHORITY) return false
        val docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return false
        if (!WaRules.covers(docId, app)) return false
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onFailure { return false }
        // Si había otra carpeta concedida para esta app, se suelta.
        prefs.waTree(app.pkg)?.let(Uri::parse)?.takeIf { it != tree }?.let { old ->
            runCatching { context.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        prefs.setWaTree(app.pkg, tree.toString())
        return true
    }

    fun revoke(app: WaApp) {
        prefs.waTree(app.pkg)?.let(Uri::parse)?.let { old ->
            runCatching { context.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        prefs.setWaTree(app.pkg, null)
    }

    /** Los estados de la carpeta, el más reciente primero. Lanza [SecurityException] si se perdió el permiso. */
    suspend fun list(app: WaApp): List<WaStatus> = withContext(Dispatchers.IO) {
        val tree = access(app) ?: throw SecurityException("Sin acceso a la carpeta de estados")
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, WaRules.statusDocId(app))
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val out = mutableListOf<WaStatus>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (!WaRules.isMedia(name)) continue
                out += WaStatus(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                    name = name,
                    isVideo = WaRules.isVideo(name),
                    modified = c.getLong(2),
                    size = c.getLong(3),
                )
            }
        }
        out.sortedByDescending { it.modified }
    }

    private companion object {
        const val EXTERNAL_AUTHORITY = "com.android.externalstorage.documents"
    }
}
