package io.valefor.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import io.valefor.BuildConfig
import io.valefor.ui.components.AccountRow
import io.valefor.ui.components.FbAccountRow
import io.valefor.ui.components.XAccountRow
import io.valefor.data.Account
import io.valefor.data.FbAccount
import io.valefor.data.XAccount
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import io.valefor.data.DiagLog
import io.valefor.ui.components.Avatar
import io.valefor.ui.components.GhostButton
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SectionTitle
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VfCard
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.VfTopBar
import io.valefor.ui.components.valeforBackdrop
import io.valefor.ui.home.HomeViewModel
import io.valefor.ui.theme.Vf

@Composable
fun SettingsScreen(vm: HomeViewModel, onBack: () -> Unit, onLogin: () -> Unit, onFacebook: () -> Unit = {}, onX: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val activeId by vm.activeAccount.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<Account?>(null) }
    val fbAccounts by vm.fbAccounts.collectAsStateWithLifecycle()
    val activeFbId by vm.activeFbAccount.collectAsStateWithLifecycle()
    val fbLoggedIn by vm.facebookLoggedIn.collectAsStateWithLifecycle()
    var removingFb by remember { mutableStateOf<FbAccount?>(null) }
    val xAccounts by vm.xAccounts.collectAsStateWithLifecycle()
    val activeXId by vm.activeXAccount.collectAsStateWithLifecycle()
    val xLoggedIn by vm.xLoggedIn.collectAsStateWithLifecycle()
    var removingX by remember { mutableStateOf<XAccount?>(null) }
    var delay by remember { mutableFloatStateOf(vm.prefs.minDelaySec.toFloat()) }
    var clip by remember { mutableStateOf(vm.prefs.clipboardDetect) }
    var historyLimit by remember { mutableIntStateOf(vm.prefs.historyLimit) }
    val diag by DiagLog.entries.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        modifier = Modifier.fillMaxSize().valeforBackdrop(),
        containerColor = Color.Transparent,
        topBar = { VfTopBar("Ajustes", onBack) },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(12.dp), containerColor = Vf.Cave, contentColor = Vf.Text, actionColor = Vf.Jade)
            }
        },
    ) { pad ->
        removing?.let { a ->
            AlertDialog(
                onDismissRequest = { removing = null },
                containerColor = Vf.Lair,
                title = { Text("¿Quitar ${a.label}?", color = Vf.Text) },
                text = {
                    Text(
                        "Se borra su sesión de este móvil. Para volver a usarla tendrás que entrar otra vez. Tu cuenta de Instagram no se toca.",
                        color = Vf.TextDim,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.removeAccount(a.id)
                        removing = null
                    }) { Text("Quitar", color = Vf.Danger) }
                },
                dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar", color = Vf.Text) } },
            )
        }
        removingFb?.let { a ->
            AlertDialog(
                onDismissRequest = { removingFb = null },
                containerColor = Vf.Lair,
                title = { Text("¿Quitar ${a.label}?", color = Vf.Text) },
                text = {
                    Text(
                        "Se borra su sesión de Facebook de este móvil. Para volver a usarla tendrás que entrar otra vez. Tus cuentas de Instagram no se tocan.",
                        color = Vf.TextDim,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.removeFbAccount(a.id)
                        removingFb = null
                    }) { Text("Quitar", color = Vf.Danger) }
                },
                dismissButton = { TextButton(onClick = { removingFb = null }) { Text("Cancelar", color = Vf.Text) } },
            )
        }
        removingX?.let { a ->
            AlertDialog(
                onDismissRequest = { removingX = null },
                containerColor = Vf.Lair,
                title = { Text("¿Quitar ${a.label}?", color = Vf.Text) },
                text = {
                    Text(
                        "Se borra su sesión de X de este móvil. Para volver a usarla tendrás que entrar otra vez. Tus demás cuentas no se tocan.",
                        color = Vf.TextDim,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        vm.removeXAccount(a.id)
                        removingX = null
                    }) { Text("Quitar", color = Vf.Danger) }
                },
                dismissButton = { TextButton(onClick = { removingX = null }) { Text("Cancelar", color = Vf.Text) } },
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VfCard {
                SectionTitle("Cuentas")
                if (accounts.isEmpty()) {
                    Text("Sin cuenta vinculada.", style = MaterialTheme.typography.bodyMedium, color = Vf.TextDim)
                    PrimaryButton("Vincular cuenta", onClick = onLogin, modifier = Modifier.fillMaxWidth())
                } else {
                    accounts.forEach { a ->
                        val active = loggedIn && a.id == activeId
                        AccountRow(
                            a,
                            active = active,
                            onClick = if (active) null else ({ vm.switchAccount(a.id) }),
                            trailing = {
                                IconButton(onClick = { removing = a }) {
                                    Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                                }
                            },
                        )
                    }
                    GhostButton("Añadir cuenta", onClick = { vm.addAccount(onLogin) }, icon = VfIcons.Plus, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Toca una cuenta para usarla. Cada sesión se guarda cifrada y solo en este móvil. Quitar una cuenta borra su sesión de aquí; el botín descargado no se toca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Vf.TextMuted,
                    )
                }
            }

            VfCard {
                SectionTitle("Facebook")
                if (fbAccounts.isEmpty()) {
                    Text("Sin cuenta de Facebook vinculada.", style = MaterialTheme.typography.bodyMedium, color = Vf.TextDim)
                    PrimaryButton("Entrar en Facebook", onClick = { vm.addFbAccount(onFacebook) }, modifier = Modifier.fillMaxWidth())
                } else {
                    fbAccounts.forEach { a ->
                        val active = fbLoggedIn && a.id == activeFbId
                        FbAccountRow(
                            a,
                            active = active,
                            onClick = if (active) null else ({ vm.switchFbAccount(a.id) }),
                            trailing = {
                                IconButton(onClick = { removingFb = a }) {
                                    Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                                }
                            },
                        )
                    }
                    GhostButton("Añadir cuenta", onClick = { vm.addFbAccount(onFacebook) }, icon = VfIcons.Plus, modifier = Modifier.fillMaxWidth())
                }
                Text(
                    "Web oficial de Facebook; cada sesión se guarda cifrada y solo en este móvil. Mejor con cuentas secundarias.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
            }

            VfCard {
                SectionTitle("X (Twitter)")
                if (xAccounts.isEmpty()) {
                    Text("Sin cuenta de X vinculada. Los posts públicos funcionan sin iniciar sesión.", style = MaterialTheme.typography.bodyMedium, color = Vf.TextDim)
                    PrimaryButton("Entrar en X", onClick = { vm.addXAccount(onX) }, modifier = Modifier.fillMaxWidth())
                } else {
                    xAccounts.forEach { a ->
                        val active = xLoggedIn && a.id == activeXId
                        XAccountRow(
                            a,
                            active = active,
                            onClick = if (active) null else ({ vm.switchXAccount(a.id) }),
                            trailing = {
                                IconButton(onClick = { removingX = a }) {
                                    Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                                }
                            },
                        )
                    }
                    GhostButton("Añadir cuenta", onClick = { vm.addXAccount(onX) }, icon = VfIcons.Plus, modifier = Modifier.fillMaxWidth())
                }
                Text(
                    "Opcional: solo hace falta para contenido sensible (+18) o cuentas privadas que sigues. Cada sesión se guarda cifrada solo en este móvil.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
            }

            VfCard {
                SectionTitle("Prudencia")
                Text(
                    "Pausa entre peticiones a Instagram: ${delay.toInt()} s o más",
                    style = MaterialTheme.typography.titleSmall,
                    color = Vf.Text,
                )
                Slider(
                    value = delay,
                    onValueChange = { delay = it },
                    onValueChangeFinished = { vm.setDelay(delay.toInt()) },
                    valueRange = 2f..10f,
                    steps = 7,
                    colors = SliderDefaults.colors(
                        thumbColor = Vf.Bronze,
                        activeTrackColor = Vf.Jade,
                        inactiveTrackColor = Vf.Cave,
                        activeTickColor = Vf.OnJade,
                        inactiveTickColor = Vf.Border,
                    ),
                )
                Text(
                    "Valefor añade una pausa al azar encima de esta. Más pausa, menos riesgo de que Instagram limite tu cuenta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
            }

            VfCard {
                SectionTitle("Descargas")
                SettingSwitch(
                    "Modo rápido al compartir",
                    "Al compartir desde Instagram a Valefor, se descarga todo sin tocar nada más.",
                    initial = vm.prefs.quickShare,
                ) { vm.prefs.quickShare = it }
                SettingSwitch(
                    "Vídeo en máxima calidad",
                    "Si Instagram tiene una versión mejor (1080p), Valefor baja imagen y audio y los une. Gasta algo más de datos.",
                    initial = vm.prefs.maxQuality,
                ) { vm.prefs.maxQuality = it }
                SettingSwitch(
                    "Una carpeta por cuenta",
                    "Guarda en DCIM/Valefor/<cuenta> en vez de todo junto. En la galería sale un álbum por cuenta.",
                    initial = vm.prefs.perAccountFolder,
                ) { vm.prefs.perAccountFolder = it }
                Text(
                    "Las descargas siguen aunque salgas de Valefor; verás el progreso en las notificaciones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
            }

            VfCard {
                SectionTitle("Privacidad")
                SettingSwitch(
                    "Bloqueo con huella",
                    "Pide tu huella o el PIN del móvil para abrir Valefor. Útil ahora que guarda varias sesiones.",
                    initial = vm.prefs.appLock,
                    allow = { on ->
                        val secure = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
                        if (on && !secure) {
                            Toast.makeText(context, "Primero pon un bloqueo de pantalla (PIN, patrón o huella) en el móvil.", Toast.LENGTH_LONG).show()
                        }
                        !on || secure
                    },
                ) { vm.prefs.appLock = it }
            }

            VfCard {
                SectionTitle("Actualizaciones")
                SettingSwitch(
                    "Avisar de versiones nuevas",
                    "Una vez al día mira en GitHub si hay una versión nueva de Valefor. Solo consulta la lista pública de versiones.",
                    initial = vm.prefs.updateCheck,
                ) { vm.prefs.updateCheck = it }
                state.update?.let { rel ->
                    PrimaryButton(
                        "Descargar v${rel.version}",
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "No hay navegador para abrir el enlace", Toast.LENGTH_SHORT).show()
                            }
                        },
                        icon = VfIcons.Download,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                GhostButton(
                    if (state.checkingUpdates) "Buscando…" else "Buscar ahora",
                    onClick = { vm.checkUpdates(force = true) },
                    icon = VfIcons.Refresh,
                    enabled = !state.checkingUpdates,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            VfCard {
                SectionTitle("Portapapeles")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Detectar enlaces copiados", style = MaterialTheme.typography.titleSmall, color = Vf.Text)
                        Text(
                            "Al volver a Valefor te propone el enlace que copiaste en Instagram.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextMuted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = clip,
                        onCheckedChange = {
                            clip = it
                            vm.setClipboardDetect(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Vf.OnJade,
                            checkedTrackColor = Vf.Jade,
                            uncheckedThumbColor = Vf.TextDim,
                            uncheckedTrackColor = Vf.Cave,
                            uncheckedBorderColor = Vf.Border,
                        ),
                    )
                }
            }

            VfCard {
                SectionTitle("Botín")
                Text("Fotos y vídeos  →  DCIM/Valefor", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = Vf.TextDim)
                Text("En la galería aparece como el álbum «Valefor».", style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted)
                Text("Botín reciente recuerda", style = MaterialTheme.typography.titleSmall, color = Vf.Text, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HISTORY_LIMITS.forEach { n ->
                        LimitChip(
                            text = if (n == 0) "Nada" else "$n",
                            selected = n == historyLimit,
                            onClick = {
                                historyLimit = n
                                vm.setHistoryLimit(n)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    if (historyLimit == 0) "No se guarda la lista de descargas."
                    else "Las últimas $historyLimit descargas; las más antiguas salen de la lista solas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
                GhostButton("Vaciar historial", onClick = vm::clearHistory, icon = VfIcons.Trash, modifier = Modifier.fillMaxWidth())
                Text("Solo borra la lista. Los archivos se quedan en la galería.", style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted)
            }

            VfCard {
                SectionTitle("Diagnóstico")
                Text(
                    "Últimas respuestas de Instagram (sin cookies ni contraseñas). Si algo falla, copia esto y pásalo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
                if (diag.isEmpty()) {
                    Text("Aún no hay peticiones registradas.", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                } else {
                    diag.take(8).forEach { e ->
                        Text(
                            e.format(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (e.code in 200..299 && e.contentType.contains("json")) Vf.TextDim else Vf.Warning,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(
                        "Copiar",
                        onClick = {
                            clipboard.setText(AnnotatedString(diag.joinToString("\n\n") { it.format() }))
                        },
                        icon = VfIcons.Paste,
                        enabled = diag.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    )
                    GhostButton("Limpiar", onClick = { DiagLog.clear() }, icon = VfIcons.Trash, modifier = Modifier.weight(1f))
                }
            }

            VfCard {
                SectionTitle("Acerca de")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SigilMark(52.dp, glow = true)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("VALEFOR", style = MaterialTheme.typography.headlineSmall, color = Vf.Text)
                        Text("v${BuildConfig.VERSION_NAME} · uso personal", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                    }
                }
                Text(
                    "Duque de la Goetia que tienta a robar y sirve como buen familiar. Aquí solo se lleva lo que tu cuenta ya puede ver. Sin anuncios ni rastreo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                )
            }
        }
    }
}

private val HISTORY_LIMITS = listOf(0, 25, 50, 100, 200)

@Composable
private fun LimitChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) Vf.Jade.copy(alpha = 0.16f) else Vf.Cave)
            .border(1.dp, if (selected) Vf.Jade else Vf.Border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) Vf.Jade else Vf.TextDim)
    }
}

/** Interruptor con título y explicación. [allow] puede impedir el cambio (devuelve false). */
@Composable
private fun SettingSwitch(
    title: String,
    detail: String,
    initial: Boolean,
    allow: (Boolean) -> Boolean = { true },
    onChange: (Boolean) -> Unit,
) {
    var on by remember { mutableStateOf(initial) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Vf.Text)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = on,
            onCheckedChange = {
                if (allow(it)) {
                    on = it
                    onChange(it)
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Vf.OnJade,
                checkedTrackColor = Vf.Jade,
                uncheckedThumbColor = Vf.TextDim,
                uncheckedTrackColor = Vf.Cave,
                uncheckedBorderColor = Vf.Border,
            ),
        )
    }
}
