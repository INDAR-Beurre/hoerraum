package de.hoerraum

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.*
import androidx.compose.animation.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import de.hoerraum.ui.*
import de.hoerraum.glass.*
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

private val shortDate = DateTimeFormatter.ofPattern("d. MMM", Locale.GERMAN)
private val longDate = DateTimeFormatter.ofPattern("d. MMM yyyy", Locale.GERMAN)

fun published(ms: Long): String {
    if (ms <= 0) return ""
    val day = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val now = LocalDate.now()
    return when (day) {
        now -> "Heute"
        now.minusDays(1) -> "Gestern"
        else -> day.format(if (day.year == now.year) shortDate else longDate)
    }
}

fun fields(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString("  ·  ")

@Composable
fun Wave(color: Color, modifier: Modifier, playing: Boolean = false) {
    val phase = if (playing) rememberInfiniteTransition(label = "Wiedergabe").animateFloat(
        0f, 6.2831855f, infiniteRepeatable(tween(1260, easing = LinearEasing)), label = "Welle") else null
    val bars = remember { floatArrayOf(.24f, .62f, 1f, .48f, .78f, .32f) }
    Canvas(modifier) {
        val unit = size.width / 6f
        bars.forEachIndexed { index, height ->
            val x = (index + .5f) * unit
            val amplitude = if (phase == null) height else
                .57f + .28f * kotlin.math.sin(phase.value * 2f + index * 1.33f) +
                    .14f * kotlin.math.cos(phase.value * 3f - index * .8f)
            val h = amplitude * (size.height - unit) / 2f
            drawLine(color, Offset(x, center.y - h), Offset(x, center.y + h), unit * .66f, StrokeCap.Round)
        }
    }
}

@Composable
fun Artwork(url: String, description: String, side: Int, radius: Int = 16, modifier: Modifier = Modifier) {
    val shape = SmoothShape(radius.dp)
    Box(modifier.size(side.dp).clip(shape).background(ink.primaryContainer)
        .border(1.dp, ink.onSurface.copy(alpha = .085f), shape), contentAlignment = Alignment.Center) {
        Wave(ink.primary, Modifier.fillMaxSize(.46f))
        if (url.isNotBlank()) AsyncImage(url, description, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Action(icon: ImageVector, label: String, color: Color = ink.onSurface, click: () -> Unit) {
    val confirmation = rememberAcknowledgement(icon == Icons.Rounded.Bookmark)
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val settle = animateFloatAsState(if (pressed) .86f else 1f,
        spring(dampingRatio = .58f, stiffness = 540f), label = "action press")
    Box(Modifier.size(48.dp).graphicsLayer { scaleX = settle.value * confirmation; scaleY = scaleX }
        .clickable(source, null, role = Role.Button) {
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick); click()
        }, contentAlignment = Alignment.Center) { Icon(icon, label, tint = color) }
}

@Composable
fun Section(label: String, more: String? = null, click: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = Margin, end = if (more == null) Margin else 8.dp, top = 10.dp)
        .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = type.titleMedium, fontSize = 18.sp, letterSpacing = (-.4).sp)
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
        Text(text, Modifier.weight(1f), style = type.headlineMedium, letterSpacing = (-.9).sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Action(Icons.Rounded.Tune, "Einstellungen") { nav.panel = Panel.Settings }
    }
}

@Composable
fun Note(icon: ImageVector, title: String, detail: String = "", action: String? = null, click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().gutter().padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(28.dp), tint = ink.primary)
        Text(title, style = type.titleMedium)
        if (detail.isNotEmpty()) Text(detail, style = type.bodyMedium, color = ink.onSurfaceVariant)
        if (action != null) TextButton(onClick = click) { Text(action) }
    }
}

@Composable
fun PlayIcon(lib: Library, ep: Episode, onClick: () -> Unit) {
    val active = ep.id == lib.currentId && lib.playing
    val current = ep.id == lib.currentId
    val response = rememberAcknowledgement(active)
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { scaleX = response; scaleY = response }) {
            SoftIconButton(if (ep.audio.isEmpty()) Icons.Rounded.Headphones else if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (ep.audio.isEmpty()) "In Hörraum öffnen" else if (active) "Pausieren" else "Abspielen",
                style = if (current) SoftButtonStyle.Primary else SoftButtonStyle.Tonal, onClick = onClick)
        }
        if (active && lib.buffering) CircularProgressIndicator(Modifier.size(42.dp), strokeWidth = 2.dp)
    }
}

@Composable
fun EpisodeRow(lib: Library, nav: Pages, ep: Episode, showArt: Boolean = true, trailing: (@Composable () -> Unit)? = null) {
    val current = ep.id == lib.currentId
    val heard = lib.isHeard(ep.id)
    val remaining by remember(current, ep.id, ep.duration) {
        derivedStateOf {
            val ms = if (current) lib.position else lib.progress(ep.id)
            if (ms in 1001L until ep.duration) "Noch " + lengthLabel(ep.duration - ms) else null
        }
    }
    val start = episodeSwipeVisual(lib, lib.swipeStart, ep.id, ep.id in lib.saved, ep.id in lib.queue)
    val end = episodeSwipeVisual(lib, lib.swipeEnd, ep.id, ep.id in lib.saved, ep.id in lib.queue)
    SwipeRow(ep.id, lib.swipeEnabled && (start != null || end != null), start, end,
        onStart = { performEpisodeSwipe(lib, lib.swipeStart, ep) },
        onEnd = { performEpisodeSwipe(lib, lib.swipeEnd, ep) }) {
        Row(Modifier.fillMaxWidth().combinedClickable(
            onClick = { if (ep.audio.isNotBlank()) nav.listen(lib, ep) else nav.openFaz(ep.page) },
            onLongClickLabel = "Episodendetails", onLongClick = { nav.info(ep) })
            .padding(start = Margin, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showArt) {
                Artwork(ep.art.ifBlank { lib.shows.firstOrNull { it.name == ep.show }?.art.orEmpty() }, ep.show, 54, 7)
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(ep.title, style = type.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (current && lib.playing) Wave(ink.primary, Modifier.size(14.dp), playing = true)
                    if (ep.id in lib.saved) Icon(Icons.Rounded.Bookmark, "Gemerkt", Modifier.size(14.dp), ink.primary)
                    val transfer = lib.downloadProgress[ep.id]
                    val label = when {
                        transfer != null -> downloadLabel(transfer)
                        ep.id in lib.failedDownloads -> "Download fehlgeschlagen"
                        ep.preview -> "Vorschau"
                        remaining != null -> remaining.orEmpty()
                        else -> lengthLabel(ep.duration)
                    }
                    AnimatedContent(heard, transitionSpec = {
                        (fadeIn(tween(140)) + slideInVertically { it / 2 }) togetherWith
                            (fadeOut(tween(100)) + slideOutVertically { -it / 2 })
                    }, label = "Folgenstatus", modifier = Modifier.weight(1f, fill = false)) { marked ->
                        Text(fields(published(ep.date), if (marked && transfer == null && !ep.preview &&
                            ep.id !in lib.failedDownloads && !(current && lib.playing)) "Gehört" else label),
                            style = type.bodySmall, color = ink.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (ep.transcript.isNotEmpty()) Icon(Icons.Rounded.Subtitles, "Transkript", Modifier.size(16.dp), ink.onSurfaceVariant)
                }
            }
            if (trailing == null) DownloadButton(lib, ep)
            if (trailing != null) trailing() else PlayIcon(lib, ep) {
                if (ep.audio.isNotBlank()) lib.toggle(ep) else nav.openFaz(ep.page)
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = if (showArt) 87.dp else Margin, end = Margin), thickness = .6.dp, color = ink.outlineVariant.copy(.55f))
}

@Composable
internal fun episodeSwipeVisual(
    lib: Library,
    action: SwipeAction,
    id: String,
    saved: Boolean,
    queued: Boolean,
    queueAvailable: Boolean = true,
): SwipeVisual? = when (action) {
    SwipeAction.MarkHeard -> SwipeVisual("Gehört", Icons.Rounded.CheckCircle, ink.primary, ink.onPrimary)
    SwipeAction.MarkUnheard -> SwipeVisual("Ungehört", Icons.Rounded.Replay10, ink.tertiary, ink.onTertiary)
    SwipeAction.ToggleSave -> SwipeVisual(if (saved) "Entfernen" else "Merken",
        if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
        ink.secondaryContainer, ink.onSecondaryContainer)
    SwipeAction.ToggleQueue -> if (queueAvailable) SwipeVisual(if (queued) "Entfernen" else "Warteschlange",
        Icons.AutoMirrored.Rounded.PlaylistAdd, ink.surfaceContainerHighest, ink.onSurface)
        else SwipeVisual("Nur öffentlich", Icons.Rounded.Headphones, ink.surfaceContainerHighest, ink.onSurfaceVariant)
    SwipeAction.None -> null
}

internal fun performEpisodeSwipe(lib: Library, action: SwipeAction, ep: Episode) {
    when (action) {
        SwipeAction.MarkHeard -> lib.markHeard(ep.id)
        SwipeAction.MarkUnheard -> lib.markUnheard(ep.id)
        SwipeAction.ToggleSave -> {
            val wasSaved = ep.id in lib.saved
            lib.save(ep)
            lib.notice(if (wasSaved) "Aus Merkliste entfernt" else "Gemerkt")
        }
        SwipeAction.ToggleQueue -> if (ep.id == lib.currentId) lib.notice("Läuft gerade")
            else lib.enqueue(ep)
        SwipeAction.None -> Unit
    }
}

internal fun performPublisherSwipe(lib: Library, action: SwipeAction, ep: PublisherEpisode) {
    when (action) {
        SwipeAction.MarkHeard -> lib.markHeard(ep.id)
        SwipeAction.MarkUnheard -> lib.markUnheard(ep.id)
        SwipeAction.ToggleSave -> {
            val wasSaved = ep.page in lib.links
            lib.toggleLink(ep)
            lib.notice(if (wasSaved) "Aus Merkliste entfernt" else "Gemerkt")
        }
        SwipeAction.ToggleQueue -> lib.notice("Für FAZ+ nicht verfügbar")
        SwipeAction.None -> Unit
    }
}

@Composable
fun ShowRow(show: Show, subtitle: String, icon: ImageVector = Icons.Rounded.ChevronRight, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val give = animateFloatAsState(if (pressed) .978f else 1f,
        spring(dampingRatio = .75f, stiffness = 430f), label = "row press")
    Row(Modifier.fillMaxWidth().graphicsLayer { scaleX = give.value; scaleY = give.value }
        .clickable(source, null, onClick = click).gutter().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Artwork(show.art, show.name, 48, 7)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(show.name, style = type.titleMedium)
            if (subtitle.isNotBlank()) Text(subtitle, style = type.bodySmall, color = ink.onSurfaceVariant)
        }
        Icon(icon, null, tint = ink.onSurfaceVariant)
    }
}

@Composable
fun SearchField(query: String, hint: String, update: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().gutter().padding(vertical = 10.dp)) {
        LiquidSearchField(query, update, Modifier.fillMaxWidth(), hint)
    }
}

@Composable
fun Options(names: List<String>, selected: Int, click: (Int) -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    if (names.size <= 4 && density.fontScale <= 1.1f && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 360) {
        GlassSegmented(names, selected, click, Modifier.gutter().padding(vertical = 6.dp))
        return
    }
    FlowRow(Modifier.fillMaxWidth().gutter(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEachIndexed { index, label ->
            val on = selected == index
            Surface(selected = on, onClick = { click(index) }, shape = RoundedCornerShape(8.dp),
                color = if (on) ink.primaryContainer else Color.Transparent,
                contentColor = if (on) ink.onPrimaryContainer else ink.onSurfaceVariant) {
                Text(label, Modifier.padding(horizontal = 10.dp, vertical = 10.dp), style = type.labelLarge)
            }
        }
    }
}
