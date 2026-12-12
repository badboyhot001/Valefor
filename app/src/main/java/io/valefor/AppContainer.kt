package io.valefor

import android.content.Context
import android.webkit.WebSettings
import io.valefor.data.ExtractorChain
import io.valefor.data.HistoryStore
import io.valefor.data.InstagramClient
import io.valefor.data.MediaDownloader
import io.valefor.data.Prefs
import io.valefor.data.SessionApiExtractor
import io.valefor.data.SessionStore
import io.valefor.data.StoriesRepository
import io.valefor.data.Throttle
import io.valefor.data.WebBridge
import io.valefor.data.WebGraphQlExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Dependencias de la app, creadas una sola vez. */
class AppContainer(context: Context) {
    val prefs = Prefs(context)
    val session = SessionStore(prefs, browserUserAgent(context))

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val r = chain.request()
            chain.proceed(if (r.header("User-Agent") == null) r.newBuilder().header("User-Agent", session.userAgent).build() else r)
        }
        .build()

    private val throttle = Throttle { prefs.minDelaySec * 1000L }
    private val bridge = WebBridge(context.applicationContext, session.userAgent)
    val ig = InstagramClient(http, session, throttle, bridge)
    val extractors = ExtractorChain(listOf(SessionApiExtractor(ig, session), WebGraphQlExtractor(ig, session)))
    val stories = StoriesRepository(ig, session)
    val downloads = MediaDownloader(context, http)
    val history = HistoryStore(context)

    suspend fun refreshProfile() {
        if (!session.isLoggedIn()) return
        ig.fetchProfile()?.let(session::saveProfile)
    }

    // Cambios de cuenta: el navegador interno se reinicia para no arrastrar datos de la sesión anterior.
    suspend fun switchAccount(id: String): Boolean = session.switchTo(id).also { resetBridge() }
    suspend fun startAddingAccount() = session.startAdding().also { resetBridge() }
    suspend fun cancelAddingAccount() = session.cancelAdding().also { resetBridge() }
    suspend fun removeAccount(id: String) = session.remove(id).also { resetBridge() }
    suspend fun logout() = session.logout().also { resetBridge() }

    private suspend fun resetBridge() = withContext(Dispatchers.Main) { bridge.reset() }

    private companion object {
        /** El del WebView del sistema, sin las marcas de WebView: así el login y las peticiones parecen el mismo Chrome. */
        fun browserUserAgent(context: Context): String =
            runCatching { WebSettings.getDefaultUserAgent(context) }
                .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                .replace("; wv", "")
                .replace(Regex("""\s?Version/\d+(\.\d+)*"""), "")
    }
}
