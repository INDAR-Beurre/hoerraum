package de.hoerraum

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.hoerraum.glass.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val ink @Composable get() = MaterialTheme.colorScheme
val type @Composable get() = MaterialTheme.typography
val Margin = 20.dp
fun Modifier.gutter() = padding(horizontal = Margin)

fun clock(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    return if (total >= 3600) String.format(Locale.GERMAN,"%d:%02d:%02d",total / 3600,total / 60 % 60,total % 60)
        else String.format(Locale.GERMAN,"%02d:%02d",total / 60,total % 60)
}

fun lengthLabel(ms: Long): String {
    val minutes = (ms + 30_000) / 60_000
    return when {
        ms <= 0 -> ""
        minutes < 1 -> "< 1 Min."
        minutes < 60 -> "$minutes Min."
        else -> (minutes / 60).toString() + " Std. " + (minutes % 60) + " Min."
    }
}

fun published(ms: Long): String {
    if (ms <= 0) return ""
    val day = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val now = LocalDate.now()
    return when (day) {
        now -> "Heute"
        now.minusDays(1) -> "Gestern"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == now.year) "d. MMM" else "d. MMM yyyy", Locale.GERMAN))
    }
}

fun fields(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString("  ·  ")

@Composable
fun Wave(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.width / 6f
        listOf(.24f, .62f, 1f, .48f, .78f, .32f).forEachIndexed { index, height ->
            val x = (index + .5f) * unit
            val h = height * (size.height - unit) / 2f
            drawLine(color, Offset(x, center.y - h), Offset(x, center.y + h), unit * .66f, StrokeCap.Round)
        }
    }
}

@Composable
fun Artwork(url: String, description: String, side: Int, radius: Int = 16, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(radius.dp)
    Box(modifier.size(side.dp).clip(shape).background(ink.primaryContainer)
        .border(1.dp, ink.onSurface.copy(alpha = .085f), shape), contentAlignment = Alignment.Center) {
        Wave(ink.primary, Modifier.fillMaxSize(.46f))
        if (url.isNotBlank()) AsyncImage(url, description, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Action(icon: ImageVector, label: String, color: Color = ink.onSurface, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.size(48.dp)) {
        Icon(icon, label, tint = color)
    }
}

@Composable
fun Section(label: String, more: String? = null, click: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = Margin, end = if (more == null) Margin else 8.dp, top = 14.dp)
        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = type.titleLarge, letterSpacing = (-.65).sp)
        if (more != null) TextButton(onClick = click) {
            Text(more, style = type.labelLarge)
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
        }
    }
}

@Composable
fun TitleRow(text: String, nav: Pages, back: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = if (back == null) Margin else 6.dp, end = 10.dp, top = 4.dp, bottom = 10.dp)
        .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) Action(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück", click = back)
        Text(text, Modifier.weight(1f), style = type.headlineLarge, letterSpacing = (-1.2).sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Action(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings }
    }
}

@Composable
fun Note(icon: ImageVector, title: String, detail: String = "", action: String? = null, click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().gutter().padding(vertical = 14.dp)
        .clip(RoundedCornerShape(24.dp)).background(ink.surfaceContainerHigh).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(28.dp), tint = ink.primary)
        Text(title, style = type.titleMedium)
        if (detail.isNotEmpty()) Text(detail, style = type.bodyMedium, color = ink.onSurfaceVariant)
        if (action != null) FilledTonalButton(onClick = click) { Text(action) }
    }
}

@Composable
fun PlayIcon(lib: Library, ep: Episode, onClick: () -> Unit) {
    val active = ep.id == lib.currentId && lib.playing
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Box(Modifier.size(38.dp).background(ink.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            if (active && lib.buffering) CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 2.dp)
            if (ep.audio.isEmpty()) Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Bei FAZ+ öffnen", tint = ink.onPrimaryContainer)
            else Icon(if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (active) "Pausieren" else "Abspielen", Modifier.size(25.dp), tint = ink.onPrimaryContainer)
        }
    }
}

@Composable
fun EpisodeRow(lib: Library, nav: Pages, ep: Episode, showArt: Boolean = true, trailing: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val current = ep.id == lib.currentId
    val position = if (current) lib.position else lib.progress(ep.id)
    Row(Modifier.fillMaxWidth().clickable { nav.info(ep) }
        .padding(start = Margin, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showArt) {
            Artwork(ep.art, ep.show, 68, 15)
            Spacer(Modifier.width(13.dp))
        }
        Column(Modifier.weight(1f).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (current && lib.playing) Wave(ink.primary, Modifier.size(16.dp))
                Text(if (showArt) ep.show else published(ep.date), style = type.labelMedium, color = ink.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
            }
            Text(ep.title, style = type.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (ep.id in lib.offline) Icon(Icons.Rounded.DownloadDone, "Heruntergeladen", Modifier.size(15.dp), ink.primary)
                if (ep.id in lib.saved) Icon(Icons.Rounded.Bookmark, "Gemerkt", Modifier.size(14.dp), ink.primary)
                val label = when {
                    ep.preview -> "Vorschau"
                    lib.done(ep.id) && !current -> "Gehört"
                    position > 1000 && ep.duration > position -> "Noch " + lengthLabel(ep.duration - position)
                    else -> lengthLabel(ep.duration)
                }
                Text(fields(if (showArt) published(ep.date) else "", label),
                    style = type.bodySmall, color = ink.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (ep.transcript.isNotEmpty()) Icon(Icons.Rounded.Subtitles, "Transkript", Modifier.size(16.dp), ink.onSurfaceVariant)
            }
        }
        if (trailing != null) trailing() else PlayIcon(lib, ep) {
            if (ep.audio.isNotBlank()) lib.toggle(ep) else openPublisher(context, lib, ep.page)
        }
    }
    HorizontalDivider(Modifier.padding(start = if (showArt) 101.dp else Margin, end = Margin), thickness = .6.dp, color = ink.outlineVariant.copy(.55f))
}

@Composable
fun ShowRow(show: Show, subtitle: String, icon: ImageVector = Icons.Rounded.ChevronRight, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).gutter().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Artwork(show.art, show.name, 58, 13)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(show.name, style = type.titleMedium)
            if (subtitle.isNotBlank()) Text(subtitle, style = type.bodySmall, color = ink.onSurfaceVariant)
        }
        Icon(icon, null, tint = ink.onSurfaceVariant)
    }
}

@Composable
fun Options(names: List<String>, selected: Int, click: (Int) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(selected) {
        if (list.layoutInfo.visibleItemsInfo.none { it.index == selected }) list.scrollToItem(selected)
    }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = Margin, vertical = 4.dp)) {
        itemsIndexed(names) { index, label ->
            val on = selected == index
            Surface(selected = on, onClick = { click(index) }, shape = CircleShape,
                color = if (on) ink.primary else ink.surfaceContainerHigh,
                contentColor = if (on) ink.onPrimary else ink.onSurfaceVariant,
                border = if (!on) BorderStroke(1.dp, ink.outlineVariant.copy(.55f)) else null) {
                Text(label, Modifier.padding(horizontal = 16.dp, vertical = 11.dp), style = type.labelLarge)
            }
        }
    }
}
