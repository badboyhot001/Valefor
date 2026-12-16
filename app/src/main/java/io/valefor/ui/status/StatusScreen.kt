@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.valefor.ui.status

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.valefor.data.HistoryEntry
import io.valefor.data.PlatformTab
import io.valefor.data.WaApp
import io.valefor.data.WaRules
import io.valefor.data.WaStatus
import io.valefor.ui.components.EmptyLoot
import io.valefor.ui.components.GhostButton
import io.valefor.ui.components.HistoryThumb
import io.valefor.ui.components.NoteBox
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SectionTitle
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.VfCard
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.entryKind
import io.valefor.ui.components.openHistoryEntry
import io.valefor.ui.theme.Vf

/** Pestaña de WhatsApp: cuadrícula de estados vistos + botín reciente de WhatsApp. */
@Composable
fun StatusTabContent(
    vm: StatusViewModel,
    history: List<HistoryEntry>,
    historyDisabled: Boolean,
    onSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        vm.onAccessResult(result.data?.data)
    }

    LaunchedEffect(Unit) { vm.messages.collect { onSnackbar(it) } }
    LaunchedEffect(Unit) { vm.open() }
    // Al volver de WhatsApp (por ejemplo, tras ver más estados), recargar sin perder lo marcado.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    BackHandler(enabled = state.selected.isNotEmpty()) { vm.selectAll(false) }

    Box(modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 8.dp,
                bottom = if (state.selected.isNotEmpty()) 88.dp else 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
                Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.apps.size > 1) AppTabs(state.apps, state.app, vm::select)
                    if (!state.hasAccess) {
                        AccessCard(state.app) {
                            try {
                                pickFolder.launch(vm.accessIntent())
                            } catch (e: ActivityNotFoundException) {
                                vm.onAccessResult(null)
                            }
                        }
                    }
                    state.error?.let { NoteBox(it, Vf.Danger) }
                    if (state.hasAccess && state.items.isNotEmpty()) SelectionRow(state, vm)
                }
            }
            when {
                !state.hasAccess -> Unit
                state.loading && state.items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(32.dp), color = Vf.Jade, strokeWidth = 3.dp)
                    }
                }
                state.items.isEmpty() && state.error == null -> item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Empty("No hay estados. Abre ${state.app.label}, mira los estados que quieras guardar y vuelve aquí.")
                }
                else -> items(state.items, key = { it.uri.toString() }) { item ->
                    StatusTile(
                        item = item,
                        selected = item.uri.toString() in state.selected,
                        saved = vm.isSaved(item),
                        onClick = { vm.toggle(item) },
                        onLongClick = { openStatus(context, item) },
                    )
                }
            }
            if (state.hasAccess && state.items.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "foot") {
                    Text(
                        "Toca para marcar · mantén pulsado para verlo\nSolo salen los estados que ya viste; WhatsApp los borra a las 24 h.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Vf.TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }, key = "wa-loot-title") {
                SectionTitle("Botín reciente", Modifier.padding(top = 12.dp, start = 4.dp))
            }
            if (history.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "wa-loot-empty") {
                    EmptyLoot(PlatformTab.WhatsApp, disabled = historyDisabled)
                }
            } else {
                items(history, key = { "wa-loot:${it.uri}" }) { entry ->
                    HistoryThumb(
                        entry,
                        topLabel = entryKind(entry),
                    ) { openHistoryEntry(context, entry) }
                }
            }
        }

        if (state.selected.isNotEmpty()) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Vf.Obsidian)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Vf.Border))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GhostButton("Cancelar", onClick = { vm.selectAll(false) }, icon = VfIcons.Close, modifier = Modifier.weight(1f))
                    PrimaryButton(
                        if (state.saving) "Guardando…" else "Guardar ${state.selected.size}",
                        onClick = vm::saveSelected,
                        enabled = !state.saving,
                        icon = VfIcons.Download,
                        modifier = Modifier.weight(1.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AppTabs(apps: List<WaApp>, current: WaApp, onSelect: (WaApp) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Vf.Cave)
            .border(1.dp, Vf.Border, RoundedCornerShape(12.dp))
            .padding(3.dp),
    ) {
        apps.forEach { app ->
            val on = app == current
            Text(
                app.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (on) Vf.OnJade else Vf.TextDim,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) Vf.Jade else Color.Transparent)
                    .clickable { onSelect(app) }
                    .padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun AccessCard(app: WaApp, onGrant: () -> Unit) {
    VfCard(accent = true) {
        SectionTitle("Acceso a los estados")
        Text(
            "${app.label} guarda en tu móvil los estados que ya viste. Para leerlos, Android pide que elijas esa " +
                "carpeta una vez. Se abrirá ya dentro de ella: solo toca «Usar esta carpeta» y luego «Permitir».",
            style = MaterialTheme.typography.bodySmall,
            color = Vf.TextDim,
        )
        Text(
            "Valefor solo la lee: no borra nada ni usa internet.",
            style = MaterialTheme.typography.bodySmall,
            color = Vf.TextMuted,
        )
        PrimaryButton("Dar acceso", onClick = onGrant, icon = VfIcons.Plus, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SelectionRow(state: StatusUiState, vm: StatusViewModel) {
    val savedCount = state.items.count(vm::isSaved)
    val pending = state.items.size - savedCount
    val all = state.selected.isNotEmpty() && state.selected.size >= pending
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${state.items.size} estados" + if (savedCount > 0) " · $savedCount ya guardados" else "",
            style = MaterialTheme.typography.labelMedium,
            color = Vf.TextDim,
            modifier = Modifier.weight(1f),
        )
        if (pending > 0) {
            Text(
                if (all) "Quitar selección" else "Marcar los que faltan",
                color = Vf.Jade,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { vm.selectAll(!all) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        IconButton(onClick = vm::refresh, modifier = Modifier.size(36.dp)) {
            Icon(VfIcons.Refresh, contentDescription = "Recargar", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun StatusTile(item: WaStatus, selected: Boolean, saved: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .aspectRatio(9f / 16f)
            .clip(shape)
            .background(Vf.Cave)
            .border(if (selected) 2.dp else 1.dp, if (selected) Vf.Jade else Vf.Border, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        AsyncImage(model = item.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())

        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) Vf.Jade else Color.Black.copy(alpha = 0.45f))
                .border(1.5.dp, if (selected) Vf.Jade else Color.White.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(VfIcons.Check, contentDescription = null, tint = Vf.OnJade, modifier = Modifier.size(13.dp))
        }

        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.isVideo) Icon(VfIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            Spacer(Modifier.weight(1f))
            Text(hoursAgo(item.modified), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }

        if (saved) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Vf.Jade.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VfIcons.Check, contentDescription = "Ya guardado", tint = Vf.OnJade, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Empty(text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SigilMark(56.dp, alpha = 0.28f)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted, textAlign = TextAlign.Center)
    }
}

/** Abre el estado con el visor del móvil (solo lectura). */
private fun openStatus(context: Context, item: WaStatus) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(item.uri, WaRules.mime(item.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun hoursAgo(ms: Long): String {
    if (ms <= 0) return ""
    val min = ((System.currentTimeMillis() - ms) / 60_000).coerceAtLeast(0)
    return if (min < 60) "$min min" else "${min / 60} h"
}
