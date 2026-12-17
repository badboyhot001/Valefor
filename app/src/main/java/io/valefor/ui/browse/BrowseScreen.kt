@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.valefor.ui.browse

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.valefor.data.IgPost
import io.valefor.data.PostCopy
import io.valefor.ui.components.Avatar
import io.valefor.ui.components.GhostButton
import io.valefor.ui.components.NoteBox
import io.valefor.ui.components.PrimaryButton
import io.valefor.ui.components.SectionTitle
import io.valefor.ui.components.SigilMark
import io.valefor.ui.components.VfCard
import io.valefor.ui.components.VfIcons
import io.valefor.ui.components.VfTopBar
import io.valefor.ui.components.valeforBackdrop
import io.valefor.ui.theme.Vf

/**
 * Perfil de una cuenta o tus guardados: cuadrícula de publicaciones. Tocar marca; mantener pulsado abre la
 * publicación para elegir archivos sueltos.
 */
@Composable
fun BrowseScreen(
    vm: BrowseViewModel,
    hasStories: (String) -> Boolean,
    onStories: (String) -> Unit,
    onOpenPost: (IgPost) -> Unit,
    onBack: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val title = when (state.mode) {
        BrowseMode.Saved -> "Tus guardados"
        BrowseMode.Profile -> state.username?.let { "@$it" } ?: "Perfil"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().valeforBackdrop(),
        containerColor = Color.Transparent,
        topBar = { Box(Modifier.background(Vf.Obsidian)) { VfTopBar(title, onBack) } },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(data, shape = RoundedCornerShape(12.dp), containerColor = Vf.Cave, contentColor = Vf.Text, actionColor = Vf.Jade)
            }
        },
        bottomBar = {
            if (state.selected.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Vf.Obsidian.copy(alpha = 0.96f))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GhostButton("Cancelar", onClick = { vm.selectAll(false) }, icon = VfIcons.Close, modifier = Modifier.weight(1f))
                    PrimaryButton(
                        "Descargar ${state.selected.size}",
                        onClick = vm::downloadSelected,
                        icon = VfIcons.Download,
                        modifier = Modifier.weight(1.5f),
                    )
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = pad.calculateTopPadding() + 4.dp,
                bottom = pad.calculateBottomPadding() + 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (state.mode) {
                        BrowseMode.Profile -> ProfileHeader(state, vm, hasStories, onStories)
                        BrowseMode.Saved -> SavedHeader()
                    }
                    state.error?.let { NoteBox(it, Vf.Danger) }
                    if (state.posts.isNotEmpty()) SelectionRow(state, vm)
                }
            }
            when {
                state.loading -> item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(32.dp), color = Vf.Jade, strokeWidth = 3.dp)
                    }
                }
                state.posts.isEmpty() && state.error == null -> item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    EmptyGrid(
                        when {
                            state.mode == BrowseMode.Saved -> "No tienes publicaciones guardadas en esta cuenta."
                            state.user?.isPrivate == true -> "Cuenta privada. Si la sigues con esta cuenta, aquí verás sus publicaciones."
                            else -> "Esta cuenta no tiene publicaciones visibles."
                        },
                    )
                }
                else -> items(state.posts, key = { it.shortcode }) { post ->
                    PostTile(
                        post = post,
                        selected = post.shortcode in state.selected,
                        mark = state.marks[post.shortcode],
                        isNew = state.newSince > 0 && post.takenAt > state.newSince,
                        onClick = { vm.toggle(post) },
                        onLongClick = { onOpenPost(post) },
                    )
                }
            }
            if (!state.loading && state.posts.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "foot") {
                    Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        when {
                            state.mode == BrowseMode.Saved && state.nextMaxId != null ->
                                GhostButton(
                                    if (state.loadingMore) "Cargando…" else "Cargar más",
                                    onClick = vm::loadMore,
                                    enabled = !state.loadingMore,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            state.mode == BrowseMode.Profile -> Text(
                                "Instagram solo enseña fuera de su app las 12 publicaciones más recientes de un perfil.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Vf.TextMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Toca para marcar · mantén pulsado para elegir fotos sueltas",
                            style = MaterialTheme.typography.bodySmall,
                            color = Vf.TextMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(state: BrowseUiState, vm: BrowseViewModel, hasStories: (String) -> Boolean, onStories: (String) -> Unit) {
    val user = state.user
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val handle = PostCopy.creatorHandle(user?.username ?: state.username)
    VfCard(accent = state.favorite) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(user?.picUrl, 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "@${user?.username ?: state.username.orEmpty()}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Vf.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                user?.fullName?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Vf.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (user?.isPrivate == true) {
                    Text("Cuenta privada", style = MaterialTheme.typography.labelMedium, color = Vf.Bronze)
                }
            }
            if (handle != null) {
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(handle))
                    Toast.makeText(context, "$handle copiado", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(VfIcons.Copy, contentDescription = "Copiar $handle", tint = Vf.Jade, modifier = Modifier.size(19.dp))
                }
            }
            if (!state.loading) {
                IconButton(onClick = vm::reload) {
                    Icon(VfIcons.Refresh, contentDescription = "Recargar", tint = Vf.TextDim, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (user != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(
                    if (state.favorite) "En favoritos" else "Favorito",
                    onClick = vm::toggleFavorite,
                    icon = if (state.favorite) VfIcons.StarFilled else VfIcons.Star,
                    modifier = Modifier.weight(1f),
                )
                if (hasStories(user.username)) {
                    PrimaryButton("Historias", onClick = { onStories(user.username) }, icon = VfIcons.Play, modifier = Modifier.weight(1f))
                } else {
                    GhostButton("Historias", onClick = { onStories(user.username) }, icon = VfIcons.Play, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SavedHeader() {
    VfCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(VfIcons.Bookmark, contentDescription = null, tint = Vf.Bronze, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                SectionTitle("Guardados de Instagram")
                Text(
                    "Lo que guardaste con esta cuenta, de lo más reciente a lo más antiguo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Vf.TextDim,
                )
            }
        }
    }
}

@Composable
private fun SelectionRow(state: BrowseUiState, vm: BrowseViewModel) {
    val pending = state.posts.count { state.marks[it.shortcode] != PostMark.Done }
    val all = state.selected.isNotEmpty() && state.selected.size >= pending
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${state.posts.size} publicaciones" + if (pending < state.posts.size) " · ${state.posts.size - pending} ya en el botín" else "",
            style = MaterialTheme.typography.labelMedium,
            color = Vf.TextDim,
            modifier = Modifier.weight(1f),
        )
        if (pending > 0) {
            Text(
                if (all) "Quitar selección" else "Marcar las que faltan",
                color = Vf.Jade,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { vm.selectAll(!all) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun PostTile(post: IgPost, selected: Boolean, mark: PostMark?, isNew: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val first = post.items.first()
    Box(
        Modifier
            .aspectRatio(4f / 5f)
            .clip(shape)
            .background(Vf.Cave)
            .border(if (selected) 2.dp else 1.dp, if (selected) Vf.Jade else Vf.Border, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        AsyncImage(model = first.thumbUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())

        if (isNew) {
            Text(
                "NUEVO",
                style = MaterialTheme.typography.labelSmall,
                color = Vf.OnJade,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Vf.Bronze)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }

        // Selección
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

        // Tipo y antigüedad
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                post.items.size > 1 -> {
                    Icon(VfIcons.Stack, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("${post.items.size}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
                first.isVideo -> Icon(VfIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(age(post.takenAt), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }

        when (mark) {
            PostMark.Queued -> Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Text("En cola", style = MaterialTheme.typography.labelMedium, color = Vf.TextDim)
            }
            PostMark.Downloading -> Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = Vf.Jade, strokeWidth = 3.dp)
            }
            PostMark.Done -> Box(
                Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Vf.Jade.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(VfIcons.Check, contentDescription = "Ya en el botín", tint = Vf.OnJade, modifier = Modifier.size(18.dp))
            }
            PostMark.Failed -> Box(Modifier.matchParentSize().background(Vf.Danger.copy(alpha = 0.30f)), contentAlignment = Alignment.Center) {
                Text("Falló", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
            null -> Unit
        }
    }
}

@Composable
private fun EmptyGrid(text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SigilMark(56.dp, alpha = 0.28f)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Vf.TextMuted, textAlign = TextAlign.Center)
    }
}

/** "3 h", "5 d", "12 sem" desde la fecha de publicación (segundos Unix). */
private fun age(seconds: Long): String {
    if (seconds <= 0) return ""
    val min = ((System.currentTimeMillis() / 1000 - seconds) / 60).coerceAtLeast(0)
    return when {
        min < 60 -> "${min} min"
        min < 60 * 24 -> "${min / 60} h"
        min < 60 * 24 * 14 -> "${min / (60 * 24)} d"
        min < 60 * 24 * 365 -> "${min / (60 * 24 * 7)} sem"
        else -> "${min / (60 * 24 * 365)} a"
    }
}
