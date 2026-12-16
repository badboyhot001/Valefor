package io.valefor.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

/** Reglas puras del actualizador interno (probables en JVM). */
object ApkUpdateRules {
    private val safeChars = Regex("[^A-Za-z0-9._-]")

    fun fileName(version: String): String {
        val clean = version.trim().removePrefix("v").replace(safeChars, "_").ifEmpty { "latest" }
        return "Valefor-$clean.apk"
    }

    /** Todo APK es un archivo ZIP y empieza por los bytes `PK` (0x50 0x4B). */
    fun isZipHeader(bytes: ByteArray, count: Int): Boolean =
        count >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    fun formatProgress(downloaded: Long, total: Long): String {
        val mb = downloaded / (1024.0 * 1024.0)
        return if (total > 0L) {
            val totalMb = total / (1024.0 * 1024.0)
            val pct = ((downloaded * 100L) / total).coerceIn(0L, 100L)
            String.format(Locale.US, "%.1f / %.1f MB · %d%%", mb, totalMb, pct)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }
}

/**
 * Descarga el APK de una nueva versión de Valefor dentro de la propia app (caché privada)
 * y abre directamente el instalador del sistema encima de la app mediante [FileProvider].
 */
class AppUpdater(private val context: Context, private val http: OkHttpClient) {
    private val dir get() = File(context.cacheDir, "updates")

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Devuelve el APK ya descargado si existe y es un archivo ZIP/APK íntegro. */
    fun existingApk(version: String): File? {
        val f = File(dir, ApkUpdateRules.fileName(version))
        return f.takeIf { it.isFile && it.length() > MIN_APK_BYTES && hasZipMagic(it) }
    }

    /** Borra APKs antiguos de la caché para no acumular espacio tras actualizar. */
    fun cleanupOld(keepVersion: String? = null) {
        val d = dir
        if (!d.exists()) return
        val keep = keepVersion?.let(ApkUpdateRules::fileName)
        d.listFiles()?.forEach { f ->
            if (keep == null || f.name != keep) f.delete()
        }
    }

    /**
     * Descarga el APK de [release] en caché privada verificando cabecera ZIP y tamaño completo.
     * [onProgress] recibe `(progreso 0f..1f o -1f si indeterminado, texto legible)`.
     */
    suspend fun download(release: Release, onProgress: (Float, String) -> Unit): File = withContext(Dispatchers.IO) {
        existingApk(release.version)?.let { return@withContext it }
        dir.mkdirs()
        cleanupOld(keepVersion = release.version)

        val target = File(dir, ApkUpdateRules.fileName(release.version))
        val part = File(dir, "${target.name}.part")
        part.delete()

        val req = Request.Builder()
            .url(release.apkUrl)
            .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            .header("User-Agent", "Valefor")
            .build()

        val call = http.newCall(req)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("GitHub respondió HTTP ${resp.code}")
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                if ("text/html" in contentType) {
                    throw IOException("El enlace devolvió una página web en lugar del APK.")
                }
                val body = resp.body ?: throw IOException("Respuesta vacía al descargar el APK.")
                val total = body.contentLength()
                var written = 0L
                var checkedMagic = false
                var lastEmit = 0L

                onProgress(if (total > 0L) 0f else -1f, "Descargando v${release.version}…")
                body.byteStream().use { input ->
                    FileOutputStream(part).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            if (n == 0) continue
                            if (!checkedMagic) {
                                if (!ApkUpdateRules.isZipHeader(buf, n)) {
                                    throw IOException("El archivo descargado no es un APK válido.")
                                }
                                checkedMagic = true
                            }
                            output.write(buf, 0, n)
                            written += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                val frac = if (total > 0L) (written.toFloat() / total).coerceIn(0f, 1f) else -1f
                                onProgress(frac, ApkUpdateRules.formatProgress(written, total))
                            }
                        }
                    }
                }
                if (written <= MIN_APK_BYTES) throw IOException("El APK descargado está incompleto.")
                if (total > 0L && written != total) throw IOException("La descarga se cortó antes de terminar.")
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            onProgress(1f, "Listo para instalar")
            target
        } catch (e: CancellationException) {
            call.cancel()
            part.delete()
            throw e
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }

    /** Abre directamente el instalador de Android para actualizar encima de la versión actual. */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** Pantalla del sistema para conceder una única vez el permiso "Instalar apps desconocidas" a Valefor. */
    fun unknownSourcesIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun hasZipMagic(file: File): Boolean = runCatching {
        FileInputStream(file).use { fis ->
            val head = ByteArray(2)
            ApkUpdateRules.isZipHeader(head, fis.read(head))
        }
    }.getOrDefault(false)

    private companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
        const val MIN_APK_BYTES = 1024L
    }
}
