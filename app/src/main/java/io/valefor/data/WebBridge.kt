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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Hace las peticiones a Instagram desde dentro de un navegador (WebView oculto) abierto en instagram.com,
 * con fetch() igual que la propia web. Así llevan las mismas cookies, cabeceras Sec-Fetch y huellas de
 * Chrome que una visita normal; desde fuera (OkHttp) Instagram devolvía la página HTML en vez de datos.
 */
class WebBridge(private val context: Context, private val userAgent: String) {

    data class Response(val status: Int, val contentType: String, val finalUrl: String, val body: String, val wwwClaim: String?)

    private var webView: WebView? = null
    private var ready: CompletableDeferred<Unit>? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String>>()

    private inner class JsApi {
        @JavascriptInterface
        fun done(id: String, payload: String) {
            pending.remove(id)?.complete(payload)
        }
    }

    /** Solo en el hilo principal. Abre instagram.com/robots.txt: misma web (cookies y origen), casi sin peso. */
    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun ensureWebView(): CompletableDeferred<Unit> {
        val current = ready
        if (current != null && webView != null) return current
        val deferred = CompletableDeferred<Unit>()
        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.blockNetworkImage = true
            settings.userAgentString = userAgent
            addJavascriptInterface(JsApi(), "ValeforBridge")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!deferred.isCompleted) deferred.complete(Unit)
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true && !deferred.isCompleted) {
                        deferred.completeExceptionally(IOException("No se pudo abrir instagram.com: ${error?.description}"))
                    }
                }
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.loadUrl("${InstagramClient.BASE}/robots.txt")
        webView = wv
        ready = deferred
        return deferred
    }

    /** Solo en el hilo principal. Tira el navegador interno (p. ej. al cambiar de cuenta): el siguiente arranca limpio. */
    fun reset() {
        pending.values.forEach { it.completeExceptionally(IOException("Se cambió de cuenta")) }
        pending.clear()
        webView?.destroy()
        webView = null
        ready = null
    }

    suspend fun fetch(method: String, url: String, headers: Map<String, String>, formBody: String? = null): Response {
        val payload = withContext(Dispatchers.Main) {
            val r = ensureWebView()
            try {
                withTimeout(20_000) { r.await() }
            } catch (e: Exception) {
                reset()
                throw IOException(e.message ?: "El navegador interno no arrancó", e)
            }
            val id = UUID.randomUUID().toString()
            val result = CompletableDeferred<String>()
            pending[id] = result
            webView?.evaluateJavascript(script(id, method, url, headers, formBody), null)
                ?: throw IOException("El navegador interno no está disponible")
            try {
                withTimeout(45_000) { result.await() }
            } catch (e: TimeoutCancellationException) {
                pending.remove(id)
                throw IOException("Instagram no respondió a tiempo")
            }
        }
        val o = JSONObject(payload)
        if (o.has("error")) throw IOException(o.optString("error"))
        return Response(
            status = o.optInt("status"),
            contentType = o.optString("type"),
            finalUrl = o.optString("url"),
            body = o.optString("body"),
            wwwClaim = o.str("claim"),
        )
    }

    private fun script(id: String, method: String, url: String, headers: Map<String, String>, formBody: String?): String {
        val h = JSONObject(headers).toString()
        val body = if (formBody == null) "null" else JSONObject.quote(formBody)
        return """
            (function(){
              var id=${JSONObject.quote(id)};
              function send(o){ ValeforBridge.done(id, JSON.stringify(o)); }
              try {
                var h=$h;
                var m=document.cookie.match(/(?:^|;\s*)csrftoken=([^;]+)/);
                if(m) h['X-CSRFToken']=m[1];
                var claim=null; try{ claim=sessionStorage.getItem('www-claim-v2'); }catch(e){}
                h['X-IG-WWW-Claim']=claim||'0';
                var opts={method:${JSONObject.quote(method)},headers:h,credentials:'include',referrer:'https://www.instagram.com/'};
                var body=$body;
                if(body!==null){ opts.body=body; h['Content-Type']='application/x-www-form-urlencoded'; }
                fetch(${JSONObject.quote(url)},opts).then(function(r){
                  var c=r.headers.get('x-ig-set-www-claim');
                  if(c){ try{ sessionStorage.setItem('www-claim-v2',c); }catch(e){} }
                  return r.text().then(function(t){
                    send({status:r.status,type:r.headers.get('content-type')||'',url:r.url,body:t,claim:c});
                  });
                }).catch(function(e){ send({error:String(e)}); });
              } catch(e) { send({error:String(e)}); }
            })();
        """.trimIndent()
    }
}
