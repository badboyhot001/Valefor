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

    private companion object {
        /** El del WebView del sistema, sin las marcas de WebView: así el login y las peticiones parecen el mismo Chrome. */
        fun browserUserAgent(context: Context): String =
            runCatching { WebSettings.getDefaultUserAgent(context) }
                .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                .replace("; wv", "")
                .replace(Regex("""\s?Version/\d+(\.\d+)*"""), "")
    }
}
