package io.valefor.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.valefor.data.HistoryEntry
import io.valefor.data.PlatformTab
import io.valefor.data.PostCopy
import io.valefor.ui.theme.Vf

@Composable
fun EmptyLoot(tab: PlatformTab, disabled: Boolean) {
    val hint = when (tab) {
        PlatformTab.Instagram -> "Aún no hay botín de Instagram.\nComparte un enlace o pégalo arriba."
        PlatformTab.Facebook -> "Aún no hay botín de Facebook.\nComparte un enlace o abre una historia arriba."
        PlatformTab.X -> "Aún no hay botín de X.\nComparte o pega un enlace de post arriba."
        PlatformTab.WhatsApp -> "Aún no hay botín de WhatsApp.\nMarca estados arriba y guárdalos."
        PlatformTab.Telegram -> "Aún no hay botín de Telegram.\nAbre una historia en Telegram Web y guárdala."
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SigilMark(56.dp, alpha = 0.28f)
        Spacer(Modifier.height(12.dp))
        Text(
            if (disabled) "La lista está desactivada en Ajustes › Botín.\nLo descargado sigue yendo a la galería." else hint,
            style = MaterialTheme.typography.bodySmall,
            color = Vf.TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** "ahora" o "3 h", igual que en las historias. */
@Composable
fun historyAge(time: Long): String = if (System.currentTimeMillis() - time < 60_000) {
    "ahora"
} else {
    DateUtils.getRelativeTimeSpanString(
        time,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

/** El botín en cuadrícula de 3 columnas, con una fila por item() para que la lista los reutilice al desplazarse. */
fun LazyListScope.historyGrid(keyPrefix: String, entries: List<HistoryEntry>, inGroup: Boolean, context: Context) {
    entries.chunked(3).forEachIndexed { i, row ->
        item(key = "$keyPrefix:row:$i") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { e ->
                    HistoryThumb(
                        e,
                        topLabel = if (inGroup) entryKind(e) else ownerLabel(e.owner, e.source),
                        modifier = Modifier.weight(1f),
                    ) { openHistoryEntry(context, e) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Una miniatura del botín: tipo (o creador) arriba, cuándo se bajó abajo. */
@Composable
fun HistoryThumb(e: HistoryEntry, topLabel: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .aspectRatio(0.82f)
            .clip(shape)
            .background(Vf.Cave)
            .border(1.dp, Vf.Border, shape)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(model = Uri.parse(e.uri), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (e.isVideo) {
            Icon(
                VfIcons.Play,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                    .padding(6.dp),
            )
        }
        Text(
            topLabel,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
        Text(
            historyAge(e.time),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** Dentro de un grupo el creador ya está arriba: se muestra qué es cada archivo. */
fun entryKind(e: HistoryEntry): String {
    val what = if (e.isVideo) "Vídeo" else "Foto"
    return when {
        "_estado_" in e.name -> "Estado · $what"
        "_historia_" in e.name -> "Historia · $what"
        "_destacada_" in e.name -> "Destacada · $what"
        else -> "Publicación · $what"
    }
}

/** Los @ de Instagram son siempre minúsculas, números, punto o guion bajo; WhatsApp y Facebook llevan mayúsculas/espacios. */
private val igOwnerRegex = Regex("^[a-z0-9_.]{1,30}$")
fun isInstagramOwner(owner: String) = igOwnerRegex.matches(owner)

fun isInstagramHistoryOwner(owner: String, entries: List<HistoryEntry>): Boolean {
    val src = entries.firstOrNull()?.source
    if (src == "Facebook" || src == "X" || src == "WhatsApp" || src == "Telegram") return false
    return isInstagramOwner(owner)
}

fun ownerLabel(owner: String, source: String? = null): String = when (source) {
    "Facebook", "WhatsApp", "Telegram" -> owner
    "X" -> "@$owner"
    else -> if (isInstagramOwner(owner)) "@$owner" else owner
}

/** Título del botín con el selector Recientes / Por creador. */
@Composable
fun LootHeader(grouped: Boolean, showToggle: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle("Botín reciente", Modifier.weight(1f))
        if (showToggle) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Vf.Cave)
                    .border(1.dp, Vf.Border, RoundedCornerShape(10.dp))
                    .padding(3.dp),
            ) {
                LootTab("Recientes", selected = !grouped) { onChange(false) }
                LootTab("Por creador", selected = grouped) { onChange(true) }
            }
        }
    }
}

@Composable
private fun LootTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) Vf.OnJade else Vf.TextDim,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Vf.Jade else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Un creador del botín: miniatura de lo último, cuántos archivos y cuándo. Al tocarlo se despliega. */
@Composable
fun CreatorRow(owner: String, entries: List<HistoryEntry>, open: Boolean, onProfile: (() -> Unit)?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val latest = entries.first()
    val videos = entries.count { it.isVideo }
    val photos = entries.size - videos
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val handle = PostCopy.creatorHandle(owner, latest.source)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (open) Vf.Cave else Vf.Lair)
            .border(1.dp, if (open) Vf.Jade.copy(alpha = 0.4f) else Vf.Border, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(Vf.Cave), contentAlignment = Alignment.Center) {
            AsyncImage(model = Uri.parse(latest.uri), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ownerLabel(owner, latest.source), style = MaterialTheme.typography.titleSmall, color = Vf.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    photos.takeIf { it > 0 }?.let { if (it == 1) "1 foto" else "$it fotos" },
                    videos.takeIf { it > 0 }?.let { if (it == 1) "1 vídeo" else "$it vídeos" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextDim,
            )
        }
        Text(
            if (open) "Ocultar" else "${entries.size}",
            style = MaterialTheme.typography.labelLarge,
            color = Vf.Jade,
            modifier = Modifier.padding(start = 8.dp),
        )
        if (handle != null) {
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(handle))
                    Toast.makeText(context, "$handle copiado", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(VfIcons.Copy, contentDescription = "Copiar $handle", tint = Vf.TextDim, modifier = Modifier.size(17.dp))
            }
        }
        if (onProfile != null) {
            IconButton(onClick = onProfile, modifier = Modifier.size(36.dp)) {
                Icon(VfIcons.User, contentDescription = "Ver perfil de @$owner", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
            }
        }
    }
}

fun openHistoryEntry(context: Context, e: HistoryEntry) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(e.uri), e.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No hay app para abrir este archivo", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "El archivo ya no está en la galería", Toast.LENGTH_SHORT).show()
    }
}
