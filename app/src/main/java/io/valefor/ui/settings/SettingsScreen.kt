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
import io.valefor.BuildConfig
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
fun SettingsScreen(vm: HomeViewModel, onBack: () -> Unit, onLogin: () -> Unit) {
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    var delay by remember { mutableFloatStateOf(vm.prefs.minDelaySec.toFloat()) }
    var clip by remember { mutableStateOf(vm.prefs.clipboardDetect) }
    val diag by DiagLog.entries.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    Scaffold(
        modifier = Modifier.fillMaxSize().valeforBackdrop(),
        containerColor = Color.Transparent,
        topBar = { VfTopBar("Ajustes", onBack) },
    ) { pad ->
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
                SectionTitle("Cuenta")
                if (loggedIn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(profile?.picUrl, 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(profile?.username?.let { "@$it" } ?: "Cuenta vinculada", style = MaterialTheme.typography.titleMedium, color = Vf.Text)
                            profile?.fullName?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Vf.TextDim) }
                        }
                        StatusDot(Vf.Success)
                    }
                    GhostButton("Cerrar sesión", onClick = vm::logout, icon = VfIcons.Logout, danger = true, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Borra las cookies de Instagram de este móvil. El botín descargado no se toca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Vf.TextMuted,
                    )
                } else {
                    Text("Sin cuenta vinculada.", style = MaterialTheme.typography.bodyMedium, color = Vf.TextDim)
                    PrimaryButton("Vincular cuenta", onClick = onLogin, modifier = Modifier.fillMaxWidth())
                }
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
                Text("Fotos  →  Pictures/Valefor", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = Vf.TextDim)
                Text("Vídeos →  Movies/Valefor", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = Vf.TextDim)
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
