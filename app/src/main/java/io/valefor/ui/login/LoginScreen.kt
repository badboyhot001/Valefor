package io.valefor.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.valefor.data.InstagramClient
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.VfTopBar
import io.valefor.ui.theme.Vf
import kotlinx.coroutines.delay

private const val LOGIN_URL = "${InstagramClient.BASE}/accounts/login/"

/**
 * Login en la web oficial de Instagram dentro de un WebView. Valefor no ve ni guarda tu contraseña:
 * solo espera a que aparezca la cookie de sesión.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    userAgent: String,
    isLoggedIn: () -> Boolean,
    onLoggedIn: () -> Unit,
    onBack: () -> Unit,
    title: String = "Vincular cuenta",
    site: String = "Instagram",
    startUrl: String = LOGIN_URL,
) {
    var progress by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var problem by remember { mutableStateOf<String?>(null) }
    var pageStarted by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val currentOnLoggedIn by rememberUpdatedState(onLoggedIn)

    fun finishIfReady() {
        if (!done && isLoggedIn()) {
            done = true
            CookieManager.getInstance().flush()
            currentOnLoggedIn()
        }
    }

    // Instagram es una web de una sola página: tras entrar no siempre recarga, así que también vigilamos la cookie.
    LaunchedEffect(Unit) {
        while (!done) {
            finishIfReady()
            delay(800)
        }
    }

    // Si en 15 s no ha empezado a cargar nada, decirlo en pantalla en vez de dejarla en blanco.
    LaunchedEffect(Unit) {
        delay(15_000)
        if (!pageStarted && problem == null) problem = "La página no empieza a cargar. Revisa la conexión y toca Recargar."
    }

    Scaffold(
        containerColor = Vf.Obsidian,
        topBar = { VfTopBar(title, onBack) },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().background(Vf.Lair).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(if (problem != null) Vf.Danger else Vf.Jade)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        problem ?: "Web oficial de $site. La sesión se guarda solo en este móvil; Valefor no ve tu contraseña.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (problem != null) Vf.Danger else Vf.TextDim,
                    )
                    Text(
                        currentUrl.substringAfter("://"),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = Vf.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = {
                    problem = null
                    webView?.loadUrl(startUrl)
                }) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
                }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = Vf.Jade,
                    trackColor = Vf.Cave,
                )
            } else {
                Spacer(Modifier.height(2.dp))
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        val web = this
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.userAgentString = userAgent
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                pageStarted = true
                                url?.let { currentUrl = it }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                url?.let { currentUrl = it }
                                finishIfReady()
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                url?.let { currentUrl = it }
                                finishIfReady()
                            }

                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                if (request?.isForMainFrame == true) {
                                    problem = "No se pudo abrir $site: ${error?.description ?: "error de red"}. Toca Recargar."
                                }
                            }

                            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                                if (request?.isForMainFrame == true) {
                                    problem = "$site respondió con error ${response?.statusCode}. Toca Recargar."
                                }
                            }
                        }
                        webView = web
                        loadUrl(startUrl)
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
