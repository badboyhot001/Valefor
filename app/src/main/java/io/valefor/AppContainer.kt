package io.valefor

import android.content.Context
import android.webkit.WebSettings
import io.valefor.data.AppUpdater
import io.valefor.data.DownloadCenter
import io.valefor.data.ExtractorChain
import io.valefor.data.FacebookClient
import io.valefor.data.FacebookPageBridge
import io.valefor.data.FacebookSessionStore
import io.valefor.data.FavoritesStore
import io.valefor.data.FeedRepository
import io.valefor.data.SaveOptions
import io.valefor.data.UpdateChecker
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
import io.valefor.data.WhatsAppStatuses
import io.valefor.data.XClient
import io.valefor.data.XPageBridge
import io.valefor.data.XSessionStore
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
    val feeds = FeedRepository(ig, session)
    val favorites = FavoritesStore(prefs)
    val downloads = MediaDownloader(context, http)
    val history = HistoryStore(context) { prefs.historyLimit }
    val updates = UpdateChecker(http, GITHUB_REPO)
    val updater = AppUpdater(context.applicationContext, http)
    val whatsapp = WhatsAppStatuses(context, prefs)
    val facebook = FacebookSessionStore(prefs)
    private val fbThrottle = Throttle { prefs.minDelaySec * 1000L }
    private val fbBridge = FacebookPageBridge(context.applicationContext, session.userAgent)
    val facebookClient = FacebookClient(fbBridge, fbThrottle, facebook)

    val x = XSessionStore(prefs)
    private val xThrottle = Throttle { prefs.minDelaySec * 1000L }
    private val xBridge = XPageBridge(context.applicationContext, session.userAgent)
    val xClient = XClient(http, xBridge, xThrottle, x)

    /** Valefor está a la vista (lo marca MainActivity). Si no, el final de una descarga se avisa por notificación. */
    @Volatile
    var uiVisible = false

    val downloadCenter = DownloadCenter(
        downloads = downloads,
        history = history,
        options = { SaveOptions(perAccountFolder = prefs.perAccountFolder, maxQuality = prefs.maxQuality) },
        onBusyChanged = { busy, summary ->
            if (busy) DownloadService.start(context)
            else if (summary != null && !uiVisible) DownloadService.notifyDone(context, summary)
        },
    )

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

    // Facebook: en pruebas. Cambia solo su propio navegador oculto; el de Instagram no se toca
    // (viven en navegadores distintos, aunque comparten las cookies del sistema).
    suspend fun switchFbAccount(id: String): Boolean = facebook.switchTo(id).also { resetFbBridge() }
    suspend fun startAddingFbAccount() = facebook.startAdding().also { resetFbBridge() }
    suspend fun cancelAddingFbAccount() = facebook.cancelAdding().also { resetFbBridge() }
    suspend fun removeFbAccount(id: String) = facebook.remove(id).also { resetFbBridge() }

    suspend fun switchXAccount(id: String): Boolean = x.switchTo(id).also { resetXBridge() }
    suspend fun startAddingXAccount() = x.startAdding().also { resetXBridge() }
    suspend fun cancelAddingXAccount() = x.cancelAdding().also { resetXBridge() }
    suspend fun removeXAccount(id: String) = x.remove(id).also { resetXBridge() }

    private suspend fun resetBridge() = withContext(Dispatchers.Main) { bridge.reset() }
    private suspend fun resetFbBridge() = withContext(Dispatchers.Main) { fbBridge.reset() }
    private suspend fun resetXBridge() = withContext(Dispatchers.Main) { xBridge.reset() }

    private companion object {
        const val GITHUB_REPO = "badboyhot001/Valefor"

        /** El del WebView del sistema, sin las marcas de WebView: así el login y las peticiones parecen el mismo Chrome. */
        fun browserUserAgent(context: Context): String =
            runCatching { WebSettings.getDefaultUserAgent(context) }
                .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                .replace("; wv", "")
                .replace(Regex("""\s?Version/\d+(\.\d+)*"""), "")
    }
}
