package io.valefor.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Abre páginas reales de X (Twitter) en un navegador oculto con la sesión del usuario. Sirve para
 * posts sensibles (+18), cuentas privadas que sigues y para resolver tu propio `@usuario` y foto.
 *
 * Observa pasivamente los medios que carga la propia página (listas HLS `.m3u8` / MP4 en `video.twimg.com`,
 * fotos en `pbs.twimg.com/media/` y metadatos OG del post), sin forjar consultas internas.
 */
class XPageBridge(private val context: Context, private val userAgent: String) {

    private var webView: WebView? = null
    private var loaded: CompletableDeferred<Unit>? = null
    private val mutex = Mutex()

    @Volatile
    private var activeTweetId: String? = null
    @Volatile
    private var tweetDeferred: CompletableDeferred<IgPost?>? = null
    @Volatile
    private var capturedVideoUrl: String? = null
    @Volatile
    private var loginRedirected: Boolean = false

    private val pendingJs = ConcurrentHashMap<String, CompletableDeferred<String>>()

    private inner class JsApi {
        @JavascriptInterface
        fun onGraphQl(body: String) {
            val tid = activeTweetId ?: return
            val target = tweetDeferred ?: return
            if (target.isCompleted) return
            if (tid in body) {
                XParsers.fromGraphQl(body, tid)?.let { post ->
                    if (!target.isCompleted) target.complete(post)
                }
            }
        }

        @JavascriptInterface
        fun onEval(id: String, payload: String) {
            pendingJs.remove(id)?.complete(payload)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun ensureWebView(): WebView {
        webView?.let { return it }
        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.blockNetworkImage = true
            settings.userAgentString = userAgent
            layout(0, 0, 1080, 1920)
            addJavascriptInterface(JsApi(), "ValeforX")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    if (activeTweetId != null && capturedVideoUrl == null) {
                        val u = request?.url?.toString().orEmpty()
                        if (isMasterVideoUrl(u)) capturedVideoUrl = u
                    }
                    return null
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    view?.evaluateJavascript(observerScript(), null)
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    view?.evaluateJavascript(observerScript(), null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    view?.evaluateJavascript(observerScript(), null)
                    if (url != null && ("/i/flow/login" in url || "/login" in url)) {
                        loginRedirected = true
                        tweetDeferred?.let { if (!it.isCompleted) it.completeExceptionally(XException.NeedsLogin()) }
                    }
                    loaded?.let { if (!it.isCompleted) it.complete(Unit) }
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        val ex = IOException("No se pudo abrir X: ${error?.description}")
                        loaded?.let { if (!it.isCompleted) it.completeExceptionally(ex) }
                        tweetDeferred?.let { if (!it.isCompleted) it.completeExceptionally(ex) }
                    }
                }
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        webView = wv
        return wv
    }

    /** Solo en el hilo principal. Tira el navegador oculto al cambiar de cuenta. */
    fun reset() {
        activeTweetId = null
        capturedVideoUrl = null
        loginRedirected = false
        tweetDeferred?.let { if (!it.isCompleted) it.completeExceptionally(IOException("Se cambió de cuenta")) }
        tweetDeferred = null
        loaded?.let { if (!it.isCompleted) it.completeExceptionally(IOException("Se cambió de cuenta")) }
        loaded = null
        pendingJs.values.forEach { it.completeExceptionally(IOException("Se cambió de cuenta")) }
        pendingJs.clear()
        webView?.destroy()
        webView = null
    }

    /** Abre el post [tweetId] en X con la sesión activa y extrae sus vídeos (HLS/MP4) o fotos. */
    suspend fun loadTweet(tweetId: String): IgPost? = mutex.withLock {
        val gqlResult = CompletableDeferred<IgPost?>()
        val pageLoaded = CompletableDeferred<Unit>()
        activeTweetId = tweetId
        capturedVideoUrl = null
        loginRedirected = false
        tweetDeferred = gqlResult
        loaded = pageLoaded
        try {
            withContext(Dispatchers.Main) {
                ensureWebView().loadUrl("${XSession.BASE}/i/status/$tweetId")
            }
            runCatching { withTimeout(15_000) { pageLoaded.await() } }
            if (loginRedirected) throw XException.NeedsLogin()

            // Esperar brevemente hasta que llegue la respuesta GraphQL, el vídeo HLS/MP4 o las fotos en el DOM.
            var lastSnap: JSONObject? = null
            for (attempt in 0 until 20) {
                if (loginRedirected) throw XException.NeedsLogin()
                if (gqlResult.isCompleted) {
                    return@withLock runCatching { gqlResult.await() }.getOrNull()
                }
                val snap = readTweetSnapshot()
                if (snap != null) {
                    lastSnap = snap
                    val hasVideoTag = snap.optBoolean("hasVideo")
                    val photos = snap.optJSONArray("photos")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) } }.orEmpty()
                    val video = capturedVideoUrl
                    // Listo si ya tenemos vídeo interceptado, o si hay fotos y no hay reproductor de vídeo pendiente.
                    if (video != null || (!hasVideoTag && photos.isNotEmpty() && attempt >= 2)) {
                        buildPostFromSnapshot(tweetId, snap, video)?.let { return@withLock it }
                    }
                }
                delay(450)
            }
            if (loginRedirected) throw XException.NeedsLogin()
            lastSnap?.let { buildPostFromSnapshot(tweetId, it, capturedVideoUrl) }
        } finally {
            activeTweetId = null
            tweetDeferred = null
            capturedVideoUrl = null
            // Detener cualquier reproducción o descarga de segmentos del WebView oculto.
            withContext(Dispatchers.Main) { webView?.loadUrl("about:blank") }
        }
    }

    /** Lee `@usuario`, nombre y foto 400×400 desde `x.com/i/user/<userId>` (que redirige a tu perfil). */
    suspend fun loadOwnProfile(userId: String?): Triple<String?, String?, String?> = mutex.withLock {
        val raw = withContext(Dispatchers.Main) {
            val wv = ensureWebView()
            val pageLoaded = CompletableDeferred<Unit>()
            loaded = pageLoaded
            val targetUrl = if (!userId.isNullOrBlank()) "${XSession.BASE}/i/user/$userId" else "${XSession.BASE}/home"
            wv.loadUrl(targetUrl)
            try {
                withTimeout(15_000) { pageLoaded.await() }
            } catch (_: Exception) {
                return@withContext ""
            }
            delay(1500)
            evalJs(
                """
                (function(){
                  function meta(k){
                    var el = document.querySelector('meta[property="'+k+'"],meta[name="'+k+'"]');
                    return el ? (el.getAttribute('content') || '') : '';
                  }
                  var img = document.querySelector('img[src*="profile_images"]');
                  return JSON.stringify({
                    url: location.href,
                    ogTitle: meta('og:title') || document.title || '',
                    ogImage: meta('og:image'),
                    fallbackImg: img ? img.src : ''
                  });
                })()
                """.trimIndent(),
            )
        }
        withContext(Dispatchers.Main) { webView?.loadUrl("about:blank") }
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return@withLock Triple(null, null, null)
        XParsers.parseProfilePage(
            finalUrl = o.optString("url"),
            ogTitle = o.str("ogTitle"),
            ogImage = o.str("ogImage"),
            fallbackImg = o.str("fallbackImg"),
        )
    }

    private suspend fun readTweetSnapshot(): JSONObject? {
        val raw = withContext(Dispatchers.Main) {
            evalJs(
                """
                (function(){
                  function meta(k){
                    var el = document.querySelector('meta[property="'+k+'"],meta[name="'+k+'"]');
                    return el ? (el.getAttribute('content') || '') : '';
                  }
                  var scope = document.querySelector('article') || document.body;
                  var video = scope ? scope.querySelector('video') : null;
                  var poster = video ? (video.getAttribute('poster') || '') : '';
                  var photos = [];
                  if (scope) {
                    var imgs = scope.querySelectorAll('img[src*="pbs.twimg.com/media/"]');
                    for (var i = 0; i < imgs.length && photos.length < 8; i++) {
                      if (imgs[i].src) photos.push(imgs[i].src);
                    }
                  }
                  var avatarEl = scope ? scope.querySelector('img[src*="profile_images"]') : null;
                  return JSON.stringify({
                    url: meta('og:url') || location.href,
                    ogTitle: meta('og:title') || document.title || '',
                    ogDesc: meta('og:description'),
                    published: meta('article:published_time'),
                    avatar: avatarEl ? avatarEl.src : '',
                    hasVideo: !!video,
                    poster: poster,
                    photos: photos
                  });
                })()
                """.trimIndent(),
            )
        }
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun buildPostFromSnapshot(tweetId: String, snap: JSONObject, videoUrl: String?): IgPost? {
        val photos = snap.optJSONArray("photos")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        }.orEmpty()
        return XParsers.fromPageSnapshot(
            tweetId = tweetId,
            finalUrl = snap.optString("url"),
            ogTitle = snap.str("ogTitle"),
            ogDesc = snap.str("ogDesc"),
            publishedTime = snap.str("published"),
            avatarUrl = snap.str("avatar"),
            videoUrl = videoUrl,
            videoPoster = snap.str("poster"),
            photoUrls = photos,
        )
    }

    private suspend fun evalJs(expr: String): String {
        val wv = webView ?: return ""
        val id = UUID.randomUUID().toString()
        val eval = CompletableDeferred<String>()
        pendingJs[id] = eval
        val q = JSONObject.quote(id)
        wv.evaluateJavascript("try { ValeforX.onEval($q, $expr); } catch(e) { ValeforX.onEval($q, '{}'); }", null)
        return runCatching { withTimeout(6_000) { eval.await() } }.getOrDefault("")
    }

    private fun isMasterVideoUrl(url: String): Boolean {
        if ("video.twimg.com/" !in url) return false
        if (".m3u8" in url) {
            // Solo la lista maestra (contiene todas las resoluciones + audio), no las sub-listas de una pista.
            return "/pl/avc1/" !in url && "/pl/mp4a/" !in url
        }
        // GIFs (`tweet_video/...mp4`) o MP4 progresivos directos (excluye segmentos de inicialización `/0/0/`).
        return ".mp4" in url && "/0/0/" !in url && "/aud/" !in url
    }

    private fun observerScript(): String = """
        (function(){
          if(window.__vfXHooked) return;
          window.__vfXHooked = true;
          function check(url, text){
            try {
              var u = String(url || '');
              if(!text) return;
              if(u.indexOf('TweetDetail') !== -1 || u.indexOf('TweetResultByRestId') !== -1) {
                ValeforX.onGraphQl(text);
              }
            } catch(e){}
          }
          var origFetch = window.fetch;
          if(origFetch){
            window.fetch = function(input){
              var u = typeof input === 'string' ? input : (input && input.url) || '';
              return origFetch.apply(this, arguments).then(function(res){
                try { res.clone().text().then(function(t){ check(u, t); }); } catch(e){}
                return res;
              });
            };
          }
          var origOpen = XMLHttpRequest.prototype.open;
          var origSend = XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.open = function(m, u){ this.__vfUrl = u; return origOpen.apply(this, arguments); };
          XMLHttpRequest.prototype.send = function(){
            this.addEventListener('load', function(){
              try {
                if (this.responseType === '' || this.responseType === 'text') check(this.__vfUrl, this.responseText);
              } catch(e){}
            });
            return origSend.apply(this, arguments);
          };
        })();
    """.trimIndent()
}
