package io.valefor.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.BaseColumns
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class SavedFile(val uri: Uri, val name: String, val mime: String, val existed: Boolean)

/**
 * Guarda en la galería, fotos y vídeos juntos en DCIM/Valefor: es la carpeta que todas las galerías
 * (también la de Xiaomi) muestran como álbum y en la línea de tiempo. No necesita permisos.
 */
class MediaDownloader(private val context: Context, private val http: OkHttpClient) {

    suspend fun save(post: IgPost, item: MediaItem, onProgress: (Float) -> Unit): SavedFile = withContext(Dispatchers.IO) {
        val ext = if (item.isVideo) "mp4" else imageExt(item.url)
        val mime = when (ext) {
            "mp4" -> "video/mp4"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            "png" -> "image/png"
            else -> "image/jpeg"
        }
        val suffix = if (post.items.size > 1) "_${item.index + 1}" else ""
        val name = item.fileKey?.let { "${post.owner}_$it.$ext" } ?: "${post.owner}_${post.shortcode}$suffix.$ext"
        val collection = if (item.isVideo) VIDEOS else IMAGES
        val dir = DIR
        val resolver = context.contentResolver

        findExisting(collection, dir, name)?.let {
            onProgress(1f)
            return@withContext SavedFile(it, name, mime, existed = true)
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
            // Sin fecha de captura, algunas galerías (MIUI/HyperOS) lo colocan en 1970, al fondo de todo.
            put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis())
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("No se pudo crear el archivo en la galería")
        try {
            val request = Request.Builder().url(item.url).header("Referer", "${InstagramClient.BASE}/").build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("El servidor respondió ${resp.code}")
                val body = resp.body ?: throw IOException("Respuesta vacía")
                val total = body.contentLength()
                val out = resolver.openOutputStream(uri) ?: throw IOException("No se pudo escribir el archivo")
                out.use {
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var reported = 0f
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                            if (total > 0) {
                                val p = done.toFloat() / total
                                if (p - reported >= 0.02f) {
                                    reported = p
                                    onProgress(p)
                                }
                            }
                        }
                    }
                }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            onProgress(1f)
            SavedFile(uri, name, mime, existed = false)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    /**
     * La 0.2.0 guardaba en Pictures/Valefor y Movies/Valefor, que la galería de Xiaomi esconde. Mueve esos
     * archivos (solo los creados por esta app) a DCIM/Valefor y les pone fecha. Devuelve cuántos movió.
     */
    suspend fun migrateLegacy(): Int = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var moved = 0
        val legacy = listOf(
            IMAGES to "${Environment.DIRECTORY_PICTURES}/Valefor/",
            VIDEOS to "${Environment.DIRECTORY_MOVIES}/Valefor/",
        )
        for ((collection, old) in legacy) {
            val cols = arrayOf(BaseColumns._ID, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DATE_TAKEN)
            runCatching {
                resolver.query(collection, cols, "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(old), null)?.use { c ->
                    while (c.moveToNext()) {
                        val uri = ContentUris.withAppendedId(collection, c.getLong(0))
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.RELATIVE_PATH, DIR)
                            if (c.isNull(2)) put(MediaStore.MediaColumns.DATE_TAKEN, c.getLong(1) * 1000)
                        }
                        if (runCatching { resolver.update(uri, values, null, null) }.getOrDefault(0) > 0) moved++
                    }
                }
            }
        }
        moved
    }

    private fun findExisting(collection: Uri, dir: String, name: String): Uri? =
        context.contentResolver.query(
            collection,
            arrayOf(BaseColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(dir, name),
            null,
        )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null }

    private fun imageExt(url: String): String =
        when (val e = Uri.parse(url).path?.substringAfterLast('.', "")?.lowercase()) {
            "jpeg", "jpg", null, "" -> "jpg"
            "webp", "heic", "png" -> e
            else -> "jpg"
        }

    private companion object {
        val DIR = "${Environment.DIRECTORY_DCIM}/Valefor/"
        val IMAGES: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val VIDEOS: Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }
}
