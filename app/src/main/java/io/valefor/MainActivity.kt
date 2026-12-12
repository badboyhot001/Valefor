package io.valefor

import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.valefor.ui.home.HomeScreen
import io.valefor.ui.home.HomeViewModel
import io.valefor.ui.login.LoginScreen
import io.valefor.ui.settings.SettingsScreen
import io.valefor.ui.theme.ValeforTheme

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels { HomeViewModel.Factory }
    private val container get() = (application as ValeforApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (savedInstanceState == null) handleIntent(intent)
        setContent { ValeforTheme { ValeforRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        vm.onShared(text)
    }

    /** Android solo deja leer el portapapeles con la ventana enfocada. Se lee solo si el contenido es nuevo. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !container.prefs.clipboardDetect) return
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val desc = cm.primaryClipDescription ?: return
        if (desc.timestamp == container.prefs.lastClipStamp) return
        container.prefs.lastClipStamp = desc.timestamp
        val text = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull() ?: return
        vm.onClipboard(text)
    }
}

private enum class Screen { Home, Login, Settings }

@Composable
private fun ValeforRoot(vm: HomeViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    BackHandler(enabled = screen != Screen.Home) {
        if (screen == Screen.Login) vm.onLoginClosed()
        screen = Screen.Home
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    // Sin animación de fundido: en algunos móviles (MIUI/HyperOS) un WebView dentro de una capa
    // con transparencia no llega a pintarse y el login se queda en blanco.
    when (screen) {
        Screen.Home -> HomeScreen(vm, onLogin = { screen = Screen.Login }, onSettings = { screen = Screen.Settings })
        Screen.Login -> LoginScreen(
            userAgent = vm.userAgent,
            isLoggedIn = vm::isLoggedInNow,
            onLoggedIn = {
                vm.onLoggedIn()
                screen = Screen.Home
            },
            onBack = {
                vm.onLoginClosed()
                screen = Screen.Home
            },
        )
        Screen.Settings -> SettingsScreen(vm, onBack = { screen = Screen.Home }, onLogin = { screen = Screen.Login })
    }
}
