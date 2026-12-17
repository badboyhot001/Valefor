package io.valefor.ui.telegram

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.valefor.data.PostCopy
import io.valefor.data.TgRules
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VfIcons
import io.valefor.ui.theme.Vf
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.UUID

/**
 * Pestaña integrada de Telegram Web (`web.telegram.org/k/`): se crea solo cuando el usuario
 * entra en la pestaña por primera vez y se oculta con `View.GONE` al cambiar a otra pestaña
 * para conservar la sesión abierta sin recargar ni consumir recursos en segundo plano.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun TelegramTabContent(
    vm: TelegramViewModel,
    active: Boolean,
    reloadSignal: Int,
    logoutSignal: Int,
    onStoryVisibleChange: (Boolean) -> Unit,
    onSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var progress by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.messages.collect { onSnackbar(it) } }

    // Detecta automáticamente si hay una historia abierta solo mientras la pestaña de Telegram está activa.
    LaunchedEffect(webView, active) {
        if (!active) return@LaunchedEffect
        while (true) {
            webView?.evaluateJavascript(detectStoryJs(), null)
            delay(1000)
        }
    }

    LaunchedEffect(active, state.detected != null) {
        onStoryVisibleChange(active && state.detected != null)
    }

    LaunchedEffect(reloadSignal) {
        if (reloadSignal > 0) {
            problem = null
            webView?.reload()
        }
    }

    LaunchedEffect(logoutSignal) {
        if (logoutSignal > 0) confirmLogout = true
    }

    // Si hay una historia abierta o historial interno en Telegram Web, Atrás navega ahí primero.
    BackHandler(enabled = active && (state.detected != null || webView?.canGoBack() == true)) {
        val wv = webView
        if (state.detected != null && wv != null) {
            wv.evaluateJavascript(closeStoryJs(), null)
        } else if (wv != null && wv.canGoBack()) {
            wv.goBack()
        }
    }

    val bridge = remember(vm) {
        object {
            @JavascriptInterface
            fun onDetect(payload: String) {
                val o = runCatching { JSONObject(payload) }.getOrNull()
                val src = o?.optString("src")?.takeIf { it.isNotBlank() }
                if (src == null) {
                    vm.onDetected(null)
                } else {
                    vm.onDetected(
                        DetectedTgStory(
                            key = o.optString("key").ifBlank { src },
                            src = src,
                            owner = o.optString("owner").ifBlank { "Telegram" },
                            isVideo = o.optBoolean("isVideo"),
                            isProtected = o.optBoolean("protected"),
                        ),
                    )
                }
            }

            @JavascriptInterface
            fun onChunk(txId: String, b64: String, pct: Double) {
                vm.onChunk(txId, b64, pct.toFloat())
            }

            @JavascriptInterface
            fun onDone(txId: String, mime: String) {
                vm.onFinished(txId, mime.takeIf { it.isNotBlank() })
            }

            @JavascriptInterface
            fun onError(txId: String, reason: String) {
                vm.onError(txId, reason.takeIf { it.isNotBlank() })
            }
        }
    }

    if (confirmLogout && active) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            containerColor = Vf.Lair,
            title = { Text("¿Cerrar sesión de Telegram?", color = Vf.Text) },
            text = {
                Text(
                    "Se borra el almacenamiento local de Telegram Web en este móvil. Tus cuentas de Instagram, Facebook y X no se tocan.",
                    color = Vf.TextDim,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    vm.logoutTelegram()
                    webView?.loadUrl(TgRules.WEB_URL)
                }) { Text("Cerrar sesión", color = Vf.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancelar", color = Vf.Text) } },
        )
    }

    Column(
        modifier
            .fillMaxSize()
            .then(if (active) Modifier.imePadding() else Modifier),
    ) {
        if (active && problem != null) {
            Row(
                Modifier.fillMaxWidth().background(Vf.Lair).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(Vf.Danger)
                Spacer(Modifier.width(10.dp))
                Text(problem.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Vf.Danger)
            }
        }
        if (active && progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Vf.Jade,
                trackColor = Vf.Cave,
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    val web = this
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.userAgentString = vm.userAgent
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
                    addJavascriptInterface(bridge, "ValeforTg")
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            problem = null
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) {
                                problem = "No se pudo abrir Telegram Web: ${error?.description ?: "error de red"}. Toca Recargar."
                            }
                        }
                    }
                    webView = web
                    loadUrl(TgRules.WEB_URL)
                }
            },
            update = { view ->
                view.visibility = if (active) View.VISIBLE else View.GONE
            },
            onRelease = {
                webView = null
                it.stopLoading()
                it.destroy()
            },
        )
        if (active) {
            StoryActionBar(
                state = state,
                storyFullscreen = state.detected != null,
                onCopyCreator = { handle -> onSnackbar("$handle copiado") },
                onSave = { story ->
                    val wv = webView ?: return@StoryActionBar
                    val txId = UUID.randomUUID().toString()
                    if (vm.startTransfer(txId, story)) {
                        wv.evaluateJavascript(captureStoryJs(txId, story.src, story.isVideo), null)
                    }
                },
            )
        }
    }
}

@Composable
private fun StoryActionBar(
    state: TelegramUiState,
    storyFullscreen: Boolean,
    onCopyCreator: (String) -> Unit,
    onSave: (DetectedTgStory) -> Unit,
) {
    val story = state.detected
    val clipboard = LocalClipboardManager.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(Vf.Lair)
            .border(1.dp, if (story != null && !story.isProtected) Vf.Jade.copy(alpha = 0.4f) else Vf.Border)
            .then(if (storyFullscreen) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (story == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(Vf.TextMuted)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Inicia sesión en Telegram Web y abre una historia para guardarla en tu botín.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
            }
        } else {
            val saved = story.key in state.savedKeys
            val creatorHandle = PostCopy.creatorHandle(story.owner, "Telegram")
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (story.isProtected) Vf.Warning else Vf.Success)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        story.owner,
                        style = MaterialTheme.typography.titleSmall,
                        color = Vf.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            story.isProtected -> "Historia protegida por el autor"
                            story.isVideo -> "Historia · Vídeo"
                            else -> "Historia · Foto"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (story.isProtected) Vf.Warning else Vf.TextDim,
                    )
                }
                if (creatorHandle != null) {
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(creatorHandle))
                        onCopyCreator(creatorHandle)
                    }) {
                        Icon(VfIcons.Copy, contentDescription = "Copiar $creatorHandle", tint = Vf.Jade, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (state.saving) {
                LinearProgressIndicator(
                    progress = { state.progress.coerceAtLeast(0.05f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = Vf.Jade,
                    trackColor = Vf.Cave,
                )
            }
            PrimaryButton(
                text = when {
                    state.saving -> "Guardando… ${(state.progress * 100).toInt()}%"
                    story.isProtected -> "Protegida por el autor"
                    saved -> "Guardada en el botín"
                    else -> "Guardar en el botín"
                },
                onClick = { onSave(story) },
                icon = if (saved) VfIcons.Check else VfIcons.Download,
                enabled = !state.saving && !story.isProtected,
                loading = state.saving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Busca el visor de historias abierto en Telegram Web K (`/k/`) o A (`/a/`) y devuelve el vídeo o foto
 * principal visible junto con el autor y si tiene restricción de guardado (`no-forwards`).
 *
 * No depende del tamaño de un único contenedor (en Web K `#stories-viewer` puede tener 0×0 por hijos
 * `position: fixed`): inspecciona todos los contenedores posibles y los elementos bajo el centro de pantalla.
 */
private fun detectStoryJs(): String = """
    (function(){
      try {
        var vw = window.innerWidth || document.documentElement.clientWidth || 360;
        var vh = window.innerHeight || document.documentElement.clientHeight || 640;

        function visibleMedia(el){
          if (!el) return false;
          var r = el.getBoundingClientRect();
          if (r.width < 160 || r.height < 180) return false;
          if (r.right < 20 || r.left > vw - 20 || r.bottom < 20 || r.top > vh - 20) return false;
          var st = getComputedStyle(el);
          return st.display !== 'none' && st.visibility !== 'hidden' && parseFloat(st.opacity || '1') > 0.05;
        }

        function isOverlayRoot(el){
          if (!el || el === document.body || el === document.documentElement) return false;
          var id = String(el.id || '').toLowerCase();
          var cls = String(el.className || '').toLowerCase();
          if (id.indexOf('stories-viewer') !== -1 || id === 'storyviewer') return true;
          if (cls.indexOf('stories-viewer') !== -1 || cls.indexOf('story-viewer') !== -1 || cls.indexOf('storyviewer') !== -1) return true;
          if (cls.indexOf('popup-stories') !== -1 || cls.indexOf('media-viewer') !== -1 || cls.indexOf('mediaviewer') !== -1) return true;
          if (cls.indexOf('story-slide') !== -1 || cls.indexOf('stories-slide') !== -1) return true;
          var st = getComputedStyle(el);
          if (st.position === 'fixed') {
            var r = el.getBoundingClientRect();
            var z = parseInt(st.zIndex || '0', 10) || 0;
            if (r.width >= vw * 0.8 && r.height >= vh * 0.7 && z >= 5) return true;
          }
          return false;
        }

        // Reunir todos los posibles visores de historias (evita quedarse atascado en un #stories-viewer vacío).
        var roots = [];
        function addRoot(el){
          if (el && roots.indexOf(el) === -1) roots.push(el);
        }

        var bySel = document.querySelectorAll(
          '#stories-viewer, #StoryViewer, .stories-viewer, .story-viewer, .popup-stories, .media-viewer-whole, ' +
          '[class*="stories-viewer"], [class*="story-viewer"], [class*="StoryViewer"], [class*="MediaViewer"], [class*="story-slide"], [class*="stories-slide"]'
        );
        for (var k = 0; k < bySel.length; k++) addRoot(bySel[k]);

        // Inspeccionar la pila de elementos justo en el centro de la pantalla (donde se muestra la historia).
        if (document.elementsFromPoint) {
          var pts = [
            [vw * 0.5, vh * 0.45],
            [vw * 0.5, vh * 0.55]
          ];
          for (var p = 0; p < pts.length; p++) {
            var stack = document.elementsFromPoint(pts[p][0], pts[p][1]) || [];
            for (var s = 0; s < stack.length; s++) {
              var cur = stack[s];
              if (isOverlayRoot(cur)) addRoot(cur);
              var par = cur && cur.parentElement;
              var hops = 0;
              while (par && hops < 6) {
                if (isOverlayRoot(par)) { addRoot(par); break; }
                par = par.parentElement;
                hops++;
              }
            }
          }
        }

        if (!roots.length) {
          ValeforTg.onDetect('{}');
          return;
        }

        function findOwner(root){
          var sels = [
            '.peer-title', '.story-header .title', '.stories-viewer-header .title',
            '.user-title', '[class*="peer-title"]', '[class*="StoryHeader"] [class*="title"]',
            '[class*="StoryHeader"] h3', '[class*="fullName"]', '.media-viewer-name', 'header .title'
          ];
          for (var i = 0; i < sels.length; i++) {
            var el = root.querySelector(sels[i]);
            var txt = el ? (el.innerText || el.textContent || '').trim() : '';
            if (txt) return txt.split('\n')[0].trim();
          }
          // Respaldo: buscar texto corto en la zona superior del visor.
          var spans = root.querySelectorAll('span, div, a, h3');
          for (var j = 0; j < spans.length && j < 40; j++) {
            var sp = spans[j];
            if (sp.children && sp.children.length > 1) continue;
            var r = sp.getBoundingClientRect();
            if (r.top < 0 || r.top > vh * 0.25 || r.width < 20 || r.height < 10) continue;
            var t = (sp.innerText || sp.textContent || '').trim();
            if (t.length >= 2 && t.length <= 40 && !/^\d+\s*[smhd]\s*(ago)?$/i.test(t)) return t;
          }
          return 'Telegram';
        }

        function checkProtected(root){
          var cls = String(root.className || '').toLowerCase();
          if (cls.indexOf('no-forwards') !== -1 || cls.indexOf('cant-save') !== -1 || cls.indexOf('noforwards') !== -1) return true;
          return !!root.querySelector('.no-forwards, .cant-save, [data-noforwards="true"], [class*="no-forwards"], [class*="cant-save"]');
        }

        function skipImg(img){
          var cls = String(img.className || '').toLowerCase();
          if (cls.indexOf('avatar') !== -1 || cls.indexOf('emoji') !== -1 || cls.indexOf('sticker') !== -1) return true;
          if (img.closest && img.closest('.avatar, [class*="Avatar"], .chatlist, .stories-list-header')) return true;
          return false;
        }

        var bestVid = null, bestVidArea = 0, bestVidRoot = null;
        var bestImg = null, bestImgArea = 0, bestImgRoot = null;
        var bestCanvas = null, bestCanvasArea = 0, bestCanvasRoot = null;

        for (var ri = 0; ri < roots.length; ri++) {
          var root = roots[ri];

          var vids = root.querySelectorAll('video');
          for (var vi = 0; vi < vids.length; vi++) {
            var v = vids[vi];
            if (!visibleMedia(v)) continue;
            var vsrc = v.currentSrc || v.src || (v.querySelector('source') && v.querySelector('source').src) || '';
            if (!vsrc) continue;
            var vr = v.getBoundingClientRect();
            var va = vr.width * vr.height;
            if (va > bestVidArea) { bestVidArea = va; bestVid = vsrc; bestVidRoot = root; }
          }

          var imgs = root.querySelectorAll('img');
          for (var ii = 0; ii < imgs.length; ii++) {
            var im = imgs[ii];
            if (!visibleMedia(im) || skipImg(im)) continue;
            var isrc = im.currentSrc || im.src || '';
            if (!isrc) continue;
            var ir = im.getBoundingClientRect();
            var ia = ir.width * ir.height;
            if (ia > bestImgArea) { bestImgArea = ia; bestImg = isrc; bestImgRoot = root; }
          }

          var canvases = root.querySelectorAll('canvas');
          for (var ci = 0; ci < canvases.length; ci++) {
            var cv = canvases[ci];
            if (!visibleMedia(cv)) continue;
            if (cv.width < 160 || cv.height < 180) continue;
            var cr = cv.getBoundingClientRect();
            var ca = cr.width * cr.height;
            if (ca > bestCanvasArea) { bestCanvasArea = ca; bestCanvas = cv; bestCanvasRoot = root; }
          }
        }

        if (bestVid) {
          ValeforTg.onDetect(JSON.stringify({
            key: bestVid,
            src: bestVid,
            owner: findOwner(bestVidRoot),
            isVideo: true,
            protected: checkProtected(bestVidRoot)
          }));
          return;
        }

        if (bestImg) {
          ValeforTg.onDetect(JSON.stringify({
            key: bestImg,
            src: bestImg,
            owner: findOwner(bestImgRoot),
            isVideo: false,
            protected: checkProtected(bestImgRoot)
          }));
          return;
        }

        if (bestCanvas) {
          var ckey = 'canvas:' + bestCanvas.width + 'x' + bestCanvas.height + ':' + findOwner(bestCanvasRoot);
          ValeforTg.onDetect(JSON.stringify({
            key: ckey,
            src: 'canvas:',
            owner: findOwner(bestCanvasRoot),
            isVideo: false,
            protected: checkProtected(bestCanvasRoot)
          }));
          return;
        }

        ValeforTg.onDetect('{}');
      } catch(e) {
        ValeforTg.onDetect('{}');
      }
    })();
""".trimIndent()

/** Cierra el visor de historias en Telegram Web al pulsar Atrás. */
private fun closeStoryJs(): String = """
    (function(){
      try {
        var btn = document.querySelector(
          '#stories-viewer .btn-icon.close, #StoryViewer button[aria-label="Close"], ' +
          '.stories-viewer .close, .story-viewer .close, .media-viewer-buttons .tgico-close, ' +
          '[class*="StoryViewer"] button[title="Close"], button[aria-label="Close"]'
        );
        if (btn) { btn.click(); return; }
        document.dispatchEvent(new KeyboardEvent('keydown', {key: 'Escape', keyCode: 27, bubbles: true}));
      } catch(e){}
    })();
""".trimIndent()

/**
 * Lee el medio abierto (`blob:`, `data:`, `canvas:` o `/k/stream/...` del Service Worker de Telegram Web),
 * manejando respuestas 200 completas, 206 Partial Content por rangos y respaldo por `<canvas>`, y lo envía
 * a Kotlin en bloques de 512 KB en base64.
 */
private fun captureStoryJs(txId: String, src: String, isVideo: Boolean): String {
    val qId = JSONObject.quote(txId)
    val qSrc = JSONObject.quote(src)
    return """
        (async function(){
          var txId = $qId;
          var src = $qSrc;
          var isVideo = $isVideo;
          function toB64(u8){
            var s = '';
            var step = 0x8000;
            for (var i = 0; i < u8.length; i += step) {
              s += String.fromCharCode.apply(null, u8.subarray(i, i + step));
            }
            return btoa(s);
          }
          function sendBytes(u8, doneBefore, total){
            var chunk = 512 * 1024;
            for (var off = 0; off < u8.length; off += chunk) {
              var slice = u8.subarray(off, Math.min(off + chunk, u8.length));
              var pct = total > 0 ? (doneBefore + off + slice.length) / total : 0.5;
              ValeforTg.onChunk(txId, toB64(slice), pct);
            }
          }
          try {
            if (src === 'canvas:') {
              var bestC = null, bestA = 0;
              var allC = document.querySelectorAll('canvas');
              for (var i = 0; i < allC.length; i++) {
                var r = allC[i].getBoundingClientRect();
                var a = r.width * r.height;
                if (r.width >= 160 && r.height >= 180 && a > bestA) { bestA = a; bestC = allC[i]; }
              }
              if (!bestC) throw new Error('No se encontró el lienzo de la historia');
              var durl = bestC.toDataURL('image/jpeg', 0.95);
              ValeforTg.onChunk(txId, durl.split(',')[1], 1.0);
              ValeforTg.onDone(txId, 'image/jpeg');
              return;
            }
            if (src.indexOf('data:') === 0) {
              var comma = src.indexOf(',');
              var hdr = src.substring(5, comma);
              var dmime = hdr.split(';')[0] || (isVideo ? 'video/mp4' : 'image/jpeg');
              ValeforTg.onChunk(txId, src.substring(comma + 1), 1.0);
              ValeforTg.onDone(txId, dmime);
              return;
            }
            var res = await fetch(src, {credentials: 'include'});
            if (!res.ok) throw new Error('HTTP ' + res.status);
            var mime = res.headers.get('content-type') || (isVideo ? 'video/mp4' : 'image/jpeg');
            var cr = res.headers.get('content-range');
            if (res.status === 206 && cr) {
              var m = cr.match(/bytes\s+(\d+)-(\d+)\/(\d+)/i);
              var total = m ? parseInt(m[3], 10) : 0;
              var buf0 = new Uint8Array(await res.arrayBuffer());
              sendBytes(buf0, 0, total || buf0.length);
              var offset = m ? (parseInt(m[2], 10) + 1) : buf0.length;
              while (total > 0 && offset < total) {
                var r2 = await fetch(src, {credentials: 'include', headers: {'Range': 'bytes=' + offset + '-'}});
                if (!r2.ok) throw new Error('HTTP ' + r2.status);
                var b2 = new Uint8Array(await r2.arrayBuffer());
                if (!b2.length) break;
                sendBytes(b2, offset, total);
                var cr2 = r2.headers.get('content-range');
                var m2 = cr2 && cr2.match(/bytes\s+(\d+)-(\d+)\/(\d+)/i);
                offset = m2 ? (parseInt(m2[2], 10) + 1) : (offset + b2.length);
              }
              ValeforTg.onDone(txId, mime);
              return;
            }
            var buf = new Uint8Array(await res.arrayBuffer());
            if (!buf.length) throw new Error('Archivo vacío');
            sendBytes(buf, 0, buf.length);
            ValeforTg.onDone(txId, mime);
          } catch(e) {
            // Respaldo para fotos pintadas en <img> cuando fetch() no esté disponible.
            if (!isVideo) {
              try {
                var img = Array.prototype.slice.call(document.querySelectorAll('img')).find(function(x){ return (x.currentSrc || x.src) === src; });
                if (img && img.naturalWidth > 0) {
                  var c = document.createElement('canvas');
                  c.width = img.naturalWidth;
                  c.height = img.naturalHeight;
                  c.getContext('2d').drawImage(img, 0, 0);
                  var dataUrl = c.toDataURL('image/jpeg', 0.95);
                  ValeforTg.onChunk(txId, dataUrl.split(',')[1], 1.0);
                  ValeforTg.onDone(txId, 'image/jpeg');
                  return;
                }
              } catch(e2){}
            }
            ValeforTg.onError(txId, 'No se pudo capturar la historia: ' + String(e && e.message || e));
          }
        })();
    """.trimIndent()
}
