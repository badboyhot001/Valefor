@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package io.valefor.ui.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.valefor.BuildConfig
import io.valefor.data.Account
import io.valefor.data.CreatorSuggestion
import io.valefor.data.DlStatus
import io.valefor.data.Favorite
import io.valefor.data.FbAccount
import io.valefor.data.HistoryEntry
import io.valefor.data.IgPost
import io.valefor.data.ItemState
import io.valefor.data.MediaItem
import io.valefor.data.PlatformTab
import io.valefor.data.PostCopy
import io.valefor.data.PostKind
import io.valefor.data.Profile
import io.valefor.data.Release
import io.valefor.data.StoryFilter
import io.valefor.data.StoryReel
import io.valefor.data.StorySuggestions
import io.valefor.data.XAccount
import io.valefor.ui.components.AccountRow
import io.valefor.ui.components.Avatar
import io.valefor.ui.components.CreatorRow
import io.valefor.ui.components.EmptyLoot
import io.valefor.ui.components.FbAccountRow
import io.valefor.ui.components.GhostButton
import io.valefor.ui.components.HistoryThumb
import io.valefor.ui.components.LootHeader
import io.valefor.ui.components.NoteBox
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SectionTitle
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.StatusDot
import io.valefor.ui.components.VfCard
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.XAccountRow
import io.valefor.ui.components.entryKind
import io.valefor.ui.components.historyGrid
import io.valefor.ui.components.isInstagramHistoryOwner
import io.valefor.ui.components.openHistoryEntry
import io.valefor.ui.components.valeforBackdrop
import io.valefor.ui.status.StatusTabContent
import io.valefor.ui.status.StatusViewModel
import io.valefor.ui.telegram.TelegramTabContent
import io.valefor.ui.telegram.TelegramViewModel
import io.valefor.ui.theme.Vf
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    statuses: StatusViewModel,
    telegram: TelegramViewModel,
    onLogin: () -> Unit,
    onFacebookLogin: () -> Unit,
    onXLogin: () -> Unit,
    onSettings: () -> Unit,
    onSaved: () -> Unit,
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
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val activeTab = state.activeTab
    val igList = rememberLazyListState()
    val fbList = rememberLazyListState()
    val xList = rememberLazyListState()

    var grouped by rememberSaveable { mutableStateOf(vm.prefs.lootGrouped) }
    var openCreators by remember { mutableStateOf(setOf<String>()) }
    var showSummonSheet by rememberSaveable { mutableStateOf(false) }
    var showTelegramLoot by rememberSaveable { mutableStateOf(false) }
    var telegramVisited by rememberSaveable { mutableStateOf(activeTab == PlatformTab.Telegram) }
    var telegramReload by remember { mutableIntStateOf(0) }
    var telegramLogout by remember { mutableIntStateOf(0) }
    var telegramStoryOpen by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab) {
        if (activeTab == PlatformTab.Telegram) telegramVisited = true
    }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val tabHistory = remember(history, activeTab) { history.filter { PlatformTab.forHistory(it) == activeTab } }
    val tgHistory = remember(history) { history.filter { PlatformTab.forHistory(it) == PlatformTab.Telegram } }

    // Al abrir un resultado nuevo, desplazarse hasta la tarjeta de resultado en su pestaña.
    val postKey = state.post?.let { "${it.source}:${it.kind}:${it.shortcode}" }
    LaunchedEffect(postKey) {
        val post = state.post ?: return@LaunchedEffect
        val targetTab = PlatformTab.forPost(post)
        val hasClip = if (state.clipboardSuggestion != null) 1 else 0
        when (targetTab) {
            PlatformTab.Instagram -> {
                val idx = 1 + (if (loggedIn) 1 else 0) + (if (loggedIn && favorites.isNotEmpty()) 1 else 0) + hasClip + 1
                igList.animateScrollToItem(idx)
            }
            PlatformTab.Facebook -> {
                val idx = 1 + (if (fbLoggedIn) 1 else 0) + hasClip + 1
                fbList.animateScrollToItem(idx)
            }
            PlatformTab.X -> {
                val idx = 1 + hasClip + 1
                xList.animateScrollToItem(idx)
            }
            else -> Unit
        }
    }

    val hideBottomBar = activeTab == PlatformTab.Telegram && telegramStoryOpen

    if (state.showUpdateDialog) {
        state.update?.let { release ->
            UpdateAvailableDialog(
                release = release,
                installState = state.updateInstall,
                onInstall = vm::installUpdate,
                onCancelDownload = vm::cancelUpdateDownload,
                onOpenBrowser = {
                    vm.dismissUpdateDialog()
                    openUrl(context, release.apkUrl)
                },
                onDismiss = vm::dismissUpdateDialog,
            )
        }
    }

    if (showSummonSheet) {
        GlobalSummonSheet(
            state = state,
            vm = vm,
            onDismiss = { showSummonSheet = false },
        )
    }

    if (showTelegramLoot) {
        TelegramLootSheet(
            entries = tgHistory,
            disabled = vm.prefs.historyLimit == 0,
            onDismiss = { showTelegramLoot = false },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().valeforBackdrop(),
        containerColor = Color.Transparent,
        topBar = {
            PlatformTopBar(
                activeTab = activeTab,
                showSaved = activeTab == PlatformTab.Instagram && loggedIn,
                hasTelegramLoot = tgHistory.isNotEmpty(),
                update = state.update,
                updateInstall = state.updateInstall,
                onOpenUpdate = vm::openUpdateDialog,
                onSummon = { showSummonSheet = true },
                onSaved = onSaved,
                onRefreshWhatsApp = statuses::refresh,
                onTelegramLoot = { showTelegramLoot = true },
                onRefreshTelegram = { telegramReload++ },
                onLogoutTelegram = { telegramLogout++ },
                onSettings = onSettings,
            )
        },
        bottomBar = {
            if (!hideBottomBar) {
                PlatformBottomBar(
                    activeTab = activeTab,
                    onSelect = { tab ->
                        if (tab == activeTab) {
                            scope.launch {
                                when (tab) {
                                    PlatformTab.Instagram -> igList.animateScrollToItem(0)
                                    PlatformTab.Facebook -> fbList.animateScrollToItem(0)
                                    PlatformTab.X -> xList.animateScrollToItem(0)
                                    else -> Unit
                                }
                            }
                        } else {
                            vm.selectTab(tab)
                        }
                    },
                )
            }
        },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(12.dp), containerColor = Vf.Cave, contentColor = Vf.Text, actionColor = Vf.Jade)
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            if (telegramVisited) {
                val tgActive = activeTab == PlatformTab.Telegram
                Column(
                    Modifier
                        .fillMaxSize()
                        .zIndex(if (tgActive) 2f else -1f),
                ) {
                    if (tgActive && state.clipboardSuggestion != null) {
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            ClipboardBanner(state.clipboardSuggestion!!, onAccept = vm::acceptSuggestion, onDismiss = vm::dismissSuggestion)
                        }
                    }
                    TelegramTabContent(
                        vm = telegram,
                        active = tgActive,
                        reloadSignal = telegramReload,
                        logoutSignal = telegramLogout,
                        onStoryVisibleChange = { telegramStoryOpen = it },
                        onSnackbar = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }

            if (activeTab == PlatformTab.WhatsApp) {
                Column(Modifier.fillMaxSize().zIndex(1f)) {
                    state.clipboardSuggestion?.let { url ->
                        Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            ClipboardBanner(url, onAccept = vm::acceptSuggestion, onDismiss = vm::dismissSuggestion)
                        }
                    }
                    StatusTabContent(
                        vm = statuses,
                        history = tabHistory,
                        historyDisabled = vm.prefs.historyLimit == 0,
                        onSnackbar = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }

            if (activeTab == PlatformTab.Instagram || activeTab == PlatformTab.Facebook || activeTab == PlatformTab.X) {
                val listState = when (activeTab) {
                    PlatformTab.Instagram -> igList
                    PlatformTab.Facebook -> fbList
                    else -> xList
                }
                PlatformFeedTab(
                    tab = activeTab,
                    listState = listState,
                    state = state,
                    vm = vm,
                    loggedIn = loggedIn,
                    profile = profile,
                    accounts = accounts,
                    activeId = activeId,
                    fbLoggedIn = fbLoggedIn,
                    fbAccounts = fbAccounts,
                    activeFbId = activeFbId,
                    xLoggedIn = xLoggedIn,
                    xAccounts = xAccounts,
                    activeXId = activeXId,
                    favorites = favorites,
                    history = tabHistory,
                    grouped = grouped,
                    openCreators = openCreators,
                    onGroupedChange = {
                        grouped = it
                        vm.prefs.lootGrouped = it
                    },
                    onToggleCreator = { owner ->
                        openCreators = if (owner in openCreators) openCreators - owner else openCreators + owner
                    },
                    onLogin = onLogin,
                    onFacebookLogin = onFacebookLogin,
                    onXLogin = onXLogin,
                    context = context,
                    modifier = Modifier.fillMaxSize().zIndex(1f),
                )
            }
        }
    }
}

@Composable
private fun PlatformFeedTab(
    tab: PlatformTab,
    listState: LazyListState,
    state: HomeUiState,
    vm: HomeViewModel,
    loggedIn: Boolean,
    profile: Profile?,
    accounts: List<Account>,
    activeId: String?,
    fbLoggedIn: Boolean,
    fbAccounts: List<FbAccount>,
    activeFbId: String?,
    xLoggedIn: Boolean,
    xAccounts: List<XAccount>,
    activeXId: String?,
    favorites: List<Favorite>,
    history: List<HistoryEntry>,
    grouped: Boolean,
    openCreators: Set<String>,
    onGroupedChange: (Boolean) -> Unit,
    onToggleCreator: (String) -> Unit,
    onLogin: () -> Unit,
    onFacebookLogin: () -> Unit,
    onXLogin: () -> Unit,
    context: Context,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (tab) {
            PlatformTab.Instagram -> {
                item(key = "ig-session") {
                    SessionCard(
                        loggedIn = loggedIn,
                        profile = profile,
                        accounts = accounts,
                        activeId = activeId,
                        onLogin = onLogin,
                        onAdd = { vm.addAccount(onLogin) },
                        onSwitch = vm::switchAccount,
                        onRemove = vm::removeAccount,
                    )
                }
                if (loggedIn) {
                    item(key = "ig-stories") {
                        val igHistoryOwners = remember(history) {
                            history.map { it.owner }.distinctBy { it.lowercase() }
                        }
                        StoriesTrayCard(
                            title = "Historias de tus seguidos",
                            tray = state.tray,
                            query = state.trayQuery,
                            loading = state.trayLoading,
                            error = state.trayError,
                            openingId = state.openingReel,
                            bulkSelected = state.bulkSelected,
                            bulkText = state.bulkText,
                            emptyText = "Nadie a quien sigues tiene historias ahora.",
                            onQueryChange = vm::onTrayQuery,
                            onSearchDirect = vm::openDirectStories,
                            suggestionsFor = { q, visible ->
                                StorySuggestions.suggest(
                                    query = q,
                                    manual = state.manualCreators,
                                    favorites = favorites,
                                    historyOwners = igHistoryOwners,
                                    seenTray = state.seenCreators,
                                    visibleInTray = visible,
                                )
                            },
                            onForgetSuggestion = vm::forgetManualCreator,
                            onReload = { vm.loadTray(force = true) },
                            onOpen = vm::openReel,
                            onToggleBulk = vm::toggleBulk,
                            onClearBulk = vm::clearBulk,
                            onDownloadBulk = vm::downloadBulk,
                        )
                    }
                    if (favorites.isNotEmpty()) {
                        item(key = "ig-favorites") { FavoritesCard(favorites, state, vm) }
                    }
                }
            }
            PlatformTab.Facebook -> {
                item(key = "fb-session") {
                    FbSessionCard(
                        loggedIn = fbLoggedIn,
                        accounts = fbAccounts,
                        activeId = activeFbId,
                        onLogin = { vm.addFbAccount(onFacebookLogin) },
                        onSwitch = vm::switchFbAccount,
                        onRemove = vm::removeFbAccount,
                    )
                }
                if (fbLoggedIn) {
                    item(key = "fb-stories") {
                        StoriesTrayCard(
                            title = "Historias de Facebook",
                            tray = state.fbTray,
                            query = state.fbTrayQuery,
                            loading = state.fbTrayLoading,
                            error = state.fbTrayError,
                            openingId = state.openingFbReel,
                            bulkSelected = state.fbBulkSelected,
                            bulkText = state.fbBulkText,
                            emptyText = "Nadie tiene historias activas en Facebook ahora.",
                            onQueryChange = vm::onFbTrayQuery,
                            onReload = { vm.loadFbTray(force = true) },
                            onOpen = vm::openFbReel,
                            onToggleBulk = vm::toggleFbBulk,
                            onClearBulk = vm::clearFbBulk,
                            onDownloadBulk = vm::downloadFbBulk,
                        )
                    }
                }
            }
            PlatformTab.X -> {
                item(key = "x-session") {
                    XSessionCard(
                        loggedIn = xLoggedIn,
                        accounts = xAccounts,
                        activeId = activeXId,
                        onLogin = { vm.addXAccount(onXLogin) },
                        onSwitch = vm::switchXAccount,
                        onRemove = vm::removeXAccount,
                    )
                }
            }
            else -> Unit
        }

        state.clipboardSuggestion?.let { url ->
            item(key = "clip") { ClipboardBanner(url, onAccept = vm::acceptSuggestion, onDismiss = vm::dismissSuggestion) }
        }
        item(key = "summon") { SummonCard(tab, state, vm) }
        state.post?.takeIf { PlatformTab.forPost(it) == tab }?.let { post ->
            item(key = "post") { ResultCard(post, state, vm) }
        }

        item(key = "loot-title") {
            LootHeader(grouped = grouped, showToggle = history.isNotEmpty(), onChange = onGroupedChange)
        }
        if (history.isEmpty()) {
            item(key = "loot-empty") { EmptyLoot(tab = tab, disabled = vm.prefs.historyLimit == 0) }
        } else if (!grouped) {
            historyGrid("${tab.key}:recent", history, inGroup = false, context)
        } else {
            history.groupBy { it.owner }.forEach { (owner, entries) ->
                val open = owner in openCreators
                val canOpenIg = tab == PlatformTab.Instagram && loggedIn && isInstagramHistoryOwner(owner, entries)
                item(key = "${tab.key}:creator:$owner") {
                    CreatorRow(owner, entries, open, onProfile = { vm.requestProfile(owner) }.takeIf { canOpenIg }) {
                        onToggleCreator(owner)
                    }
                }
                if (open) historyGrid("${tab.key}:creator:$owner", entries, inGroup = true, context)
            }
        }
    }
}

@Composable
private fun PlatformTopBar(
    activeTab: PlatformTab,
    showSaved: Boolean,
    hasTelegramLoot: Boolean,
    update: Release?,
    updateInstall: UpdateInstallState,
    onOpenUpdate: () -> Unit,
    onSummon: () -> Unit,
    onSaved: () -> Unit,
    onRefreshWhatsApp: () -> Unit,
    onTelegramLoot: () -> Unit,
    onRefreshTelegram: () -> Unit,
    onLogoutTelegram: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Vf.Obsidian.copy(alpha = 0.96f))) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(60.dp)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SigilMark(34.dp, glow = true)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(activeTab.title, style = MaterialTheme.typography.titleLarge, color = Vf.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Valefor · v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Vf.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onSummon) {
                Icon(VfIcons.Summon, contentDescription = "Invocar enlace", tint = Vf.Jade, modifier = Modifier.size(22.dp))
            }
            if (showSaved) {
                IconButton(onClick = onSaved) {
                    Icon(VfIcons.Bookmark, contentDescription = "Tus guardados", tint = Vf.Text, modifier = Modifier.size(21.dp))
                }
            }
            if (activeTab == PlatformTab.WhatsApp) {
                IconButton(onClick = onRefreshWhatsApp) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar estados", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
                }
            }
            if (activeTab == PlatformTab.Telegram) {
                IconButton(onClick = onTelegramLoot) {
                    Icon(
                        VfIcons.Stack,
                        contentDescription = "Botín de Telegram",
                        tint = if (hasTelegramLoot) Vf.Jade else Vf.TextDim,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onRefreshTelegram) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar Telegram", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onLogoutTelegram) {
                    Icon(VfIcons.Trash, contentDescription = "Cerrar sesión de Telegram", tint = Vf.TextDim, modifier = Modifier.size(19.dp))
                }
            }
            IconButton(onClick = onSettings) {
                Box {
                    Icon(VfIcons.Gear, contentDescription = "Ajustes", tint = Vf.Text, modifier = Modifier.size(22.dp))
                    if (update != null) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Vf.Bronze),
                        )
                    }
                }
            }
        }
        if (update != null) {
            val downloading = updateInstall as? UpdateInstallState.Downloading
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Vf.Jade.copy(alpha = 0.09f))
                    .clickable(onClick = onOpenUpdate)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(Vf.Jade)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (downloading != null) {
                        "Descargando v${update.version}" + (downloading.detail?.let { " · $it" } ?: "…")
                    } else {
                        "Nueva versión v${update.version} disponible"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Vf.Jade,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (downloading != null) "Ver" else "Actualizar",
                    style = MaterialTheme.typography.labelMedium,
                    color = Vf.Bronze,
                )
            }
            if (downloading != null) {
                if (downloading.progress >= 0f) {
                    LinearProgressIndicator(
                        progress = { downloading.progress },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = Vf.Jade,
                        trackColor = Vf.Cave,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = Vf.Jade,
                        trackColor = Vf.Cave,
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Vf.Border.copy(alpha = 0.7f)))
    }
}

/** Barra inferior de 5 plataformas: solo iconos, compacta y con indicador jade en la pestaña activa. */
@Composable
private fun PlatformBottomBar(activeTab: PlatformTab, onSelect: (PlatformTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Vf.Obsidian)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Vf.Border))
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(58.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            PlatformTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val shape = RoundedCornerShape(14.dp)
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(shape)
                        .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 50.dp, height = 36.dp)
                            .clip(shape)
                            .background(if (selected) Vf.Jade.copy(alpha = 0.14f) else Color.Transparent)
                            .border(
                                width = if (selected) 1.dp else 0.dp,
                                color = if (selected) Vf.Jade.copy(alpha = 0.35f) else Color.Transparent,
                                shape = shape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = tabIcon(tab),
                            contentDescription = tab.title,
                            tint = if (selected) Vf.Jade else Vf.TextDim,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: PlatformTab): ImageVector = when (tab) {
    PlatformTab.Instagram -> VfIcons.Instagram
    PlatformTab.Facebook -> VfIcons.Facebook
    PlatformTab.X -> VfIcons.XLogo
    PlatformTab.WhatsApp -> VfIcons.WhatsApp
    PlatformTab.Telegram -> VfIcons.Telegram
}

/** Panel deslizable accesible desde cualquier pestaña para pegar e invocar cualquier enlace. */
@Composable
private fun GlobalSummonSheet(state: HomeUiState, vm: HomeViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Vf.Lair,
        contentColor = Vf.Text,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle("Invocar contenido")
            Text(
                "Pega un enlace de Instagram, Facebook o X (o escribe @usuario). Valefor abre su pestaña automáticamente.",
                style = MaterialTheme.typography.bodySmall,
                color = Vf.TextDim,
            )
            OutlinedTextField(
                value = state.input,
                onValueChange = vm::onInput,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Enlace de IG, FB, X o @usuario", color = Vf.TextMuted) },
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
                    onDismiss()
                }),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(
                    "Pegar",
                    onClick = {
                        clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let {
                            focus.clearFocus()
                            vm.pasteAndSummon(it)
                            onDismiss()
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
                        onDismiss()
                    },
                    icon = VfIcons.Summon,
                    enabled = state.input.isNotBlank(),
                    loading = state.loading,
                    modifier = Modifier.weight(1.5f),
                )
            }
        }
    }
}

/** Botín reciente exclusivo de Telegram (en panel deslizable para no quitar espacio a Telegram Web). */
@Composable
private fun TelegramLootSheet(entries: List<HistoryEntry>, disabled: Boolean, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Vf.Lair,
        contentColor = Vf.Text,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle("Botín reciente · Telegram")
            if (entries.isEmpty()) {
                EmptyLoot(tab = PlatformTab.Telegram, disabled = disabled)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { "tg-loot:${it.uri}" }) { entry ->
                        HistoryThumb(
                            entry,
                            topLabel = entry.owner.ifBlank { entryKind(entry) },
                        ) { openHistoryEntry(context, entry) }
                    }
                }
            }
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
    onRemove: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Account?>(null) }
    val others = accounts.filter { it.id != activeId }
    val expired = accounts.firstOrNull { it.id == activeId }?.expired == true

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
                    onRemove(a.id)
                    removing = null
                    open = false
                }) { Text("Quitar", color = Vf.Danger) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar", color = Vf.Text) } },
        )
    }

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
                accounts.forEach { a ->
                    val isActive = a.id == activeId
                    AccountRow(
                        a,
                        active = isActive,
                        onClick = if (isActive) null else ({
                            open = false
                            onSwitch(a.id)
                        }),
                        trailing = {
                            IconButton(onClick = { removing = a }) {
                                Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                            }
                        },
                    )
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
                accounts.forEach { a ->
                    AccountRow(
                        a,
                        active = false,
                        onClick = { onSwitch(a.id) },
                        trailing = {
                            IconButton(onClick = { removing = a }) {
                                Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                            }
                        },
                    )
                }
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
    onRemove: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<FbAccount?>(null) }
    val active = accounts.firstOrNull { it.id == activeId }
    val others = accounts.filter { it.id != activeId }
    val expired = active?.expired == true

    removing?.let { a ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = Vf.Lair,
            title = { Text("¿Quitar ${a.label}?", color = Vf.Text) },
            text = {
                Text(
                    "Se borra su sesión de Facebook de este móvil. Para volver a usarla tendrás que entrar otra vez. Tus demás cuentas no se tocan.",
                    color = Vf.TextDim,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(a.id)
                    removing = null
                    open = false
                }) { Text("Quitar", color = Vf.Danger) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar", color = Vf.Text) } },
        )
    }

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
                accounts.forEach { a ->
                    val isActive = a.id == activeId
                    FbAccountRow(
                        a,
                        active = isActive,
                        onClick = if (isActive) null else ({
                            open = false
                            onSwitch(a.id)
                        }),
                        trailing = {
                            IconButton(onClick = { removing = a }) {
                                Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                            }
                        },
                    )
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
                accounts.forEach { a ->
                    FbAccountRow(
                        a,
                        active = false,
                        onClick = { onSwitch(a.id) },
                        trailing = {
                            IconButton(onClick = { removing = a }) {
                                Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                            }
                        },
                    )
                }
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
    onRemove: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<XAccount?>(null) }
    val active = accounts.firstOrNull { it.id == activeId }
    val others = accounts.filter { it.id != activeId }
    val expired = active?.expired == true

    removing?.let { a ->
        AlertDialog(
            onDismissRequest = { removing = null },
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
                    onRemove(a.id)
                    removing = null
                    open = false
                }) { Text("Quitar", color = Vf.Danger) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar", color = Vf.Text) } },
        )
    }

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
                accounts.forEach { a ->
                    val isActive = a.id == activeId
                    XAccountRow(
                        a,
                        active = isActive,
                        onClick = if (isActive) null else ({
                            open = false
                            onSwitch(a.id)
                        }),
                        trailing = {
                            IconButton(onClick = { removing = a }) {
                                Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                            }
                        },
                    )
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
                        XAccountRow(
                            a,
                            active = false,
                            onClick = {
                                open = false
                                onSwitch(a.id)
                            },
                            trailing = {
                                IconButton(onClick = { removing = a }) {
                                    Icon(VfIcons.Trash, contentDescription = "Quitar ${a.label}", tint = Vf.Danger, modifier = Modifier.size(19.dp))
                                }
                            },
                        )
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
private fun SummonCard(tab: PlatformTab, state: HomeUiState, vm: HomeViewModel) {
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val placeholder = when (tab) {
        PlatformTab.Instagram -> "Enlace, o @usuario para ver su perfil"
        PlatformTab.Facebook -> "Enlace de vídeo, reel, foto o historia"
        PlatformTab.X -> "Enlace de un post de X (Twitter)"
        else -> "Enlace de Instagram, Facebook o X"
    }
    VfCard {
        SectionTitle("Invocar contenido")
        OutlinedTextField(
            value = state.input,
            onValueChange = vm::onInput,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(placeholder, color = Vf.TextMuted) },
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
    query: String,
    loading: Boolean,
    error: String?,
    openingId: String?,
    bulkSelected: Set<String>,
    bulkText: String?,
    emptyText: String,
    onQueryChange: (String) -> Unit,
    onSearchDirect: ((String) -> Unit)? = null,
    suggestionsFor: ((String, Set<String>) -> List<CreatorSuggestion>)? = null,
    onForgetSuggestion: ((String) -> Unit)? = null,
    onReload: () -> Unit,
    onOpen: (StoryReel) -> Unit,
    onToggleBulk: (StoryReel) -> Unit,
    onClearBulk: () -> Unit,
    onDownloadBulk: () -> Unit,
) {
    val selecting = bulkSelected.isNotEmpty()
    val filtered = remember(tray, query) { StoryFilter.filter(tray, query) }
    val visibleUsernames = remember(filtered) { filtered.mapTo(mutableSetOf()) { it.username } }
    val suggestions = suggestionsFor?.invoke(query, visibleUsernames).orEmpty()
    val directUser = remember(query, onSearchDirect) {
        if (onSearchDirect == null) null else StorySuggestions.cleanUsername(query)
    }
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
        if (tray.isNotEmpty() || onSearchDirect != null) {
            StorySearchBar(
                query = query,
                matchCount = filtered.size,
                totalCount = tray.size,
                onQueryChange = onQueryChange,
                onSubmit = {
                    if (filtered.isEmpty() && onSearchDirect != null) {
                        val exact = directUser?.let { u -> suggestions.firstOrNull { it.username.equals(u, ignoreCase = true) } }
                        val target = exact?.username ?: suggestions.singleOrNull()?.username ?: directUser
                        if (target != null) onSearchDirect(target)
                    }
                },
            )
        }
        if (suggestions.isNotEmpty() && onSearchDirect != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (query.isBlank()) "Buscadas recientemente" else "Sugerencias guardadas",
                    style = MaterialTheme.typography.labelSmall,
                    color = Vf.TextMuted,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestions, key = { "sug:${it.username.lowercase()}" }) { s ->
                        CreatorSuggestionChip(
                            suggestion = s,
                            onClick = { onSearchDirect(s.username) },
                            onRemove = if (s.removable && onForgetSuggestion != null) ({ onForgetSuggestion(s.username) }) else null,
                        )
                    }
                }
            }
        }
        when {
            error != null && tray.isEmpty() ->
                Text(error, style = MaterialTheme.typography.bodySmall, color = Vf.Danger)
            tray.isEmpty() && !loading ->
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted)
            tray.isEmpty() -> Spacer(Modifier.height(78.dp))
            filtered.isEmpty() -> {
                val showDirectButton = directUser != null && onSearchDirect != null &&
                    suggestions.none { it.username.equals(directUser, ignoreCase = true) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            suggestions.isNotEmpty() -> "No está en las ${tray.size} cuentas de la bandeja. Toca una sugerencia arriba o busca manualmente."
                            directUser != null -> "«$directUser» no aparece entre las ${tray.size} cuentas de la bandeja."
                            else -> "No hay historias de «${query.trim()}»."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Vf.TextMuted,
                    )
                    if (showDirectButton) {
                        GhostButton(
                            "Buscar historias de @$directUser",
                            onClick = { onSearchDirect!!(directUser!!) },
                            icon = VfIcons.Search,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(filtered, key = { it.userId }) { reel ->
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

@Composable
private fun CreatorSuggestionChip(
    suggestion: CreatorSuggestion,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        Modifier
            .clip(shape)
            .background(Vf.Cave)
            .border(1.dp, Vf.Jade.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = if (onRemove != null) 4.dp else 10.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(VfIcons.Search, contentDescription = null, tint = Vf.Jade, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            "@${suggestion.username}",
            style = MaterialTheme.typography.labelMedium,
            color = Vf.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            Spacer(Modifier.width(2.dp))
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VfIcons.Close, contentDescription = "Olvidar @${suggestion.username}", tint = Vf.TextDim, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun StorySearchBar(
    query: String,
    matchCount: Int,
    totalCount: Int,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit = {},
) {
    val shape = RoundedCornerShape(10.dp)
    val focus = LocalFocusManager.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(Vf.Cave)
            .border(1.dp, if (query.isNotEmpty()) Vf.Jade.copy(alpha = 0.55f) else Vf.Border, shape)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            VfIcons.Search,
            contentDescription = null,
            tint = if (query.isNotEmpty()) Vf.Jade else Vf.TextDim,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    "Buscar creador…",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = Vf.Text),
                cursorBrush = SolidColor(Vf.Jade),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focus.clearFocus()
                    onSubmit()
                }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Text(
                "$matchCount/$totalCount",
                style = MaterialTheme.typography.labelSmall,
                color = Vf.TextDim,
                modifier = Modifier.padding(end = 2.dp),
            )
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(30.dp)) {
                Icon(VfIcons.Close, contentDescription = "Limpiar búsqueda", tint = Vf.TextDim, modifier = Modifier.size(15.dp))
            }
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
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    val creatorHandle = PostCopy.creatorHandle(post.owner, post.source)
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
            if (creatorHandle != null) {
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(creatorHandle))
                    Toast.makeText(ctx, "$creatorHandle copiado", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(VfIcons.Copy, contentDescription = "Copiar $creatorHandle", tint = Vf.Jade, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = vm::clearPost) {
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
            if (post.kind == PostKind.Post) {
                val copyPayload = PostCopy.textWithCreator(post) ?: it
                Text(
                    "Copiar texto",
                    color = Vf.Jade,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(copyPayload))
                            val msg = if (creatorHandle != null) "Texto y $creatorHandle copiados" else "Texto copiado"
                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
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

/** Notificación inicial (y detalle al pulsar la alerta discreta) con actualización directa en la app. */
@Composable
private fun UpdateAvailableDialog(
    release: Release,
    installState: UpdateInstallState,
    onInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    val current = BuildConfig.VERSION_NAME.substringBefore('-')
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Vf.Lair,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SigilMark(28.dp, glow = true)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        when (installState) {
                            is UpdateInstallState.Downloading -> "Descargando actualización"
                            is UpdateInstallState.NeedsPermission -> "Permiso para instalar"
                            else -> "Nueva versión disponible"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Vf.Text,
                    )
                    Text(
                        "Valefor v${release.version} · tienes v$current",
                        style = MaterialTheme.typography.labelSmall,
                        color = Vf.Jade,
                    )
                }
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (installState) {
                    is UpdateInstallState.Downloading -> {
                        if (installState.progress >= 0f) {
                            LinearProgressIndicator(
                                progress = { installState.progress },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                color = Vf.Jade,
                                trackColor = Vf.Cave,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                color = Vf.Jade,
                                trackColor = Vf.Cave,
                            )
                        }
                        Text(
                            installState.detail ?: "Descargando…",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextDim,
                        )
                        Text(
                            "Al terminar se abrirá el instalador automáticamente para actualizar sin perder nada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextMuted,
                        )
                    }
                    is UpdateInstallState.NeedsPermission -> {
                        Text(
                            "La descarga está lista. Android pide activar una única vez «Permitir desde esta fuente» para que Valefor pueda instalar actualizaciones.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextDim,
                        )
                        Text(
                            "En cuanto concedas el permiso y vuelvas atrás, la instalación arrancará sola.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextMuted,
                        )
                    }
                    is UpdateInstallState.Error -> {
                        NoteBox(installState.message, Vf.Danger)
                        Text(
                            "Puedes reintentar aquí o abrir la descarga en el navegador.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextMuted,
                        )
                    }
                    UpdateInstallState.Idle -> {
                        release.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { notes ->
                            Text(notes, style = MaterialTheme.typography.bodySmall, color = Vf.TextDim)
                        }
                        Text(
                            if (release.hasDirectApk) {
                                "Se descarga y se instala desde la propia app, encima de la actual y sin perder tus cuentas ni tu historial."
                            } else {
                                "Se instala encima de tu versión actual sin perder tus cuentas ni tu historial."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextMuted,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (installState) {
                is UpdateInstallState.Downloading -> TextButton(onClick = onDismiss) {
                    Text("Ocultar", color = Vf.Jade)
                }
                is UpdateInstallState.NeedsPermission -> TextButton(onClick = onInstall) {
                    Text("Dar permiso", color = Vf.Jade)
                }
                is UpdateInstallState.Error -> TextButton(onClick = onInstall) {
                    Text("Reintentar", color = Vf.Jade)
                }
                UpdateInstallState.Idle -> TextButton(onClick = onInstall) {
                    Text("Actualizar", color = Vf.Jade)
                }
            }
        },
        dismissButton = {
            when (installState) {
                is UpdateInstallState.Downloading -> TextButton(onClick = onCancelDownload) {
                    Text("Cancelar", color = Vf.Danger)
                }
                is UpdateInstallState.Error -> TextButton(onClick = onOpenBrowser) {
                    Text("Navegador", color = Vf.TextDim)
                }
                else -> TextButton(onClick = onDismiss) {
                    Text("Más tarde", color = Vf.TextDim)
                }
            }
        },
    )
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No hay navegador para abrir el enlace", Toast.LENGTH_SHORT).show()
    }
}
