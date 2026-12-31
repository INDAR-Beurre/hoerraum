package de.hoerraum

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.MotionDurationScale
import de.hoerraum.motion.LocalReducedMotion
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import java.util.Locale

val ink @Composable get() = MaterialTheme.colorScheme
val type @Composable get() = MaterialTheme.typography
val Margin = 20.dp
fun Modifier.gutter() = padding(horizontal = Margin)

fun clock(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val sec = (total % 60).toInt()
    val min = ((total / 60) % 60).toInt()
    val hours = total / 3600
    if (hours == 0L) {
        return String(charArrayOf(
            ('0'.code + min / 10).toChar(),
            ('0'.code + min % 10).toChar(),
            ':',
            ('0'.code + sec / 10).toChar(),
            ('0'.code + sec % 10).toChar(),
        ))
    }
    return StringBuilder(8)
        .append(hours)
        .append(':')
        .append(('0'.code + min / 10).toChar())
        .append(('0'.code + min % 10).toChar())
        .append(':')
        .append(('0'.code + sec / 10).toChar())
        .append(('0'.code + sec % 10).toChar())
        .toString()
}

fun lengthLabel(ms: Long): String {
    val minutes = (ms + 30_000) / 60_000
    return when {
        ms <= 0 -> ""
        minutes < 1 -> tr(R.string.minutes_under_one)
        minutes < 60 -> tr(R.string.minutes, minutes)
        else -> tr(R.string.hours_minutes, minutes / 60, minutes % 60)
    }
}


private data class DateCacheKey(val epochDay: Long, val todayEpochDay: Long, val locale: Locale)
private val publishedCache = java.util.concurrent.ConcurrentHashMap<DateCacheKey, String>()

fun published(ms: Long): String {
    if (ms <= 0) return ""
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val now = LocalDate.now(zone)
    val epochDay = day.toEpochDay()
    val todayDay = now.toEpochDay()
    return when {
        epochDay == todayDay -> tr(R.string.date_today)
        epochDay == todayDay - 1L -> tr(R.string.date_yesterday)
        else -> {
            val key = DateCacheKey(epochDay, todayDay, Words.locale)
            if (publishedCache.size > 512) publishedCache.clear()
            publishedCache.getOrPut(key) { Words.date(day, day.year != now.year) }
        }
    }
}

/** The show's cover stands in for an episode without its own. */
internal fun Episode.artwork(lib: Library): String = art.ifBlank { lib.showArt(show) }

fun fields(vararg parts: String): String {
    var first: String? = null
    var sb: StringBuilder? = null
    for (part in parts) {
        if (part.isBlank()) continue
        if (first == null) {
            first = part
        } else {
            val out = sb ?: StringBuilder(first.length + part.length + 5).append(first).also { sb = it }
            out.append("  ·  ").append(part)
        }
    }
    return sb?.toString() ?: first ?: ""
}

/** False for a page that is composed but not in front: nothing on it needs to move. */
internal val LocalPageActive = compositionLocalOf<() -> Boolean> { { true } }

@Composable
fun Wave(color: Color, modifier: Modifier, playing: Boolean = false) {
    val inView = LocalPageActive.current
    val reduced = LocalReducedMotion.current
    val moving by remember(playing, inView, reduced) { derivedStateOf { playing && inView() && !reduced } }
    val phase = remember { mutableFloatStateOf(-1f) }
    // A dozen steps a second are enough for six short bars. At full rate the glass over the list would be
    // refracted anew for every frame of an hour-long episode.
    LaunchedEffect(moving) {
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (!moving || scale == 0f) { phase.floatValue = -1f; return@LaunchedEffect }
        var at = 0f
        while (true) {
            phase.floatValue = at
            kotlinx.coroutines.delay(80)
            at = (at + .4f) % 6.2831855f
        }
    }
    val bars = remember { floatArrayOf(.24f, .62f, 1f, .48f, .78f, .32f) }
    Canvas(modifier) {
        val unit = size.width / 6f
        bars.forEachIndexed { index, height ->
            val x = (index + .5f) * unit
            val now = phase.floatValue
            val amplitude = if (now < 0f) height else
                .57f + .28f * kotlin.math.sin(now * 2f + index * 1.33f) +
                    .14f * kotlin.math.cos(now * 3f - index * .8f)
            val h = amplitude * (size.height - unit) / 2f
            drawLine(color, Offset(x, center.y - h), Offset(x, center.y + h), unit * .66f, StrokeCap.Round)
        }
    }
}

/** "Lage der Nation" becomes LN: the first and the last word that carry a capital or a digit. */
internal fun initials(name: String): String {
    val words = name.split(' ', '-', '–', ':', '&', '|', '/').filter { it.isNotEmpty() && it[0].isLetterOrDigit() }
    val strong = words.filter { it[0].isUpperCase() || it[0].isDigit() }.ifEmpty { words }
    return listOfNotNull(strong.firstOrNull(), strong.drop(1).lastOrNull()).joinToString("") { it.take(1).uppercase() }
}

@Composable
fun Artwork(url: String, description: String, side: Int, radius: Int = 10, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(radius.dp)
    // A show without a picture, or with one that does not load, stands there with its letters in its own colour.
    var failed by remember(url) { mutableStateOf(url.isBlank()) }
    val named = if (failed && description.isNotBlank() && LocalCoverColours.current)
        CoverSeeds.of(nameSeed(description).toArgb(), !de.hoerraum.glass.isLightSurface()) else ink
    Box(modifier.size(side.dp).clip(shape).background(named.primaryContainer)
        .rim(1.dp, ink.onSurface.copy(alpha = .085f), shape), contentAlignment = Alignment.Center) {
        // Gone once there is a cover, or it would show through while a page fades.
        var covered by remember(url) { mutableStateOf(false) }
        if (failed && description.isNotBlank()) Text(initials(description), Modifier.clearAndSetSemantics { }, color = named.primary,
            fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (side * .4f).dp.toSp() }, maxLines = 1, softWrap = false,
            style = type.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        else if (!covered) Wave(ink.primary, Modifier.fillMaxSize(.46f))
        if (url.isNotBlank()) AsyncImage(url, description, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            onSuccess = { covered = true; failed = false }, onError = { failed = true })
        if (covered && LocalCoverColours.current) {
            val context = androidx.compose.ui.platform.LocalContext.current
            LaunchedEffect(url) { CoverSeeds.learnAhead(context, url) }
        }
    }
}

@Composable
fun Action(icon: ImageVector, label: String, color: Color = ink.onSurface, click: () -> Unit) {
    val confirmation = rememberAcknowledgement(icon == Icons.Rounded.Bookmark)
    val source = remember { MutableInteractionSource() }
    Box(Modifier.size(48.dp)
        .gives(source, .86f)
        .graphicsLayer { scaleX = confirmation.value; scaleY = scaleX }
        .clickable(source, null, role = Role.Button) {
            Haptics.play(when (icon) {
                Icons.Rounded.BookmarkBorder -> Buzz.On
                Icons.Rounded.Bookmark -> Buzz.Off
                Icons.Rounded.PlayArrow -> Buzz.Play
                Icons.Rounded.Pause -> Buzz.Pause
                else -> Buzz.Tap
            })
            click()
        }, contentAlignment = Alignment.Center) {
        val tint = fading(color, icon, tween(180))
        SwapIcon(icon, label, tint = tint)
    }
}

@Composable
fun Section(label: String, more: String? = null, count: Int? = null, click: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = Margin, end = if (more == null) Margin else 8.dp, top = 10.dp)
        .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = type.titleMedium, fontSize = 19.sp, letterSpacing = (-.4).sp)
        if (more != null) QuietButton(onClick = click) {
            Text(more, style = type.labelLarge)
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
        } else if (count != null) {
            Text(
                count.toString(),
                style = type.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = ink.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TitleRow(text: String, nav: Pages, back: (() -> Unit)? = null) {
    // The floating buttons stand in the same line. Only the room for them is kept.
    val floating = LocalFloatingChrome.current
    Row(Modifier.fillMaxWidth().padding(start = if (back == null) Margin else if (floating) 84.dp else 6.dp,
        end = if (floating) 92.dp else 10.dp, top = if (floating) 6.dp else 4.dp, bottom = 10.dp)
        .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null && !floating) Action(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.back), click = back)
        Text(text, Modifier.weight(1f), style = type.headlineMedium, letterSpacing = (-.9).sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!floating) Action(Icons.Rounded.Tune, tr(R.string.settings)) { nav.panel = Panel.Settings }
    }
}

internal fun hasLongWord(text: String, from: Int = 15): Boolean {
    var run = 0
    for (i in text.indices) {
        val c = text[i]
        if (c == ' ' || c == '-') run = 0
        else if (++run >= from) return true
    }
    return false
}

/** German titles with a word of at least [from] letters are divided where a dictionary would, not wherever the line ends. */
internal fun TextStyle.dividing(text: String, from: Int = 15) =
    if (hasLongWord(text, from)) copy(hyphens = Hyphens.Auto, localeList = LocaleList("de")) else this

@Composable
fun Note(icon: ImageVector, title: String, detail: String = "", action: String? = null, click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().gutter().padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(28.dp), tint = ink.primary)
        Text(title, style = type.titleMedium)
        if (detail.isNotEmpty()) Text(detail, style = type.bodyMedium, color = ink.onSurfaceVariant)
        if (action != null) QuietButton(onClick = click) { Text(action) }
    }
}

@Composable
fun PlayIcon(lib: Library, ep: Episode, onClick: () -> Unit) {
    val active = ep.id == lib.currentId && lib.playing
    val current = ep.id == lib.currentId
    val response = rememberAcknowledgement(active)
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { scaleX = response.value; scaleY = scaleX }) {
            CoverTheme(ep.artwork(lib), ep.show) {
                SoftIconButton(if (ep.audio.isEmpty()) Icons.Rounded.Headphones else if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (ep.audio.isEmpty()) tr(R.string.open_in_app) else if (active) tr(R.string.pause) else tr(R.string.play),
                    style = if (current) SoftButtonStyle.Primary else SoftButtonStyle.Tonal, size = 42.dp, onClick = onClick)
            }
        }
        if (current) Box(Modifier.pop(active && lib.buffering)) {
            if (active && lib.buffering) CircularProgressIndicator(Modifier.size(42.dp), strokeWidth = 2.dp)
        }
    }
}

/** Everything a row shows about its episode. A row is recomposed only when one of these changes. */
private data class RowStatus(val current: Boolean, val playing: Boolean, val saved: Boolean, val queued: Boolean,
    val heard: Boolean, val label: String)

private fun rowStatus(lib: Library, ep: Episode): RowStatus {
    val current = ep.id == lib.currentId
    val playing = current && lib.playing
    val transfer = lib.downloadProgress[ep.id]
    val failed = ep.id in lib.failedDownloads
    val left = ep.duration - if (current) lib.position else lib.progress(ep.id)
    val label = when {
        transfer != null -> downloadLabel(transfer, lib.wifiOnlyDownloads)
        failed -> tr(R.string.download_failed)
        ep.preview -> tr(R.string.preview)
        left in 1 until ep.duration - 1000 -> tr(R.string.time_left, lengthLabel(left))
        else -> lengthLabel(ep.duration)
    }
    val heard = lib.isHeard(ep.id) && transfer == null && !failed && !ep.preview && !playing
    return RowStatus(current, playing, ep.id in lib.saved, ep.id in lib.queue, heard, label)
}

@Composable
fun EpisodeRow(lib: Library, nav: Pages, ep: Episode, showArt: Boolean = true, modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null) {
    val status by remember(lib, ep) { derivedStateOf { rowStatus(lib, ep) } }
    val swipeable = lib.swipeEnabled && trailing == null
    val start = if (swipeable) episodeSwipeVisual(lib.swipeStart, status.saved, status.queued) else null
    val end = if (swipeable) episodeSwipeVisual(lib.swipeEnd, status.saved, status.queued) else null
    SwipeRow(ep.id, swipeable && (start != null || end != null), start, end,
        onStart = { performEpisodeSwipe(lib, lib.swipeStart, ep) },
        onEnd = { performEpisodeSwipe(lib, lib.swipeEnd, ep) }, modifier) {
        Row(Modifier.fillMaxWidth().combinedClickable(
            onClick = { Haptics.play(Buzz.Tap); if (ep.audio.isNotBlank()) nav.listen(lib, ep) else nav.openFaz(ep.page) },
            onLongClickLabel = tr(R.string.episode_details), onLongClick = { nav.info(ep) })
            .padding(start = Margin, end = 14.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showArt) {
                Artwork(ep.artwork(lib), ep.show, 56, 8)
                Spacer(Modifier.width(13.dp))
            }
            Column(Modifier.weight(1f).padding(end = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(ep.title, style = type.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp,
                    color = fading(if (status.current) ink.primary else ink.onSurface, status.current))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                        Appear(status.playing, 5.dp) { Wave(ink.primary, Modifier.size(14.dp), playing = true) }
                        Appear(status.saved, 5.dp) { Icon(Icons.Rounded.Bookmark, tr(R.string.now_saved), Modifier.size(14.dp), ink.primary) }
                        Swap(status.heard, Modifier.weight(1f, fill = false)) { heard ->
                            Text(fields(published(ep.date), if (heard) tr(R.string.heard) else status.label),
                                style = type.bodySmall.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (ep.transcript.isNotEmpty()) Icon(Icons.Rounded.Subtitles, tr(R.string.transcript), Modifier.size(15.dp),
                        ink.onSurfaceVariant.copy(alpha = .75f))
                }
            }
            if (trailing != null) trailing() else {
                DownloadButton(lib, ep, quiet = true)
                PlayIcon(lib, ep) { if (ep.audio.isNotBlank()) lib.toggle(ep) else nav.openFaz(ep.page) }
            }
        }
    }
}

@Composable
internal fun episodeSwipeVisual(
    action: SwipeAction,
    saved: Boolean,
    queued: Boolean,
    queueAvailable: Boolean = true,
): SwipeVisual? = when (action) {
    SwipeAction.MarkHeard -> SwipeVisual(tr(R.string.heard), Icons.Rounded.CheckCircle, ink.primary, ink.onPrimary)
    SwipeAction.MarkUnheard -> SwipeVisual(tr(R.string.unheard), Icons.Rounded.Replay10, ink.tertiary, ink.onTertiary)
    SwipeAction.ToggleSave -> SwipeVisual(if (saved) tr(R.string.remove) else tr(R.string.save_short),
        if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
        ink.secondaryContainer, ink.onSecondaryContainer)
    SwipeAction.ToggleQueue -> if (queueAvailable) SwipeVisual(if (queued) tr(R.string.remove) else tr(R.string.queue),
        Icons.AutoMirrored.Rounded.PlaylistAdd, ink.surfaceContainerHighest, ink.onSurface)
        else SwipeVisual(tr(R.string.only_public), Icons.Rounded.Headphones, ink.surfaceContainerHighest, ink.onSurfaceVariant)
    SwipeAction.None -> null
}

internal fun performEpisodeSwipe(lib: Library, action: SwipeAction, ep: Episode) {
    when (action) {
        SwipeAction.MarkHeard -> lib.markHeard(ep.id)
        SwipeAction.MarkUnheard -> lib.markUnheard(ep.id)
        SwipeAction.ToggleSave -> {
            val wasSaved = ep.id in lib.saved
            lib.save(ep)
            lib.notice(if (wasSaved) tr(R.string.now_unsaved) else tr(R.string.now_saved))
        }
        SwipeAction.ToggleQueue -> if (ep.id == lib.currentId) lib.notice(tr(R.string.is_playing))
            else {
                val queued = ep.id in lib.queue
                lib.enqueue(ep)
                lib.notice(if (queued) tr(R.string.now_unqueued) else tr(R.string.now_queued))
            }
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
            lib.notice(if (wasSaved) tr(R.string.now_unsaved) else tr(R.string.now_saved))
        }
        SwipeAction.ToggleQueue -> lib.notice(tr(R.string.plus_unavailable))
        SwipeAction.None -> Unit
    }
}

@Composable
fun ShowRow(show: Show, subtitle: String, icon: ImageVector = Icons.Rounded.ChevronRight, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().gives(source, .978f)
        .clickable(source, null, onClick = Haptics.with(action = click)).gutter().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Artwork(show.art, show.name, 48, 7)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(show.name, style = type.titleMedium)
            if (subtitle.isNotBlank()) Text(subtitle, style = type.bodySmall, color = ink.onSurfaceVariant)
        }
        SwapIcon(icon, null, tint = ink.onSurfaceVariant)
    }
}

@Composable
fun SearchField(query: String, hint: String, update: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().gutter().padding(vertical = 10.dp)) {
        LiquidSearchField(query, update, Modifier.fillMaxWidth(), hint)
    }
}

@Composable
fun Options(names: List<String>, selected: Int, inset: androidx.compose.ui.unit.Dp = Margin, click: (Int) -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    if (names.size <= 4 && density.fontScale <= 1.1f && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 360) {
        GlassSegmented(names, selected, click, Modifier.padding(horizontal = inset, vertical = 6.dp))
        return
    }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEachIndexed { index, label ->
            val on = selected == index
            val ground = fading(ink.primaryContainer.copy(alpha = if (on) 1f else 0f), on)
            val words = fading(if (on) ink.onPrimaryContainer else ink.onSurfaceVariant, on)
            Surface(selected = on, onClick = { Haptics.play(Buzz.Tap); click(index) }, shape = RoundedCornerShape(8.dp),
                color = ground, contentColor = words) {
                Text(label, Modifier.padding(horizontal = 10.dp, vertical = 10.dp), style = type.labelLarge)
            }
        }
    }
}
