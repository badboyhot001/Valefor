package io.valefor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Versión publicada en GitHub. [apkUrl] es el APK adjunto, si lo hay; si no, la página de la versión. */
data class Release(val version: String, val apkUrl: String, val pageUrl: String, val notes: String?) {
    /** True cuando la release tiene un archivo `.apk` directo descargable dentro de la app. */
    val hasDirectApk: Boolean
        get() = apkUrl != pageUrl || apkUrl.substringBefore('?').endsWith(".apk", ignoreCase = true)
}

/**
 * Comprueba si hay una versión nueva en las Releases de GitHub del proyecto. Solo pide un JSON público:
 * no envía nada de la app ni de tus cuentas.
 */
class UpdateChecker(private val http: OkHttpClient, private val repo: String) {

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Valefor")
            .build()
        runCatching {
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use null
                parse(JSONObject(r.body?.string().orEmpty()))
            }
        }.getOrNull()
    }

    companion object {
        fun parse(json: JSONObject): Release? {
            val tag = json.str("tag_name") ?: return null
            val page = json.str("html_url") ?: return null
            val apk = json.optJSONArray("assets")?.objects()
                ?.firstOrNull { it.str("name")?.endsWith(".apk") == true }
                ?.str("browser_download_url")
            return Release(tag.removePrefix("v"), apk ?: page, page, json.str("body"))
        }

        /** "0.10.0" > "0.9.2". Ignora sufijos como "-dev". */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        fun encode(release: Release): String = JSONObject().apply {
            put("version", release.version)
            put("apkUrl", release.apkUrl)
            put("pageUrl", release.pageUrl)
            if (release.notes != null) put("notes", release.notes)
        }.toString()

        fun decode(raw: String?): Release? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                val v = o.str("version") ?: return null
                val apk = o.str("apkUrl") ?: return null
                val page = o.str("pageUrl") ?: apk
                Release(v, apk, page, o.str("notes"))
            }.getOrNull()
        }
    }
}
