package io.valefor.ui.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.valefor.BuildConfig
import io.valefor.data.Account
import io.valefor.data.HistoryEntry
import io.valefor.data.IgPost
import io.valefor.data.MediaItem
import io.valefor.data.PostKind
import io.valefor.data.Profile
import io.valefor.data.StoryReel
import io.valefor.ui.components.AccountRow
import io.valefor.ui.components.Avatar
import io.valefor.ui.components.GhostButton
import io.valefor.ui.components.NoteBox
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SectionTitle
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VersionBadge
import io.valefor.ui.components.VfCard
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.valeforBackdrop
import io.valefor.ui.theme.Vf

@Composable
fun HomeScreen(vm: HomeViewModel, onLogin: () -> Unit, onSettings: () -> Unit) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val activeId by vm.activeAccount.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // Al abrir algo nuevo, bajar hasta el resultado (sobre todo al tocar una historia de la bandeja).
    val postKey = state.post?.let { "${it.kind}:${it.shortcode}" }
    LaunchedEffect(postKey) {
        if (postKey == null) return@LaunchedEffect
        // Orden de la lista: cabecera, sesión, [historias], [portapapeles], invocar, resultado.
        val index = 2 + (if (loggedIn) 1 else 0) + (if (state.clipboardSuggestion != null) 1 else 0) + 1
        listState.animateScrollToItem(index)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().valeforBackdrop(),
        containerColor = Color.Transparent,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(12.dp), containerColor = Vf.Cave, contentColor = Vf.Text, actionColor = Vf.Jade)
            }
        },
    ) { pad ->
      Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = pad.calculateTopPadding() + 8.dp,
                bottom = pad.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") { Header(onSettings) }
            item(key = "session") {
                SessionCard(
                    loggedIn = loggedIn,
                    profile = profile,
                    accounts = accounts,
                    activeId = activeId,
                    onLogin = onLogin,
                    onAdd = { vm.addAccount(onLogin) },
                    onSwitch = vm::switchAccount,
                )
            }
            if (loggedIn) {
                item(key = "stories") { StoriesTray(state, onOpen = vm::openReel, onRefresh = { vm.loadTray(force = true) }) }
            }
            state.clipboardSuggestion?.let { url ->
                item(key = "clip") { ClipboardBanner(url, onAccept = vm::acceptSuggestion, onDismiss = vm::dismissSuggestion) }
            }
            item(key = "summon") { SummonCard(state, vm) }
            state.post?.let { post -> item(key = "post") { ResultCard(post, state, vm) } }
            item(key = "loot-title") { SectionTitle("Botín reciente", Modifier.padding(top = 8.dp, start = 4.dp)) }
            if (history.isEmpty()) {
                item(key = "loot-empty") { EmptyLoot() }
            } else {
                items(history, key = { it.uri }) { entry -> HistoryRow(entry) { openEntry(context, entry) } }
            }
        }
        // Banda oscura tras la barra de estado: lo que se desplaza no se mezcla con la hora y los iconos.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(Vf.Obsidian.copy(alpha = 0.94f)),
        )
      }
    }
}

@Composable
private fun Header(onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SigilMark(46.dp, glow = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("VALEFOR", style = MaterialTheme.typography.displaySmall, color = Vf.Text)
            Text("Familiar de descargas", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
        }
        VersionBadge("v${BuildConfig.VERSION_NAME}")
        IconButton(onClick = onSettings) {
            Icon(VfIcons.Gear, contentDescription = "Ajustes", tint = Vf.TextDim, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun SessionCard(
    loggedIn: Boolean,
    profile: Profile?,
    accounts: List<Account>,
    activeId: String?,
    onLogin: () -> Unit,
    onAdd: () -> Unit,
    onSwitch: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val others = accounts.filter { it.id != activeId }
    VfCard {
        if (loggedIn) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(profile?.picUrl, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        profile?.displayName ?: "Cuenta vinculada",
                        style = MaterialTheme.typography.titleMedium,
                        color = Vf.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(Vf.Success)
                        Spacer(Modifier.width(8.dp))
                        Text("Sesión activa · solo en este móvil", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                    }
                }
                Text(
                    when {
                        open -> "Cerrar"
                        others.isEmpty() -> "Cuentas"
                        else -> "Cambiar · ${accounts.size}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Vf.Jade,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (open) {
                others.forEach { a ->
                    AccountRow(a, active = false, onClick = {
                        open = false
                        onSwitch(a.id)
                    })
                }
                GhostButton(
                    "Añadir cuenta",
                    onClick = {
                        open = false
                        onAdd()
                    },
                    icon = VfIcons.Plus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(Vf.Warning)
                Spacer(Modifier.width(10.dp))
                Text("Sin cuenta activa", style = MaterialTheme.typography.titleMedium, color = Vf.Text)
            }
            if (accounts.isEmpty()) {
                Text(
                    "Instagram pide sesión para casi todo. Valefor solo ve lo que tu cuenta ya puede ver. Mejor una cuenta secundaria.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
            } else {
                Text("Elige una de tus cuentas vinculadas:", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                accounts.forEach { a -> AccountRow(a, active = false, onClick = { onSwitch(a.id) }) }
            }
            PrimaryButton(
                if (accounts.isEmpty()) "Vincular cuenta" else "Entrar con otra cuenta",
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ClipboardBanner(url: String, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Vf.Jade.copy(alpha = 0.08f))
            .border(1.dp, Vf.Jade.copy(alpha = 0.35f), shape)
            .clickable(onClick = onAccept)
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(VfIcons.Link, contentDescription = null, tint = Vf.Jade, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Enlace copiado · toca para invocar", style = MaterialTheme.typography.labelMedium, color = Vf.Jade)
            Text(
                url.substringAfter("://"),
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(VfIcons.Close, contentDescription = "Descartar", tint = Vf.TextDim, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SummonCard(state: HomeUiState, vm: HomeViewModel) {
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    VfCard {
        SectionTitle("Invocar contenido")
        OutlinedTextField(
            value = state.input,
            onValueChange = vm::onInput,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Enlace, o @usuario para sus historias", color = Vf.TextMuted) },
            leadingIcon = { Icon(VfIcons.Link, contentDescription = null, tint = Vf.TextDim, modifier = Modifier.size(20.dp)) },
            trailingIcon = if (state.input.isNotEmpty()) {
                {
                    IconButton(onClick = { vm.onInput("") }) {
                        Icon(VfIcons.Close, contentDescription = "Borrar", tint = Vf.TextDim, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(12.dp),
            textStyle = MaterialTheme.typography.bodyMedium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Vf.Jade,
                unfocusedBorderColor = Vf.Border,
                focusedContainerColor = Vf.Cave,
                unfocusedContainerColor = Vf.Cave,
                cursorColor = Vf.Jade,
                focusedTextColor = Vf.Text,
                unfocusedTextColor = Vf.Text,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                focus.clearFocus()
                vm.summon()
            }),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton(
                "Pegar",
                onClick = {
                    clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let {
                        focus.clearFocus()
                        vm.pasteAndSummon(it)
                    }
                },
                icon = VfIcons.Paste,
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                "Invocar",
                onClick = {
                    focus.clearFocus()
                    vm.summon()
                },
                icon = VfIcons.Summon,
                enabled = state.input.isNotBlank() && !state.downloading,
                loading = state.loading,
                modifier = Modifier.weight(1.5f),
            )
        }
        if (state.loading && state.loadingText != null) {
            Text(state.loadingText, style = MaterialTheme.typography.labelMedium, color = Vf.Jade)
        }
        state.error?.let { NoteBox(it, Vf.Danger) }
    }
}

private fun kindOf(post: IgPost) = when {
    post.kind == PostKind.Stories -> "Historias"
    post.kind == PostKind.Highlight -> "Destacada"
    post.items.size > 1 -> "Carrusel"
    post.items.first().isVideo -> "Reel"
    else -> "Foto"
}

/** "hace 3 h" para historias (segundos Unix). */
private fun ago(seconds: Long): String {
    if (seconds <= 0) return ""
    val min = ((System.currentTimeMillis() / 1000 - seconds) / 60).coerceAtLeast(0)
    return when {
        min < 1 -> "ahora"
        min < 60 -> "${min} min"
        min < 60 * 48 -> "${min / 60} h"
        else -> "${min / (60 * 24)} d"
    }
}

@Composable
private fun StoriesTray(state: HomeUiState, onOpen: (StoryReel) -> Unit, onRefresh: () -> Unit) {
    VfCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Historias de tus seguidos", Modifier.weight(1f))
            if (state.trayLoading) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Vf.Jade, strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar", tint = Vf.TextDim, modifier = Modifier.size(18.dp))
                }
            }
        }
        when {
            state.trayError != null && state.tray.isEmpty() ->
                Text(state.trayError, style = MaterialTheme.typography.bodySmall, color = Vf.Danger)
            state.tray.isEmpty() && !state.trayLoading ->
                Text("Nadie a quien sigues tiene historias ahora.", style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted)
            state.tray.isEmpty() -> Spacer(Modifier.height(78.dp))
            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.tray, key = { it.userId }) { reel ->
                    StoryBubble(reel, opening = state.openingReel == reel.userId, enabled = !state.downloading) { onOpen(reel) }
                }
            }
        }
        Text(
            "Valefor no marca las historias como vistas.",
            style = MaterialTheme.typography.bodySmall,
            color = Vf.TextMuted,
        )
    }
}

/** Círculo de historia: anillo jade→cian→bronce si hay sin ver, borde apagado si ya las viste. */
@Composable
private fun StoryBubble(reel: StoryReel, opening: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ring = if (reel.seen) {
        Brush.linearGradient(listOf(Vf.Border, Vf.Border))
    } else {
        Brush.sweepGradient(listOf(Vf.Jade, Vf.Cyan, Vf.Bronze, Vf.Jade))
    }
    Column(
        Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(62.dp)
                .border(BorderStroke(if (reel.seen) 1.5.dp else 2.5.dp, ring), CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .background(Vf.Cave),
            contentAlignment = Alignment.Center,
        ) {
            if (reel.picUrl != null) {
                AsyncImage(model = reel.picUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                SigilMark(30.dp, alpha = 0.6f)
            }
            if (opening) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = Vf.Jade, strokeWidth = 2.dp)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            reel.username,
            style = MaterialTheme.typography.labelMedium,
            color = if (reel.seen) Vf.TextMuted else Vf.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ResultCard(post: IgPost, state: HomeUiState, vm: HomeViewModel) {
    VfCard(accent = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.ownerPic, 38.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "@${post.owner}",
                    style = MaterialTheme.typography.titleSmall,
                    color = Vf.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${kindOf(post)} · ${HomeViewModel.files(post.items.size)} · vía ${post.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
            }
            IconButton(onClick = vm::clearPost, enabled = !state.downloading) {
                Icon(VfIcons.Close, contentDescription = "Cerrar", tint = Vf.TextDim, modifier = Modifier.size(18.dp))
            }
        }
        post.caption?.let {
            Text(
                if (post.kind == PostKind.Highlight) "«$it»" else it,
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextDim,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        MediaGrid(post, state, vm::toggle)
        if (post.items.size > 1 || post.kind != PostKind.Post) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val all = state.selected.size == post.items.size
                Text(
                    if (all) "Quitar selección" else "Seleccionar todo",
                    color = Vf.Jade,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.downloading) { vm.selectAll(!all) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
                Spacer(Modifier.weight(1f))
                Text("${state.selected.size}/${post.items.size}", style = MaterialTheme.typography.labelMedium, color = Vf.TextDim)
            }
        }
        PrimaryButton(
            text = when {
                state.downloading -> "Llevando al botín…"
                post.items.size == 1 && post.kind == PostKind.Post -> "Descargar"
                else -> "Descargar ${state.selected.size}"
            },
            onClick = vm::downloadSelected,
            icon = VfIcons.Download,
            enabled = state.selected.isNotEmpty(),
            loading = state.downloading,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MediaGrid(post: IgPost, state: HomeUiState, onToggle: (Int) -> Unit) {
    val isStories = post.kind != PostKind.Post
    if (post.items.size == 1 && !isStories) {
        val item = post.items.first()
        val ratio = if (item.width > 0 && item.height > 0) (item.width.toFloat() / item.height).coerceIn(0.6f, 1.8f) else 1f
        MediaThumb(item, state.itemStates[0], selected = true, selectable = false, ratio = ratio, modifier = Modifier.fillMaxWidth()) {}
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            post.items.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        MediaThumb(
                            item,
                            state.itemStates[item.index],
                            selected = item.index in state.selected,
                            selectable = !state.downloading,
                            ratio = if (isStories) 9f / 16f else 1f,
                            modifier = Modifier.weight(1f),
                            timeLabel = if (post.kind == PostKind.Stories) ago(item.takenAt) else null,
                        ) { onToggle(item.index) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MediaThumb(
    item: MediaItem,
    st: ItemState?,
    selected: Boolean,
    selectable: Boolean,
    ratio: Float,
    modifier: Modifier,
    timeLabel: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val highlighted = selected && selectable
    Box(
        modifier
            .aspectRatio(ratio)
            .clip(shape)
            .background(Vf.Cave)
            .border(if (highlighted) 2.dp else 1.dp, if (highlighted) Vf.Jade else Vf.Border, shape)
            .clickable(enabled = selectable, onClick = onClick),
    ) {
        AsyncImage(model = item.thumbUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())

        if (!timeLabel.isNullOrEmpty()) {
            Text(
                timeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }

        if (item.isVideo) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(VfIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                Spacer(Modifier.width(3.dp))
                Text("VÍDEO", style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }

        if (selectable) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) Vf.Jade else Color.Black.copy(alpha = 0.45f))
                    .border(1.5.dp, if (selected) Vf.Jade else Color.White.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(VfIcons.Check, contentDescription = null, tint = Vf.OnJade, modifier = Modifier.size(14.dp))
            }
        }

        when (st?.status) {
            DlStatus.Queued -> Box(
                Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("En cola", style = MaterialTheme.typography.labelMedium, color = Vf.TextDim)
            }
            DlStatus.Downloading -> Box(
                Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { st.progress },
                    modifier = Modifier.size(36.dp),
                    color = Vf.Jade,
                    trackColor = Color.White.copy(alpha = 0.15f),
                    strokeWidth = 3.dp,
                )
            }
            DlStatus.Done -> Box(
                Modifier.matchParentSize().background(Vf.Jade.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Vf.Jade), contentAlignment = Alignment.Center) {
                    Icon(VfIcons.Check, contentDescription = "Guardado", tint = Vf.OnJade, modifier = Modifier.size(20.dp))
                }
            }
            DlStatus.Failed -> Box(
                Modifier.matchParentSize().background(Vf.Danger.copy(alpha = 0.30f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("Falló", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
            null -> Unit
        }
    }
}

@Composable
private fun EmptyLoot() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SigilMark(64.dp, alpha = 0.28f)
        Spacer(Modifier.height(12.dp))
        Text(
            "Aún no hay botín.\nComparte un enlace desde Instagram o pégalo arriba.",
            style = MaterialTheme.typography.bodySmall,
            color = Vf.TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HistoryRow(e: HistoryEntry, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Vf.Lair)
            .border(1.dp, Vf.Border, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Vf.Cave), contentAlignment = Alignment.Center) {
            AsyncImage(model = Uri.parse(e.uri), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (e.isVideo) Icon(VfIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("@${e.owner}", style = MaterialTheme.typography.titleSmall, color = Vf.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                e.name,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = Vf.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (System.currentTimeMillis() - e.time < 60_000) {
                "ahora"
            } else {
                DateUtils.getRelativeTimeSpanString(
                    e.time,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE,
                ).toString()
            },
            style = MaterialTheme.typography.labelMedium,
            color = Vf.TextMuted,
        )
    }
}

private fun openEntry(context: Context, e: HistoryEntry) {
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
