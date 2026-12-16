package io.valefor.ui.telegram

import android.annotation.SuppressLint
import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.valefor.data.TgRules
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VfIcons
import io.valefor.ui.theme.Vf
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.UUID

/**
 * Visor integrado de Telegram Web (`web.telegram.org/k/`): inicia sesión con tu cuenta propia
 * y, al abrir cualquier historia (foto o vídeo), ofrece el botón «Guardar en el botín».
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun TelegramScreen(vm: TelegramViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var progress by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // Detecta automáticamente si hay una historia abierta en Telegram Web (cada segundo, coste mínimo).
    LaunchedEffect(webView) {
        while (true) {
            webView?.evaluateJavascript(detectStoryJs(), null)
            delay(1000)
        }
    }

    // Si hay una historia abierta o historial interno, Atrás la cierra antes de salir de la pantalla.
    BackHandler {
        val wv = webView
        if (state.detected != null && wv != null) {
            wv.evaluateJavascript(closeStoryJs(), null)
        } else if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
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

    if (confirmLogout) {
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

    Scaffold(
        containerColor = Vf.Obsidian,
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Vf.Obsidian)
                    .statusBarsPadding()
                    .height(60.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(VfIcons.Back, contentDescription = "Volver", tint = Vf.Text, modifier = Modifier.size(22.dp))
                }
                Text("Estados de Telegram", style = MaterialTheme.typography.titleLarge, color = Vf.Text, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    problem = null
                    webView?.reload()
                }) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { confirmLogout = true }) {
                    Icon(VfIcons.Trash, contentDescription = "Cerrar sesión de Telegram", tint = Vf.TextDim, modifier = Modifier.size(19.dp))
                }
            }
        },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(12.dp), containerColor = Vf.Cave, contentColor = Vf.Text, actionColor = Vf.Jade)
            }
        },
        bottomBar = {
            StoryActionBar(
                state = state,
                onSave = { story ->
                    val wv = webView ?: return@StoryActionBar
                    val txId = UUID.randomUUID().toString()
                    if (vm.startTransfer(txId, story)) {
                        wv.evaluateJavascript(captureStoryJs(txId, story.src, story.isVideo), null)
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding(),
        ) {
            if (problem != null) {
                Row(
                    Modifier.fillMaxWidth().background(Vf.Lair).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(Vf.Danger)
                    Spacer(Modifier.width(10.dp))
                    Text(problem.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Vf.Danger)
                }
            }
            if (progress in 1..99) {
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
                onRelease = {
                    webView = null
                    it.stopLoading()
                    it.destroy()
                },
            )
        }
    }
}

@Composable
private fun StoryActionBar(state: TelegramUiState, onSave: (DetectedTgStory) -> Unit) {
    val story = state.detected
    Column(
        Modifier
            .fillMaxWidth()
            .background(Vf.Lair)
            .border(1.dp, if (story != null && !story.isProtected) Vf.Jade.copy(alpha = 0.4f) else Vf.Border)
            .navigationBarsPadding()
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
 */
private fun detectStoryJs(): String = """
    (function(){
      try {
        function visible(el){
          if (!el) return false;
          var r = el.getBoundingClientRect();
          if (r.width < 160 || r.height < 180) return false;
          var st = getComputedStyle(el);
          return st.display !== 'none' && st.visibility !== 'hidden' && parseFloat(st.opacity || '1') > 0.05;
        }
        var root = document.querySelector('#stories-viewer, .stories-viewer, .story-viewer, .stories-container, [class*="StoryViewer"], .media-viewer-whole');
        if (!root || !visible(root)) {
          ValeforTg.onDetect('{}');
          return;
        }
        var isProtected = !!(
          root.classList.contains('no-forwards') ||
          root.classList.contains('cant-save') ||
          root.querySelector('.no-forwards, .cant-save, [data-noforwards="true"]')
        );
        var titleEl = root.querySelector('.peer-title, .story-header .title, .user-title, [class*="peer-title"], header .title, .media-viewer-name');
        var owner = titleEl ? (titleEl.innerText || titleEl.textContent || '').trim() : 'Telegram';

        // 1) Vídeo visible más grande dentro del visor de historias.
        var vids = Array.prototype.slice.call(root.querySelectorAll('video')).filter(visible);
        var bestVid = null, bestVidArea = 0;
        for (var i = 0; i < vids.length; i++) {
          var v = vids[i];
          var src = v.currentSrc || v.src || (v.querySelector('source') && v.querySelector('source').src) || '';
          if (!src) continue;
          var r = v.getBoundingClientRect();
          var area = r.width * r.height;
          if (area > bestVidArea) { bestVidArea = area; bestVid = {src: src, el: v}; }
        }
        if (bestVid) {
          ValeforTg.onDetect(JSON.stringify({
            key: bestVid.src,
            src: bestVid.src,
            owner: owner,
            isVideo: true,
            protected: isProtected
          }));
          return;
        }

        // 2) Foto visible más grande dentro del visor (excluyendo avatares y miniaturas pequeñas).
        var imgs = Array.prototype.slice.call(root.querySelectorAll('img')).filter(function(img){
          if (!visible(img)) return false;
          var cls = String(img.className || '');
          if (cls.indexOf('avatar') !== -1 || cls.indexOf('emoji') !== -1) return false;
          if (img.closest && img.closest('.avatar, .story-header, .stories-list, .chatlist')) return false;
          return !!(img.currentSrc || img.src);
        });
        var bestImg = null, bestImgArea = 0;
        for (var j = 0; j < imgs.length; j++) {
          var im = imgs[j];
          var ir = im.getBoundingClientRect();
          var ia = ir.width * ir.height;
          if (ia > bestImgArea) { bestImgArea = ia; bestImg = im; }
        }
        if (bestImg) {
          var isrc = bestImg.currentSrc || bestImg.src;
          ValeforTg.onDetect(JSON.stringify({
            key: isrc,
            src: isrc,
            owner: owner,
            isVideo: false,
            protected: isProtected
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
        var btn = document.querySelector('#stories-viewer .btn-icon.close, .stories-viewer .close, .story-viewer .close, .media-viewer-buttons .tgico-close, button[aria-label="Close"]');
        if (btn) { btn.click(); return; }
        document.dispatchEvent(new KeyboardEvent('keydown', {key: 'Escape', keyCode: 27, bubbles: true}));
      } catch(e){}
    })();
""".trimIndent()

/**
 * Lee el medio abierto (`blob:` o `/k/stream/...` del Service Worker de Telegram Web), manejando
 * tanto respuestas 200 completas como 206 Partial Content por rangos, y lo envía a Kotlin en bloques
 * de 512 KB en base64.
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
