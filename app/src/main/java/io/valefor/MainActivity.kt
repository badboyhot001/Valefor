package io.valefor

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.valeforBackdrop
import io.valefor.ui.theme.Vf
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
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
import androidx.compose.runtime.LaunchedEffect
import io.valefor.ui.browse.BrowseScreen
import io.valefor.ui.browse.BrowseViewModel
import io.valefor.ui.home.HomeScreen
import io.valefor.ui.home.HomeViewModel
import io.valefor.ui.login.LoginScreen
import io.valefor.ui.settings.SettingsScreen
import io.valefor.data.FacebookSession
import io.valefor.data.XSession
import io.valefor.ui.status.StatusViewModel
import io.valefor.ui.telegram.TelegramViewModel
import io.valefor.ui.theme.ValeforTheme

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels { HomeViewModel.Factory }
    private val browse: BrowseViewModel by viewModels { BrowseViewModel.Factory }
    private val statuses: StatusViewModel by viewModels { StatusViewModel.Factory }
    private val telegram: TelegramViewModel by viewModels { TelegramViewModel.Factory }
    private val container get() = (application as ValeforApp).container

    /** Bloqueo con huella: la app queda tapada hasta desbloquear. */
    private var locked by mutableStateOf(false)
    private var prompting = false
    private var backgroundAt = 0L

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        locked = container.prefs.appLock
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            ValeforTheme {
                if (locked) LockScreen(onUnlock = ::promptUnlock) else ValeforRoot(vm, browse, statuses, telegram)
            }
        }
        // La primera vez que se descarga algo, pedir permiso para enseñar el progreso en notificaciones (Android 13+).
        lifecycleScope.launch {
            container.downloadCenter.progress.filterNotNull().collect { askNotificationsOnce() }
        }
    }

    override fun onStart() {
        super.onStart()
        container.uiVisible = true
        val away = backgroundAt != 0L && System.currentTimeMillis() - backgroundAt > LOCK_AFTER_MS
        if (container.prefs.appLock && away) locked = true
        if (!container.prefs.appLock) locked = false
    }

    override fun onResume() {
        super.onResume()
        // Con bloqueo, que la vista previa de "recientes" no enseñe el contenido.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!container.prefs.appLock)
        if (locked) promptUnlock()
    }

    override fun onStop() {
        super.onStop()
        container.uiVisible = false
        backgroundAt = System.currentTimeMillis()
    }

    private fun promptUnlock() {
        if (prompting || !locked) return
        prompting = true
        val builder = BiometricPrompt.Builder(this)
            .setTitle("Abrir Valefor")
            .setSubtitle("Usa tu huella o el bloqueo del móvil")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        runCatching {
            builder.build().authenticate(
                CancellationSignal(),
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        prompting = false
                        locked = false
                        backgroundAt = 0
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        prompting = false
                    }
                },
            )
        }.onFailure { prompting = false }
    }

    private fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || container.prefs.notificationsAsked) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        container.prefs.notificationsAsked = true
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private companion object {
        /** Tras este tiempo fuera de la app, vuelve a pedir la huella. */
        const val LOCK_AFTER_MS = 30_000L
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

private enum class Screen { Home, Login, Settings, Browse, Facebook, X }

@Composable
private fun ValeforRoot(vm: HomeViewModel, browse: BrowseViewModel, statuses: StatusViewModel, telegram: TelegramViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    var fbReturn by rememberSaveable { mutableStateOf(Screen.Home) }
    var xReturn by rememberSaveable { mutableStateOf(Screen.Home) }
    BackHandler(enabled = screen != Screen.Home) {
        when (screen) {
            Screen.Login -> {
                vm.onLoginClosed()
                screen = Screen.Home
            }
            Screen.Facebook -> {
                vm.onFacebookLoginClosed()
                screen = fbReturn
            }
            Screen.X -> {
                vm.onXLoginClosed()
                screen = xReturn
            }
            else -> screen = Screen.Home
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    // @usuario, enlaces de perfil, creadores del botín y favoritos abren el perfil.
    LaunchedEffect(Unit) {
        vm.profileRequests.collect {
            browse.openProfile(it)
            screen = Screen.Browse
        }
    }
    // Al compartir un enlace desde otra app, volver a las pestañas si estábamos en Ajustes o un perfil.
    LaunchedEffect(Unit) {
        vm.homeRequests.collect {
            screen = Screen.Home
        }
    }
    // Instalador del sistema para actualizaciones internas (o permiso de orígenes desconocidos la primera vez).
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.intents.collect { intent ->
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "No se pudo abrir el instalador en este móvil.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Sin animación de fundido: en algunos móviles (MIUI/HyperOS) un WebView dentro de una capa
    // con transparencia no llega a pintarse y el login se queda en blanco.
    when (screen) {
        Screen.Home -> HomeScreen(
            vm = vm,
            statuses = statuses,
            telegram = telegram,
            onLogin = { screen = Screen.Login },
            onFacebookLogin = {
                fbReturn = Screen.Home
                screen = Screen.Facebook
            },
            onXLogin = {
                xReturn = Screen.Home
                screen = Screen.X
            },
            onSettings = { screen = Screen.Settings },
            onSaved = {
                browse.openSaved()
                screen = Screen.Browse
            },
        )
        Screen.Browse -> BrowseScreen(
            browse,
            hasStories = vm::hasStories,
            onStories = {
                vm.openStoriesOf(it)
                screen = Screen.Home
            },
            onOpenPost = {
                vm.showPost(it)
                screen = Screen.Home
            },
            onBack = { screen = Screen.Home },
        )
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
        Screen.Settings -> SettingsScreen(
            vm = vm,
            onBack = { screen = Screen.Home },
        )
        Screen.Facebook -> LoginScreen(
            userAgent = vm.userAgent,
            isLoggedIn = vm::isFacebookLoggedIn,
            onLoggedIn = {
                vm.onFacebookLoggedIn()
                screen = fbReturn
            },
            onBack = {
                vm.onFacebookLoginClosed()
                screen = fbReturn
            },
            title = "Facebook",
            site = "Facebook",
            startUrl = if (FacebookSession.isLoggedIn()) FacebookSession.BASE else FacebookSession.LOGIN_URL,
        )
        Screen.X -> LoginScreen(
            userAgent = vm.userAgent,
            isLoggedIn = vm::isXLoggedIn,
            onLoggedIn = {
                vm.onXLoggedIn()
                screen = xReturn
            },
            onBack = {
                vm.onXLoginClosed()
                screen = xReturn
            },
            title = "X (Twitter)",
            site = "X",
            startUrl = if (XSession.isLoggedIn()) XSession.BASE else XSession.LOGIN_URL,
        )
    }
}

/** Pantalla de bloqueo: solo el sigilo y el botón para desbloquear. */
@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .valeforBackdrop()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SigilMark(96.dp, glow = true)
        Spacer(Modifier.height(20.dp))
        Text("VALEFOR", style = MaterialTheme.typography.displaySmall, color = Vf.Text)
        Spacer(Modifier.height(8.dp))
        Text(
            "Sellado. Usa tu huella o el bloqueo del móvil para abrirlo.",
            style = MaterialTheme.typography.bodyMedium,
            color = Vf.TextDim,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        PrimaryButton("Desbloquear", onClick = onUnlock, modifier = Modifier.fillMaxWidth())
    }
}
