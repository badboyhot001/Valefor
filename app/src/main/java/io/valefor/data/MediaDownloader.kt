package io.valefor.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.BaseColumns
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedFile(val uri: Uri, val name: String, val mime: String, val existed: Boolean)

/** Cómo guardar: lo eligen los ajustes. */
data class SaveOptions(val perAccountFolder: Boolean = false, val maxQuality: Boolean = true)

/**
 * Guarda en la galería, fotos y vídeos juntos en DCIM/Valefor (o DCIM/Valefor/<cuenta>): es la carpeta que
 * todas las galerías (también la de Xiaomi) muestran como álbum. No necesita permisos.
 */
class MediaDownloader(private val context: Context, private val http: OkHttpClient) {

    suspend fun save(post: IgPost, item: MediaItem, opts: SaveOptions, onProgress: (Float) -> Unit): SavedFile =
        withContext(Dispatchers.IO) {
            val ext = if (item.isVideo) "mp4" else imageExt(item.url)
            val mime = when (ext) {
                "mp4" -> "video/mp4"
                "webp" -> "image/webp"
                "heic" -> "image/heic"
                "png" -> "image/png"
                else -> "image/jpeg"
            }
            val suffix = if (post.items.size > 1) "_${item.index + 1}" else ""
            val ownerBase = safeFileName(post.owner)
            val name = item.fileKey?.let { "${ownerBase}_$it.$ext" } ?: "${ownerBase}_${post.shortcode}$suffix.$ext"
            val collection = if (item.isVideo) VIDEOS else IMAGES
            val accountDir = "$DIR${safeFolder(post.owner)}/"
            val dir = if (opts.perAccountFolder) accountDir else DIR
            val resolver = context.contentResolver
            val referer = when (post.source) {
                "Facebook" -> "https://www.facebook.com/"
                "X" -> "https://x.com/"
                else -> "${InstagramClient.BASE}/"
            }

            // Ya descargado (en cualquiera de las dos carpetas): no se repite.
            (findExisting(collection, dir, name) ?: findExisting(collection, if (dir == DIR) accountDir else DIR, name))?.let {
                onProgress(1f)
                return@withContext SavedFile(it, name, mime, existed = true)
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
                put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis())
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IOException("No se pudo crear el archivo en la galería")
            try {
                var done = false
                val dash = item.dash
                if (item.isVideo && ".m3u8" in item.url) {
                    saveHls(item.url, uri, referer, opts.maxQuality, onProgress)
                    done = true
                } else if (item.isVideo && dash != null && (opts.maxQuality || item.requiresDash)) {
                    val pick = Dash.best(dash, minOf(item.width, item.height).takeIf { it > 0 } ?: 0)
                    if (pick != null) {
                        done = try {
                            saveDash(pick, uri, referer, onProgress)
                            DiagLog.note("vídeo en ${minOf(pick.video.width, pick.video.height)}p (DASH)")
                            true
                        } catch (e: IOException) {
                            DiagLog.note("DASH falló, uso el MP4 directo: ${e.message}")
                            false
                        } catch (e: IllegalStateException) {
                            DiagLog.note("DASH falló al unir, uso el MP4 directo: ${e.message}")
                            false
                        }
                    }
                }
                if (!done && item.requiresDash) {
                    DiagLog.note("Facebook: no se pudo unir el vídeo (dash=${dash != null}, done=$done)")
                    throw IOException("No se pudo unir el vídeo con su audio")
                }
                if (!done) {
                    val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("No se pudo escribir el archivo")
                    out.use { fetch(item.url, referer, it, onProgress) }
                }
                stampDate(uri, item.isVideo, ext, System.currentTimeMillis())
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                onProgress(1f)
                SavedFile(uri, name, mime, existed = false)
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
        }

    /** Baja imagen y audio del DASH a la caché y los une en el archivo de la galería. */
    private suspend fun saveDash(pick: Dash.Pick, uri: Uri, referer: String, onProgress: (Float) -> Unit) {
        val tmp = File(context.cacheDir, "dash").apply { mkdirs() }
        val v = File.createTempFile("vid", ".mp4", tmp)
        val a = pick.audio?.let { File.createTempFile("aud", ".m4a", tmp) }
        try {
            val audioShare = if (a != null) 0.12f else 0f
            FileOutputStream(v).use { fetch(pick.video.url, referer, it) { p -> onProgress(p * (0.95f - audioShare)) } }
            if (a != null) {
                FileOutputStream(a).use { fetch(pick.audio.url, referer, it) { p -> onProgress(0.95f - audioShare + p * audioShare) } }
            }
            currentCoroutineContext().ensureActive()
            val pfd = context.contentResolver.openFileDescriptor(uri, "rwt") ?: throw IOException("No se pudo escribir el archivo")
            pfd.use { merge(v, a, it.fileDescriptor) }
        } finally {
            v.delete()
            a?.delete()
        }
    }

    /** Baja un vídeo HLS fMP4 (como los de X: init `.mp4` + segmentos `.m4s`) y une vídeo y audio con MediaMuxer. */
    private suspend fun saveHls(masterUrl: String, uri: Uri, referer: String, maxQuality: Boolean, onProgress: (Float) -> Unit) {
        val masterText = fetchText(masterUrl, referer)
        val pick = Hls.pickMaster(masterText, masterUrl, maxQuality)
        val videoPlaylistUrl = pick?.videoPlaylist ?: masterUrl
        val videoPlaylist = if (pick != null) fetchText(videoPlaylistUrl, referer) else masterText
        val videoSegs = Hls.parseSegments(videoPlaylist, videoPlaylistUrl)
        if (videoSegs.isEmpty()) throw IOException("La lista HLS del vídeo está vacía")

        val audioSegs = pick?.audioPlaylist?.let { aUrl ->
            runCatching { Hls.parseSegments(fetchText(aUrl, referer), aUrl) }.getOrNull().orEmpty()
        }.orEmpty()

        val tmp = File(context.cacheDir, "hls").apply { mkdirs() }
        val v = File.createTempFile("vid", ".mp4", tmp)
        val a = if (audioSegs.isNotEmpty()) File.createTempFile("aud", ".m4a", tmp) else null
        try {
            val totalSegs = (videoSegs.size + audioSegs.size).coerceAtLeast(1)
            var doneSegs = 0
            FileOutputStream(v).use { out ->
                for (seg in videoSegs) {
                    currentCoroutineContext().ensureActive()
                    fetch(seg, referer, out) {}
                    doneSegs++
                    onProgress((doneSegs.toFloat() / totalSegs) * 0.94f)
                }
            }
            if (a != null) {
                FileOutputStream(a).use { out ->
                    for (seg in audioSegs) {
                        currentCoroutineContext().ensureActive()
                        fetch(seg, referer, out) {}
                        doneSegs++
                        onProgress((doneSegs.toFloat() / totalSegs) * 0.94f)
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            val pfd = context.contentResolver.openFileDescriptor(uri, "rwt") ?: throw IOException("No se pudo escribir el archivo")
            pfd.use { merge(v, a, it.fileDescriptor) }
            DiagLog.note("vídeo HLS en ${minOf(pick?.width ?: 0, pick?.height ?: 0)}p (${videoSegs.size}+${audioSegs.size} segs)")
        } finally {
            v.delete()
            a?.delete()
        }
    }

    private fun fetchText(url: String, referer: String): String {
        val request = Request.Builder().url(url).header("Referer", referer).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("El servidor respondió ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    /** Une la pista de vídeo y la de audio en un MP4, sin recodificar (rápido y sin perder calidad). */
    private fun merge(video: File, audio: File?, out: FileDescriptor) {
        class Src(val ex: MediaExtractor, val track: Int)
        val muxer = MediaMuxer(out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val sources = mutableListOf<Src>()
        try {
            for (f in listOfNotNull(video, audio)) {
                val ex = MediaExtractor().apply { setDataSource(f.path) }
                val t = (0 until ex.trackCount).firstOrNull { i ->
                    val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                    m.startsWith("video/") || m.startsWith("audio/")
                } ?: run {
                    ex.release()
                    throw IOException("El DASH no trae pista de ${if (f == video) "vídeo" else "audio"}")
                }
                ex.selectTrack(t)
                sources += Src(ex, muxer.addTrack(ex.getTrackFormat(t)))
            }
            muxer.start()
            val buf = ByteBuffer.allocateDirect(8 shl 20)
            val info = MediaCodec.BufferInfo()
            val live = sources.toMutableList()
            // Intercalar por tiempo: así el archivo final se reproduce fluido desde el principio.
            while (live.isNotEmpty()) {
                val s = live.minBy { it.ex.sampleTime }
                buf.clear()
                val n = s.ex.readSampleData(buf, 0)
                if (n < 0) {
                    live.remove(s)
                    continue
                }
                val key = s.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, n, s.ex.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(s.track, buf, info)
                s.ex.advance()
            }
            muxer.stop()
        } finally {
            runCatching { muxer.release() }
            sources.forEach { runCatching { it.ex.release() } }
        }
    }

    private suspend fun fetch(url: String, referer: String, out: OutputStream, onProgress: (Float) -> Unit) {
        val request = Request.Builder().url(url).header("Referer", referer).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("El servidor respondió ${resp.code}")
            val body = resp.body ?: throw IOException("Respuesta vacía")
            val total = body.contentLength()
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                var reported = 0f
                while (true) {
                    currentCoroutineContext().ensureActive()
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

    /**
     * Fecha de descarga dentro del archivo (EXIF en JPEG, caja mvhd en MP4). Android calcula la "fecha de
     * captura" leyendo el archivo, así que es la única forma de que la galería lo ponga arriba y no en 1970.
     */
    private fun stampDate(uri: Uri, isVideo: Boolean, ext: String, now: Long) {
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                if (isVideo) {
                    FileInputStream(pfd.fileDescriptor).channel.use { r ->
                        FileOutputStream(pfd.fileDescriptor).channel.use { w -> Mp4Dates.stamp(r, w, now / 1000) }
                    }
                } else if (ext == "jpg") {
                    val stamp = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(now))
                    ExifInterface(pfd.fileDescriptor).apply {
                        setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, stamp)
                        setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, stamp)
                        setAttribute(ExifInterface.TAG_DATETIME, stamp)
                        saveAttributes()
                    }
                }
            }
        }.onFailure { DiagLog.note("no pude fechar el archivo: ${it.message}") }
    }

    /**
     * Guarda un archivo temporal (p. ej. una historia capturada desde Telegram Web) en `DCIM/Valefor/<subdir>`,
     * con fecha EXIF/MP4 estampada. Si ya existía con el mismo nombre, no lo duplica.
     */
    suspend fun saveFile(source: File, name: String, mime: String, isVideo: Boolean, subdir: String, takenAt: Long): SavedFile =
        withContext(Dispatchers.IO) {
            val collection = if (isVideo) VIDEOS else IMAGES
            val dir = "$DIR$subdir/"
            findExisting(collection, dir, name)?.let { return@withContext SavedFile(it, name, mime, existed = true) }
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
                put(MediaStore.MediaColumns.DATE_TAKEN, takenAt)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IOException("No se pudo crear el archivo en la galería")
            try {
                val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("No se pudo escribir el archivo")
                FileInputStream(source).use { i -> out.use { o -> i.copyTo(o, 64 * 1024) } }
                val ext = name.substringAfterLast('.', "").lowercase().let { if (it == "jpeg") "jpg" else it }
                stampDate(uri, isVideo, ext, takenAt)
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                SavedFile(uri, name, mime, existed = false)
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
        }

    /**
     * Copia un archivo del móvil (un estado de WhatsApp) a DCIM/Valefor/<subdir>, con [takenAt] como fecha.
     * Si ya estaba, no lo repite.
     */
    suspend fun saveLocal(source: Uri, name: String, mime: String, isVideo: Boolean, subdir: String, takenAt: Long): SavedFile =
        withContext(Dispatchers.IO) {
            val collection = if (isVideo) VIDEOS else IMAGES
            val dir = "$DIR$subdir/"
            findExisting(collection, dir, name)?.let { return@withContext SavedFile(it, name, mime, existed = true) }
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
                put(MediaStore.MediaColumns.DATE_TAKEN, takenAt)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IOException("No se pudo crear el archivo en la galería")
            try {
                val input = resolver.openInputStream(source) ?: throw IOException("No se pudo leer el estado")
                val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("No se pudo escribir el archivo")
                input.use { i -> out.use { o -> i.copyTo(o, 64 * 1024) } }
                val ext = name.substringAfterLast('.', "").lowercase().let { if (it == "jpeg") "jpg" else it }
                stampDate(uri, isVideo, ext, takenAt)
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                SavedFile(uri, name, mime, existed = false)
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
        }

    /** Nombres ya guardados en DCIM/Valefor/<subdir> (solo los que creó Valefor). */
    suspend fun savedNames(subdir: String): Set<String> = withContext(Dispatchers.IO) {
        val names = mutableSetOf<String>()
        for (collection in listOf(IMAGES, VIDEOS)) {
            runCatching {
                context.contentResolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                    "${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                    arrayOf("$DIR$subdir/"),
                    null,
                )?.use { c -> while (c.moveToNext()) c.getString(0)?.let(names::add) }
            }
        }
        names
    }

    /**
     * La 0.2.0 guardaba en Pictures/Valefor y Movies/Valefor, que la galería de Xiaomi esconde. Mueve esos
     * archivos (solo los creados por esta app) a DCIM/Valefor. Devuelve cuántos movió.
     */
    suspend fun migrateLegacy(): Int = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var moved = 0
        val legacy = listOf(
            IMAGES to "${Environment.DIRECTORY_PICTURES}/Valefor/",
            VIDEOS to "${Environment.DIRECTORY_MOVIES}/Valefor/",
        )
        for ((collection, old) in legacy) {
            runCatching {
                resolver.query(collection, arrayOf(BaseColumns._ID), "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(old), null)?.use { c ->
                    while (c.moveToNext()) {
                        val uri = ContentUris.withAppendedId(collection, c.getLong(0))
                        val values = ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, DIR) }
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

    private fun imageExt(url: String): String {
        val uri = Uri.parse(url)
        val stp = uri.getQueryParameter("stp")?.lowercase().orEmpty()
        if ("dst-jpg" in stp) return "jpg"
        val ext = uri.getQueryParameter("format")?.lowercase()?.takeIf { it.isNotBlank() }
            ?: uri.path?.substringAfterLast('.', "")?.lowercase()
        return when (ext) {
            "jpeg", "jpg", null, "" -> "jpg"
            "webp", "heic", "png" -> ext
            else -> "jpg"
        }
    }

    private companion object {
        val DIR = "${Environment.DIRECTORY_DCIM}/Valefor/"
        val IMAGES: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val VIDEOS: Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        /** Nombre de carpeta seguro: los @usuario de Instagram ya lo son, pero por si acaso. */
        fun safeFolder(owner: String) = owner.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "instagram" }

        /** Limpia caracteres prohibidos en nombres de archivo (relevante para nombres de Facebook). */
        fun safeFileName(owner: String) = owner.replace(Regex("""[/\\:*?"<>|\r\n]+"""), "_").trim().take(60).ifBlank { "valefor" }
    }
}
