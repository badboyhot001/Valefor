@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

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
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.valefor.BuildConfig
import io.valefor.data.Release
import io.valefor.data.DlStatus
import io.valefor.data.ItemState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.combinedClickable
import io.valefor.data.Account
import io.valefor.data.Favorite
import io.valefor.data.FbAccount
import io.valefor.data.HistoryEntry
import io.valefor.data.IgPost
import io.valefor.data.MediaItem
import io.valefor.data.PostKind
import io.valefor.data.Profile
import io.valefor.data.StoryReel
import io.valefor.data.XAccount
import io.valefor.ui.components.AccountRow
import io.valefor.ui.components.Avatar
import io.valefor.ui.components.FbAccountRow
import io.valefor.ui.components.XAccountRow
import io.valefor.ui.components.GhostButton
import io.valefor.ui.components.NoteBox
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SectionTitle
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VfCard
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.valeforBackdrop
import io.valefor.ui.theme.Vf

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onLogin: () -> Unit,
    onFacebookLogin: () -> Unit,
    onXLogin: () -> Unit,
    onSettings: () -> Unit,
    onSaved: () -> Unit,
    onStatuses: () -> Unit,
    onTelegram: () -> Unit,
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val activeId by vm.activeAccount.collectAsStateWithLifecycle()
    val fbAccounts by vm.fbAccounts.collectAsStateWithLifecycle()
    val activeFbId by vm.activeFbAccount.collectAsStateWithLifecycle()
    val xAccounts by vm.xAccounts.collectAsStateWithLifecycle()
    val activeXId by vm.activeXAccount.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val fbLoggedIn by vm.facebookLoggedIn.collectAsStateWithLifecycle()
    val xLoggedIn by vm.xLoggedIn.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    val listState = rememberLazyListState()
    var grouped by rememberSaveable { mutableStateOf(vm.prefs.lootGrouped) }
    var openCreators by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // Al abrir algo nuevo, bajar hasta el resultado (sobre todo al tocar una historia de la bandeja).
    val postKey = state.post?.let { "${it.kind}:${it.shortcode}" }
    LaunchedEffect(postKey) {
        if (postKey == null) return@LaunchedEffect
        // Orden: cabecera, [actualización], sesión IG, sesión FB, sesión X, [historias IG], [historias FB], [favoritos], [portapapeles], invocar, resultado.
        val index = 4 + (if (state.update != null) 1 else 0) + (if (loggedIn) 1 else 0) +
            (if (fbLoggedIn) 1 else 0) +
            (if (loggedIn && favorites.isNotEmpty()) 1 else 0) +
            (if (state.clipboardSuggestion != null) 1 else 0) + 1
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
            item(key = "header") { Header(onSettings, onSaved = onSaved.takeIf { loggedIn }) }
            state.update?.let { release ->
                item(key = "update") {
                    UpdateCard(release, onGet = { openUrl(context, release.apkUrl) }, onDismiss = vm::dismissUpdate)
                }
            }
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
            item(key = "fb-session") {
                FbSessionCard(
                    loggedIn = fbLoggedIn,
                    accounts = fbAccounts,
                    activeId = activeFbId,
                    onLogin = { vm.addFbAccount(onFacebookLogin) },
                    onSwitch = vm::switchFbAccount,
                )
            }
            item(key = "x-session") {
                XSessionCard(
                    loggedIn = xLoggedIn,
                    accounts = xAccounts,
                    activeId = activeXId,
                    onLogin = { vm.addXAccount(onXLogin) },
                    onSwitch = vm::switchXAccount,
                )
            }
            if (loggedIn) {
                item(key = "stories") {
                    StoriesTrayCard(
                        title = if (fbLoggedIn) "Historias de Instagram" else "Historias de tus seguidos",
                        tray = state.tray,
                        loading = state.trayLoading,
                        error = state.trayError,
                        openingId = state.openingReel,
                        bulkSelected = state.bulkSelected,
                        bulkText = state.bulkText,
                        emptyText = "Nadie a quien sigues tiene historias ahora.",
                        onReload = { vm.loadTray(force = true) },
                        onOpen = vm::openReel,
                        onToggleBulk = vm::toggleBulk,
                        onClearBulk = vm::clearBulk,
                        onDownloadBulk = vm::downloadBulk,
                    )
                }
            }
            if (fbLoggedIn) {
                item(key = "fb-stories") {
                    StoriesTrayCard(
                        title = "Historias de Facebook",
                        tray = state.fbTray,
                        loading = state.fbTrayLoading,
                        error = state.fbTrayError,
                        openingId = state.openingFbReel,
                        bulkSelected = state.fbBulkSelected,
                        bulkText = state.fbBulkText,
                        emptyText = "Nadie tiene historias activas en Facebook ahora.",
                        onReload = { vm.loadFbTray(force = true) },
                        onOpen = vm::openFbReel,
                        onToggleBulk = vm::toggleFbBulk,
                        onClearBulk = vm::clearFbBulk,
                        onDownloadBulk = vm::downloadFbBulk,
                    )
                }
            }
            if (loggedIn && favorites.isNotEmpty()) {
                item(key = "favorites") { FavoritesCard(favorites, state, vm) }
            }
            state.clipboardSuggestion?.let { url ->
                item(key = "clip") { ClipboardBanner(url, onAccept = vm::acceptSuggestion, onDismiss = vm::dismissSuggestion) }
            }
            item(key = "summon") { SummonCard(state, vm) }
            state.post?.let { post -> item(key = "post") { ResultCard(post, state, vm) } }
            item(key = "whatsapp") { StatusEntry(onStatuses) }
            item(key = "telegram") { TelegramEntry(onTelegram) }
            item(key = "loot-title") {
                LootHeader(grouped = grouped, showToggle = history.isNotEmpty()) {
                    grouped = it
                    vm.prefs.lootGrouped = it
                }
            }
            if (history.isEmpty()) {
                item(key = "loot-empty") { EmptyLoot(disabled = vm.prefs.historyLimit == 0) }
            } else if (!grouped) {
                historyGrid("recent", history, inGroup = false, context)
            } else {
                // Por creador: el más reciente primero; al tocarlo se despliega su cuadrícula.
                history.groupBy { it.owner }.forEach { (owner, entries) ->
                    val open = owner in openCreators
                    val canOpenIg = loggedIn && isInstagramHistoryOwner(owner, entries)
                    item(key = "creator:$owner") {
                        CreatorRow(owner, entries, open, onProfile = { vm.requestProfile(owner) }.takeIf { canOpenIg }) {
                            openCreators = if (open) openCreators - owner else openCreators + owner
                        }
                    }
                    if (open) historyGrid("creator:$owner", entries, inGroup = true, context)
                }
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
private fun Header(onSettings: () -> Unit, onSaved: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SigilMark(46.dp, glow = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("VALEFOR", style = MaterialTheme.typography.displaySmall, color = Vf.Text, maxLines = 1, softWrap = false)
            Text(
                "Centro de descargas · v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onSaved != null) {
            IconButton(onClick = onSaved) {
                Icon(VfIcons.Bookmark, contentDescription = "Tus guardados", tint = Vf.Text, modifier = Modifier.size(23.dp))
            }
        }
        IconButton(onClick = onSettings) {
            Icon(VfIcons.Gear, contentDescription = "Ajustes", tint = Vf.Text, modifier = Modifier.size(24.dp))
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
    val expired = accounts.firstOrNull { it.id == activeId }?.expired == true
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
                        StatusDot(if (expired) Vf.Danger else Vf.Success)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (expired) "Instagram · sesión caducada" else "Instagram · sesión activa",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expired) Vf.Danger else Vf.TextDim,
                        )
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
            if (expired) {
                Text(
                    "Instagram ya no acepta esta sesión (caducó o la cerraste en otro sitio). Entra otra vez con esta cuenta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
                PrimaryButton("Volver a entrar", onClick = onAdd, modifier = Modifier.fillMaxWidth())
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
                Text("Instagram · sin cuenta activa", style = MaterialTheme.typography.titleMedium, color = Vf.Text)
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
private fun FbSessionCard(
    loggedIn: Boolean,
    accounts: List<FbAccount>,
    activeId: String?,
    onLogin: () -> Unit,
    onSwitch: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val active = accounts.firstOrNull { it.id == activeId }
    val others = accounts.filter { it.id != activeId }
    val expired = active?.expired == true
    VfCard {
        if (loggedIn && active != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(active.picUrl, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        active.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = Vf.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (expired) Vf.Danger else Vf.Success)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (expired) "Facebook · sesión caducada" else "Facebook · sesión activa",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expired) Vf.Danger else Vf.TextDim,
                        )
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
            if (expired) {
                Text(
                    "Facebook ya no acepta esta sesión (caducó o la cerraste en otro sitio). Entra otra vez con esta cuenta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
                PrimaryButton("Volver a entrar", onClick = onLogin, modifier = Modifier.fillMaxWidth())
            }
            if (open) {
                others.forEach { a ->
                    FbAccountRow(a, active = false, onClick = {
                        open = false
                        onSwitch(a.id)
                    })
                }
                GhostButton(
                    "Añadir cuenta",
                    onClick = {
                        open = false
                        onLogin()
                    },
                    icon = VfIcons.Plus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(Vf.Warning)
                Spacer(Modifier.width(10.dp))
                Text("Facebook · sin cuenta activa", style = MaterialTheme.typography.titleMedium, color = Vf.Text)
            }
            if (accounts.isEmpty()) {
                Text(
                    "Vincula una cuenta de Facebook para descargar vídeos, reels, fotos e historias. Mejor una cuenta secundaria.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
            } else {
                Text("Elige una de tus cuentas de Facebook:", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                accounts.forEach { a -> FbAccountRow(a, active = false, onClick = { onSwitch(a.id) }) }
            }
            PrimaryButton(
                if (accounts.isEmpty()) "Entrar en Facebook" else "Entrar con otra cuenta",
                onClick = onLogin,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun XSessionCard(
    loggedIn: Boolean,
    accounts: List<XAccount>,
    activeId: String?,
    onLogin: () -> Unit,
    onSwitch: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val active = accounts.firstOrNull { it.id == activeId }
    val others = accounts.filter { it.id != activeId }
    val expired = active?.expired == true
    VfCard {
        if (loggedIn && active != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(active.picUrl, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        active.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = Vf.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (expired) Vf.Danger else Vf.Success)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (expired) "X · sesión caducada" else "X · sesión activa",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expired) Vf.Danger else Vf.TextDim,
                        )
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
            if (expired) {
                Text(
                    "X ya no acepta esta sesión (caducó o la cerraste en otro sitio). Entra otra vez con esta cuenta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
                PrimaryButton("Volver a entrar", onClick = onLogin, modifier = Modifier.fillMaxWidth())
            }
            if (open) {
                others.forEach { a ->
                    XAccountRow(a, active = false, onClick = {
                        open = false
                        onSwitch(a.id)
                    })
                }
                GhostButton(
                    "Añadir cuenta",
                    onClick = {
                        open = false
                        onLogin()
                    },
                    icon = VfIcons.Plus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(Vf.TextMuted)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("X (Twitter) · opcional", style = MaterialTheme.typography.titleSmall, color = Vf.Text)
                    Text(
                        "Posts públicos sin cuenta · vincula una para +18 o privados",
                        style = MaterialTheme.typography.bodySmall,
                        color = Vf.TextDim,
                    )
                }
                Text(
                    if (open) "Cerrar" else "Entrar",
                    style = MaterialTheme.typography.labelLarge,
                    color = Vf.Jade,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (open) {
                if (accounts.isNotEmpty()) {
                    Text("Elige una de tus cuentas de X:", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                    accounts.forEach { a ->
                        XAccountRow(a, active = false, onClick = {
                            open = false
                            onSwitch(a.id)
                        })
                    }
                }
                PrimaryButton(
                    if (accounts.isEmpty()) "Entrar en X" else "Entrar con otra cuenta",
                    onClick = {
                        open = false
                        onLogin()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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
            placeholder = { Text("Enlace, o @usuario para ver su perfil", color = Vf.TextMuted) },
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
                enabled = state.input.isNotBlank(),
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
private fun StoriesTrayCard(
    title: String,
    tray: List<StoryReel>,
    loading: Boolean,
    error: String?,
    openingId: String?,
    bulkSelected: Set<String>,
    bulkText: String?,
    emptyText: String,
    onReload: () -> Unit,
    onOpen: (StoryReel) -> Unit,
    onToggleBulk: (StoryReel) -> Unit,
    onClearBulk: () -> Unit,
    onDownloadBulk: () -> Unit,
) {
    val selecting = bulkSelected.isNotEmpty()
    VfCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, Modifier.weight(1f))
            if (loading) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Vf.Jade, strokeWidth = 2.dp)
            } else {
                IconButton(onClick = onReload, modifier = Modifier.size(32.dp)) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar", tint = Vf.TextDim, modifier = Modifier.size(18.dp))
                }
            }
        }
        when {
            error != null && tray.isEmpty() ->
                Text(error, style = MaterialTheme.typography.bodySmall, color = Vf.Danger)
            tray.isEmpty() && !loading ->
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted)
            tray.isEmpty() -> Spacer(Modifier.height(78.dp))
            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(tray, key = { it.userId }) { reel ->
                    StoryBubble(
                        reel,
                        opening = openingId == reel.userId,
                        checked = reel.userId in bulkSelected,
                        enabled = bulkText == null,
                        onClick = { if (selecting) onToggleBulk(reel) else onOpen(reel) },
                        onLongClick = { onToggleBulk(reel) },
                    )
                }
            }
        }
        when {
            bulkText != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Vf.Jade, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(bulkText, style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
            }
            selecting -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Cancelar", onClick = onClearBulk, icon = VfIcons.Close, modifier = Modifier.weight(1f))
                PrimaryButton(
                    "Bajar ${bulkSelected.size} ${if (bulkSelected.size == 1) "cuenta" else "cuentas"}",
                    onClick = onDownloadBulk,
                    icon = VfIcons.Download,
                    modifier = Modifier.weight(1.4f),
                )
            }
            else -> Text(
                "Mantén pulsado un círculo para bajar las historias de varias cuentas de golpe. Valefor no las marca como vistas.",
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextMuted,
            )
        }
    }
}

/** Círculo de historia: anillo jade→cian→bronce si hay sin ver, borde apagado si ya las viste. */
@Composable
private fun StoryBubble(
    reel: StoryReel,
    opening: Boolean,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val ring = if (reel.seen) {
        Brush.linearGradient(listOf(Vf.Border, Vf.Border))
    } else {
        Brush.sweepGradient(listOf(Vf.Jade, Vf.Cyan, Vf.Bronze, Vf.Jade))
    }
    Column(
        Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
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
            if (checked) {
                Box(Modifier.matchParentSize().background(Vf.Jade.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Icon(VfIcons.Check, contentDescription = "Marcada", tint = Vf.OnJade, modifier = Modifier.size(26.dp))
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
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (post.source == "Facebook" || post.source == "X") Modifier else Modifier.clickable { vm.requestProfile(post.owner) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            Avatar(post.ownerPic, 38.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (post.source == "Facebook") post.owner else "@${post.owner}",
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
            }
            IconButton(onClick = vm::clearPost) {
                Icon(VfIcons.Close, contentDescription = "Cerrar", tint = Vf.TextDim, modifier = Modifier.size(18.dp))
            }
        }
        post.caption?.let {
            val clipboard = LocalClipboardManager.current
            val ctx = LocalContext.current
            Text(
                if (post.kind == PostKind.Highlight) "«$it»" else it,
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextDim,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (post.kind == PostKind.Post) {
                Text(
                    "Copiar texto",
                    color = Vf.Jade,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(it))
                            Toast.makeText(ctx, "Texto copiado", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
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
                        .clickable { vm.selectAll(!all) }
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
                            selectable = state.itemStates[item.index]?.active != true,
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
private fun EmptyLoot(disabled: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SigilMark(64.dp, alpha = 0.28f)
        Spacer(Modifier.height(12.dp))
        Text(
            if (disabled) "La lista está desactivada en Ajustes › Botín.\nLo descargado sigue yendo a la galería."
            else "Aún no hay botín.\nComparte un enlace desde Instagram o pégalo arriba.",
            style = MaterialTheme.typography.bodySmall,
            color = Vf.TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
/** "ahora" o "3 h", igual que en las historias. */
private fun historyAge(time: Long): String = if (System.currentTimeMillis() - time < 60_000) {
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
private fun LazyListScope.historyGrid(keyPrefix: String, entries: List<HistoryEntry>, inGroup: Boolean, context: Context) {
    entries.chunked(3).forEachIndexed { i, row ->
        item(key = "$keyPrefix:row:$i") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { e ->
                    HistoryThumb(
                        e,
                        topLabel = if (inGroup) entryKind(e) else ownerLabel(e.owner, e.source),
                        modifier = Modifier.weight(1f),
                    ) { openEntry(context, e) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Una miniatura del botín: tipo (o creador) arriba, cuándo se bajó abajo. */
@Composable
private fun HistoryThumb(e: HistoryEntry, topLabel: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
private fun entryKind(e: HistoryEntry): String {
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
private fun isInstagramOwner(owner: String) = igOwnerRegex.matches(owner)

private fun isInstagramHistoryOwner(owner: String, entries: List<HistoryEntry>): Boolean {
    val src = entries.firstOrNull()?.source
    if (src == "Facebook" || src == "X" || src == "WhatsApp" || src == "Telegram") return false
    return isInstagramOwner(owner)
}

private fun ownerLabel(owner: String, source: String? = null): String = when (source) {
    "Facebook", "WhatsApp", "Telegram" -> owner
    "X" -> "@$owner"
    else -> if (isInstagramOwner(owner)) "@$owner" else owner
}

/** Acceso a los estados de WhatsApp: no depende de tener cuenta de Instagram. */
@Composable
private fun StatusEntry(onOpen: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Vf.Lair)
            .border(1.dp, Vf.Border, shape)
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(VfIcons.Status, contentDescription = null, tint = Vf.Jade, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Estados de WhatsApp", style = MaterialTheme.typography.titleSmall, color = Vf.Text)
            Text("Guarda los que ya viste, sin internet", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
        }
        Text("Abrir", style = MaterialTheme.typography.labelLarge, color = Vf.Jade)
    }
}

/** Acceso a los estados (historias) de Telegram a través de Telegram Web. */
@Composable
private fun TelegramEntry(onOpen: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Vf.Lair)
            .border(1.dp, Vf.Border, shape)
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(VfIcons.Status, contentDescription = null, tint = Vf.Cyan, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Estados de Telegram", style = MaterialTheme.typography.titleSmall, color = Vf.Text)
            Text("Abre historias en Telegram Web y guárdalas aquí", style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
        }
        Text("Abrir", style = MaterialTheme.typography.labelLarge, color = Vf.Jade)
    }
}

/** Título del botín con el selector Recientes / Por creador. */
@Composable
private fun LootHeader(grouped: Boolean, showToggle: Boolean, onChange: (Boolean) -> Unit) {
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
private fun CreatorRow(owner: String, entries: List<HistoryEntry>, open: Boolean, onProfile: (() -> Unit)?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val latest = entries.first()
    val videos = entries.count { it.isVideo }
    val photos = entries.size - videos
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
        if (onProfile != null) {
            IconButton(onClick = onProfile, modifier = Modifier.size(36.dp)) {
                Icon(VfIcons.User, contentDescription = "Ver perfil de @$owner", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Cuentas con estrella. El punto avisa de historias activas o de publicaciones que aún no viste. */
@Composable
private fun FavoritesCard(favorites: List<Favorite>, state: HomeUiState, vm: HomeViewModel) {
    VfCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Favoritos", Modifier.weight(1f))
            if (state.favCheckText != null) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Vf.Jade, strokeWidth = 2.dp)
            } else {
                IconButton(onClick = vm::checkFavorites, modifier = Modifier.size(32.dp)) {
                    Icon(VfIcons.Refresh, contentDescription = "Buscar novedades", tint = Vf.TextDim, modifier = Modifier.size(18.dp))
                }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(favorites, key = { it.username }) { f ->
                val story = state.tray.firstOrNull { it.username.equals(f.username, ignoreCase = true) && !it.seen } != null
                FavoriteBubble(f, story, onClick = { vm.requestProfile(f.username) })
            }
        }
        Text(
            state.favCheckText ?: "Toca para ver su perfil. El punto bronce marca publicaciones nuevas; el jade, historias sin ver. ↻ busca novedades.",
            style = MaterialTheme.typography.bodySmall,
            color = if (state.favCheckText != null) Vf.TextDim else Vf.TextMuted,
        )
    }
}

@Composable
private fun FavoriteBubble(f: Favorite, story: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(62.dp)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .border(BorderStroke(1.5.dp, if (f.hasNew) Vf.Bronze else Vf.Border), CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Vf.Cave),
                contentAlignment = Alignment.Center,
            ) {
                if (f.picUrl != null) {
                    AsyncImage(model = f.picUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    SigilMark(30.dp, alpha = 0.6f)
                }
            }
            if (f.hasNew || story) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Vf.Obsidian)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(if (f.hasNew) Vf.Bronze else Vf.Jade),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            f.username,
            style = MaterialTheme.typography.labelMedium,
            color = if (f.hasNew || story) Vf.Text else Vf.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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

/** Aviso de versión nueva publicada en GitHub. */
@Composable
private fun UpdateCard(release: Release, onGet: () -> Unit, onDismiss: () -> Unit) {
    VfCard(accent = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Valefor ${release.version} disponible", style = MaterialTheme.typography.titleSmall, color = Vf.Text)
                Text(
                    "Se instala encima de la tuya, sin perder nada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(VfIcons.Close, contentDescription = "Ocultar", tint = Vf.TextDim, modifier = Modifier.size(16.dp))
            }
        }
        PrimaryButton("Descargar la nueva versión", onClick = onGet, icon = VfIcons.Download, modifier = Modifier.fillMaxWidth())
    }
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No hay navegador para abrir el enlace", Toast.LENGTH_SHORT).show()
    }
}
