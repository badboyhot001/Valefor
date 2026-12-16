package io.valefor.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import io.valefor.data.Account
import io.valefor.data.FbAccount
import io.valefor.data.XAccount
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.valefor.ui.theme.Vf

/** Fondo obsidiana con un resplandor jade arriba a la izquierda. */
fun Modifier.valeforBackdrop(): Modifier = drawBehind {
    drawRect(Vf.Obsidian)
    val c = Offset(size.width * 0.15f, -size.width * 0.15f)
    drawCircle(
        brush = Brush.radialGradient(listOf(Vf.Jade.copy(alpha = 0.14f), Color.Transparent), center = c, radius = size.width * 1.05f),
        radius = size.width * 1.05f,
        center = c,
    )
}

@Composable
fun SigilMark(markSize: Dp, modifier: Modifier = Modifier, alpha: Float = 1f, glow: Boolean = false) {
    Box(
        modifier
            .size(markSize)
            .then(
                if (glow) {
                    Modifier.drawBehind {
                        val r = this.size.minDimension * 0.75f
                        drawCircle(Brush.radialGradient(listOf(Vf.Jade.copy(alpha = 0.30f), Color.Transparent), center = center, radius = r), radius = r)
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(VfIcons.Sigil, contentDescription = null, modifier = Modifier.fillMaxSize().alpha(alpha))
    }
}

@Composable
fun VersionBadge(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Vf.TextDim,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Vf.Cave)
            .border(1.dp, Vf.Border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun VfCard(modifier: Modifier = Modifier, accent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Vf.Lair)
            .border(1.dp, if (accent) Vf.Jade.copy(alpha = 0.45f) else Vf.Border, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Vf.Bronze, modifier = modifier)
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    val active = enabled && !loading
    val bg = if (enabled) Brush.horizontalGradient(listOf(Vf.Jade, Vf.Cyan)) else SolidColor(Vf.Cave)
    val fg = if (enabled) Vf.OnJade else Vf.TextMuted
    Row(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(bg)
            .clickable(enabled = active, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(12.dp)
    val fg = when {
        !enabled -> Vf.TextMuted
        danger -> Vf.Danger
        else -> Vf.Text
    }
    Row(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(if (danger) Vf.Danger.copy(alpha = 0.08f) else Vf.Cave)
            .border(1.dp, if (danger) Vf.Danger.copy(alpha = 0.35f) else Vf.Border, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(8.dp)
            .drawBehind {
                drawCircle(color.copy(alpha = 0.25f), radius = size.minDimension)
                drawCircle(color)
            },
    )
}

@Composable
fun NoteBox(text: String, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.30f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
fun Avatar(url: String?, avatarSize: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(avatarSize)
            .clip(CircleShape)
            .background(Vf.Cave)
            .border(1.5.dp, Vf.Jade.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Image(VfIcons.Sigil, contentDescription = null, modifier = Modifier.fillMaxSize(0.72f))
        }
    }
}

@Composable
fun VfTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(60.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(VfIcons.Back, contentDescription = "Volver", tint = Vf.Text, modifier = Modifier.size(22.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, color = Vf.Text)
    }
}

/** Una cuenta vinculada: foto, @usuario y nombre. [active] la marca con el punto verde. */
@Composable
fun AccountRow(
    account: Account,
    active: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) Vf.Jade.copy(alpha = 0.07f) else Vf.Cave.copy(alpha = 0.5f))
            .border(1.dp, if (active) Vf.Jade.copy(alpha = 0.35f) else Vf.Border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(account.picUrl, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(account.label, style = MaterialTheme.typography.titleSmall, color = Vf.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when {
                active -> "En uso"
                !account.hasSession -> "Sesión caducada · vuelve a entrar"
                else -> account.fullName?.takeIf { account.username != null } ?: "Toca para usarla"
            }
            Text(sub, style = MaterialTheme.typography.bodySmall, color = if (active) Vf.Jade else Vf.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (active) StatusDot(Vf.Success, Modifier.padding(horizontal = 8.dp))
        trailing?.invoke()
    }
}

/** Una cuenta de Facebook guardada, igual que [AccountRow]. */
@Composable
fun FbAccountRow(
    account: FbAccount,
    active: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) Vf.Jade.copy(alpha = 0.07f) else Vf.Cave.copy(alpha = 0.5f))
            .border(1.dp, if (active) Vf.Jade.copy(alpha = 0.35f) else Vf.Border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(account.picUrl, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(account.label, style = MaterialTheme.typography.titleSmall, color = Vf.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when {
                active -> "En uso"
                !account.hasSession -> "Sesión caducada · vuelve a entrar"
                else -> "Toca para usarla"
            }
            Text(sub, style = MaterialTheme.typography.bodySmall, color = if (active) Vf.Jade else Vf.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (active) StatusDot(Vf.Success, Modifier.padding(horizontal = 8.dp))
        trailing?.invoke()
    }
}

/** Una cuenta de X (Twitter) guardada, igual que [AccountRow] y [FbAccountRow]. */
@Composable
fun XAccountRow(
    account: XAccount,
    active: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) Vf.Jade.copy(alpha = 0.07f) else Vf.Cave.copy(alpha = 0.5f))
            .border(1.dp, if (active) Vf.Jade.copy(alpha = 0.35f) else Vf.Border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(account.picUrl, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(account.label, style = MaterialTheme.typography.titleSmall, color = Vf.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when {
                active -> "En uso"
                !account.hasSession -> "Sesión caducada · vuelve a entrar"
                else -> account.fullName?.takeIf { account.username != null } ?: "Toca para usarla"
            }
            Text(sub, style = MaterialTheme.typography.bodySmall, color = if (active) Vf.Jade else Vf.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (active) StatusDot(Vf.Success, Modifier.padding(horizontal = 8.dp))
        trailing?.invoke()
    }
}
