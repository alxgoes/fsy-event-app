package br.com.fsyrp2.app.ui.screens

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.com.fsyrp2.app.model.InstagramPost
import br.com.fsyrp2.app.ui.components.ExternalUrlLauncher
import br.com.fsyrp2.app.ui.components.FsyButton
import br.com.fsyrp2.app.ui.components.FsyFormat
import br.com.fsyrp2.app.ui.components.FsySectionTitle
import br.com.fsyrp2.app.ui.components.FsyTextButton
import br.com.fsyrp2.app.ui.components.RemotePublicImage
import br.com.fsyrp2.app.ui.icons.FsyIcons
import br.com.fsyrp2.app.ui.theme.FsyAzul
import br.com.fsyrp2.app.ui.theme.FsyCoral
import br.com.fsyrp2.app.ui.theme.FsySunshine
import java.time.Instant

/** Anel colorido no estilo "stories", com as cores da marca FSY 2027 (o mesmo do site). */
private val StoryRing = Brush.linearGradient(listOf(FsySunshine, FsyCoral, FsyAzul))
private val FollowButton = Brush.horizontalGradient(listOf(Color(0xFFE11D48), Color(0xFFBE185D)))

/** Perfil de quem publicou (o feed pode vir de outra conta da sessão); cai no perfil oficial. */
private fun profileOf(posts: List<InstagramPost>): Pair<String, String> {
    val handle = posts.firstOrNull { Regex("^[A-Za-z0-9._]{1,30}$").matches(it.authorHandle) }?.authorHandle
    return if (handle != null) handle to "https://www.instagram.com/$handle/" else InstagramPost.OFFICIAL_HANDLE to InstagramPost.OFFICIAL_URL
}

@Composable
private fun FsyProfileBadge(size: Int) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(StoryRing)
            .padding(2.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(2.dp)
            .clip(CircleShape)
            .background(Color(0xFF0B1220)),
        contentAlignment = Alignment.Center,
    ) {
        Text("FSY", color = FsySunshine, fontWeight = FontWeight.Black, fontSize = (size / 4.2f).sp, maxLines = 1)
    }
}

/** Publicação inteira, sem sair do app: imagem, legenda completa e link para o original. */
@Composable
private fun InstagramPostDialog(post: InstagramPost, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Column(Modifier.padding(bottom = 12.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    FsyProfileBadge(36)
                    Text(
                        "@${post.authorHandle}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 10.dp).weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FsyTextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Fechar") }
                }
                RemotePublicImage(
                    url = post.imageUrl,
                    contentDescription = "Publicação de @${post.authorHandle}",
                    contentScale = ContentScale.Fit,
                    maxDimensionPx = 1080,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Text(
                    text = post.caption.ifBlank { "Publicação sem legenda." },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
                FsyButton(
                    onClick = { ExternalUrlLauncher.openExternalUrl(context, post.permalink.ifBlank { InstagramPost.OFFICIAL_URL }) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
                ) {
                    Icon(FsyIcons.ExternalLink, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Abrir no Instagram")
                }
            }
        }
    }
}

/**
 * Fila de "stories" no topo do Início: o perfil e as publicações mais recentes.
 * Cada bolinha abre a publicação inteira.
 */
@Composable
fun InstagramStoriesRow(posts: List<InstagramPost>, now: Instant, modifier: Modifier = Modifier) {
    if (posts.isEmpty()) return
    val context = LocalContext.current
    val (handle, profileUrl) = remember(posts) { profileOf(posts) }
    var open by remember { mutableStateOf<InstagramPost?>(null) }
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(end = 8.dp),
    ) {
        item(key = "perfil") {
            StoryBubble(label = "Seguir", description = "Seguir @$handle no Instagram", onClick = { ExternalUrlLauncher.openExternalUrl(context, profileUrl) }) {
                FsyProfileBadge(68)
            }
        }
        items(posts.take(12), key = { it.id }) { post ->
            StoryBubble(
                label = FsyFormat.relative(post.publishedAt, now) ?: "Novo",
                description = "Abrir publicação de @${post.authorHandle}",
                onClick = { open = post },
            ) {
                Box(
                    modifier = Modifier.size(68.dp).clip(CircleShape).background(StoryRing).padding(3.dp)
                        .clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(2.dp),
                ) {
                    RemotePublicImage(
                        url = post.imageUrl,
                        contentDescription = null,
                        maxDimensionPx = 240,
                        modifier = Modifier.size(58.dp).clip(CircleShape),
                    )
                }
            }
        }
    }
    open?.let { InstagramPostDialog(it) { open = null } }
}

@Composable
private fun StoryBubble(label: String, description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        content()
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Carrossel de publicações no Início, com cara de rede social (o mesmo do site). */
@Composable
fun InstagramFeedSection(posts: List<InstagramPost>, now: Instant, modifier: Modifier = Modifier) {
    if (posts.isEmpty()) return
    val context = LocalContext.current
    val (handle, profileUrl) = remember(posts) { profileOf(posts) }
    var open by remember { mutableStateOf<InstagramPost?>(null) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FsySectionTitle("No Instagram") {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(FollowButton)
                    .clickable(role = Role.Button, onClickLabel = "Seguir @$handle no Instagram") { ExternalUrlLauncher.openExternalUrl(context, profileUrl) }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Seguir", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 8.dp)) {
            items(posts.take(8), key = { it.id }) { post ->
                FeedCard(post = post, now = now, onOpen = { open = post }, onExternal = { ExternalUrlLauncher.openExternalUrl(context, post.permalink.ifBlank { profileUrl }) })
            }
        }
    }
    open?.let { InstagramPostDialog(it) { open = null } }
}

@Composable
private fun FeedCard(post: InstagramPost, now: Instant, onOpen: () -> Unit, onExternal: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.width(272.dp),
    ) {
        Column {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FsyProfileBadge(36)
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text("@${post.authorHandle}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FsyFormat.relative(post.publishedAt, now)?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Box(Modifier.clickable(role = Role.Button, onClickLabel = "Ampliar publicação", onClick = onOpen)) {
                RemotePublicImage(
                    url = post.imageUrl,
                    contentDescription = "Publicação de @${post.authorHandle}",
                    maxDimensionPx = 720,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
                if (post.mediaType != "IMAGE") {
                    Box(
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(32.dp).clip(CircleShape).background(Color(0x8C0F172A)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (post.mediaType == "VIDEO") FsyIcons.Play else FsyIcons.Images,
                            contentDescription = if (post.mediaType == "VIDEO") "Vídeo" else "Várias fotos",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Curtir no Instagram", onClick = onExternal), contentAlignment = Alignment.Center) {
                    Icon(FsyIcons.Heart, contentDescription = "Curtir no Instagram", modifier = Modifier.size(24.dp))
                }
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Comentar no Instagram", onClick = onExternal), contentAlignment = Alignment.Center) {
                    Icon(FsyIcons.MessageCircle, contentDescription = "Comentar no Instagram", modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.weight(1f))
                FsyTextButton(onClick = onExternal, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Abrir")
                    Spacer(Modifier.width(4.dp))
                    Icon(FsyIcons.ExternalLink, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(post.authorHandle) }
                    append(" ")
                    append(post.caption.ifBlank { "Publicação sem legenda." }.replace('\n', ' '))
                },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp),
            )
        }
    }
}
