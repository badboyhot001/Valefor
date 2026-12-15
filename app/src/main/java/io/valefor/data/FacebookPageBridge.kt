package io.valefor.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Abre la página real de Facebook en un navegador oculto, como lo haría una persona, y lee el HTML que
 * ya cargó. A diferencia de WebBridge (que imita las llamadas internas fetch() de Instagram), aquí no hace
 * falta imitar nada: el vídeo o la foto vienen ya dentro de esa misma página que sirve Facebook.
 */
class FacebookPageBridge(private val context: Context, private val userAgent: String) {

    data class Page(val finalUrl: String, val html: String)

    private var webView: WebView? = null
    private var loaded: CompletableDeferred<Unit>? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String>>()

    private inner class JsApi {
        @JavascriptInterface
        fun done(id: String, payload: String) {
            pending.remove(id)?.complete(payload)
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
            addJavascriptInterface(JsApi(), "ValeforFb")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    loaded?.let { if (!it.isCompleted) it.complete(Unit) }
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        loaded?.let { if (!it.isCompleted) it.completeExceptionally(IOException("No se pudo abrir Facebook: ${error?.description}")) }
                    }
                }
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        webView = wv
        return wv
    }

    /** Solo en el hilo principal. Tira el navegador interno (p. ej. al cambiar de cuenta): el siguiente arranca limpio. */
    fun reset() {
        pending.values.forEach { it.completeExceptionally(IOException("Se cambió de cuenta")) }
        pending.clear()
        loaded?.let { if (!it.isCompleted) it.completeExceptionally(IOException("Se cambió de cuenta")) }
        loaded = null
        webView?.destroy()
        webView = null
    }

    /** Navega a [url] y devuelve la dirección final (tras redirecciones) y el HTML ya cargado. */
    suspend fun load(url: String): Page {
        val payload = withContext(Dispatchers.Main) {
            val wv = ensureWebView()
            val pageLoaded = CompletableDeferred<Unit>()
            loaded = pageLoaded
            wv.loadUrl(url)
            try {
                withTimeout(20_000) { pageLoaded.await() }
            } catch (e: Exception) {
                reset()
                throw IOException(e.message ?: "Facebook no respondió", e)
            }
            // Algunas páginas (sobre todo fotos y carruseles) acaban de pintar su contenido justo
            // después del aviso de "página lista"; esta pausa deja que termine antes de leer el HTML.
            delay(1500)
            val id = UUID.randomUUID().toString()
            val result = CompletableDeferred<String>()
            pending[id] = result
            wv.evaluateJavascript(script(id), null)
            try {
                withTimeout(15_000) { result.await() }
            } catch (e: TimeoutCancellationException) {
                pending.remove(id)
                throw IOException("Facebook no respondió a tiempo")
            }
        }
        val o = JSONObject(payload)
        return Page(finalUrl = o.optString("url"), html = o.optString("html"))
    }

    private fun script(id: String): String {
        val q = JSONObject.quote(id)
        return """
            (function(){
              try {
                ValeforFb.done($q, JSON.stringify({url: location.href, html: document.documentElement.outerHTML}));
              } catch(e) {
                ValeforFb.done($q, JSON.stringify({url: location.href, html: ''}));
              }
            })();
        """.trimIndent()
    }
}
