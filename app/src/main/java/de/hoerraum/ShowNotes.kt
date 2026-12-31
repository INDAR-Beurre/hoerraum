package de.hoerraum

import de.hoerraum.glass.sheetEnd
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import de.hoerraum.ui.fading
import android.graphics.Typeface
import android.text.Html
import android.text.style.BulletSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val Episode.showNotes get() = notes.ifBlank { description }

internal data class Chapter(val startMs: Long, val title: String)

private val noteTag = Regex("""(?i)</?(?:p|a|br|div|li|ul|ol|strong|em|b|i|h[1-6]|span|blockquote|img)\b[^>]*>""")
private val htmlBreak = Regex("""(?i)</?(?:br|p|div|li|tr|h[1-6])\b[^>]*>""")
private val htmlTag = Regex("""<[^>]+>""")
private val htmlEntity = Regex("""&(?:#(\d+)|#x([0-9a-fA-F]+)|([a-zA-Z]+));""")
private val webAddress = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)
private val timestamp = Regex("""(?m)^[\t •–—*-]*[\[(]?(\d{1,3}:[0-5]\d(?::[0-5]\d)?)(?=[\])\s–—-]|:(?!\d)|$)""")
private val chapterLeading = Regex("""^[\]\)\s–—\-:|•·]+""")

private fun parseTimestampMs(raw: String, duration: Long): Long? {
    val parts = raw.split(':')
    val millis = parts.fold(0L) { sum, part -> sum * 60 + part.toLong() } * 1000L
    return millis.takeUnless { it >= 7 * 86_400_000L || duration > 0 && it >= duration }
}

internal fun plainNotes(raw: String): String {
    if ('<' !in raw || !noteTag.containsMatchIn(raw)) return raw
    val stripped = htmlTag.replace(htmlBreak.replace(raw, "\n"), "")
    if ('&' !in stripped) return stripped
    return htmlEntity.replace(stripped) { m ->
        m.groups[1]?.value?.toIntOrNull()?.let { runCatching { String(Character.toChars(it)) }.getOrNull() }
            ?: m.groups[2]?.value?.toIntOrNull(16)?.let { runCatching { String(Character.toChars(it)) }.getOrNull() }
            ?: when (m.groups[3]?.value) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                "ndash" -> "–"
                "mdash" -> "—"
                else -> m.value
            }
    }
}

internal fun chapterTimes(text: String, duration: Long): List<Pair<IntRange, Long>> =
    timestamp.findAll(text).mapNotNull { match ->
        val time = match.groups[1] ?: return@mapNotNull null
        val millis = parseTimestampMs(time.value, duration) ?: return@mapNotNull null
        time.range to millis
    }.toList()

/** Extracts titled chapter markers from plain or HTML show notes, sorted by start time. */
internal fun parseChapters(raw: String, duration: Long): List<Chapter> {
    if (raw.isBlank()) return emptyList()
    val text = plainNotes(raw)
    val found = mutableListOf<Chapter>()
    for (line in text.lineSequence()) {
        val match = timestamp.find(line) ?: continue
        val time = match.groups[1] ?: continue
        val millis = parseTimestampMs(time.value, duration) ?: continue
        val title = line.substring(time.range.last + 1).replaceFirst(chapterLeading, "").trim()
        if (title.isNotEmpty()) found += Chapter(millis, title)
    }
    return found.sortedBy { it.startMs }.distinctBy { it.startMs }
}

/** The active chapter at [positionMs], or null before the first chapter. */
internal fun currentChapter(chapters: List<Chapter>, positionMs: Long): Chapter? {
    if (chapters.isEmpty() || positionMs < chapters[0].startMs) return null
    val index = chapters.binarySearchBy(positionMs) { it.startMs }
    val resolved = if (index >= 0) index else -index - 2
    return chapters.getOrNull(resolved)
}

/** Convert publisher text locally. No WebView, remote images, scripts, or arbitrary intent links. */
internal fun formattedNotes(raw: String, duration: Long, color: Color, open: (String) -> Unit,
                            seek: ((Long) -> Unit)?): AnnotatedString {
    val source = android.text.SpannableStringBuilder(
        if (noteTag.containsMatchIn(raw)) Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT) else raw
    )
    val bullets = source.getSpans(0, source.length, BulletSpan::class.java)
    bullets.map { source.getSpanStart(it) }.distinct().sortedDescending().forEach { source.insert(it, "• ") }
    val text = source.toString().trimEnd().replace('\ufffc', ' ')
    val styles = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        append(text)
        for (span in source.getSpans(0, source.length, StyleSpan::class.java)) {
            val start = source.getSpanStart(span)
            val end = source.getSpanEnd(span).coerceAtMost(text.length)
            if (start >= end) continue
            addStyle(SpanStyle(
                fontWeight = if (span.style and Typeface.BOLD != 0) FontWeight.Bold else null,
                fontStyle = if (span.style and Typeface.ITALIC != 0) FontStyle.Italic else null
            ), start, end)
        }
        val occupied = mutableListOf<IntRange>()
        fun link(value: String, range: IntRange) {
            if (rssUrl(value).isEmpty() || range.isEmpty() || occupied.any { range.first <= it.last && it.first <= range.last }) return
            occupied += range
            addLink(LinkAnnotation.Url(value, styles) { open(value) }, range.first, range.last + 1)
        }
        if (seek != null) for ((range, ms) in chapterTimes(text, duration)) {
            occupied += range
            addLink(LinkAnnotation.Clickable("chapter-$ms", styles) { seek(ms) }, range.first, range.last + 1)
        }
        for (anchor in source.getSpans(0, source.length, URLSpan::class.java)) {
            link(anchor.url, source.getSpanStart(anchor) until source.getSpanEnd(anchor).coerceAtMost(text.length))
        }
        for (match in webAddress.findAll(text)) {
            val url = match.value.trimEnd('.', ',', ';', ':', '!', ')', ']', '»')
            link(url, match.range.first until match.range.first + url.length)
        }
    }
}

@Composable
internal fun ShowNotes(lib: Library, ep: Episode, seek: ((Long) -> Unit)?) {
    val uri = LocalUriHandler.current
    val accent = ink.primary
    val currentSeek by rememberUpdatedState(seek)
    val notes = remember(ep, accent, uri, seek != null) {
        formattedNotes(ep.showNotes, ep.duration, accent, { url ->
            try { uri.openUri(url) }
            catch (_: IllegalArgumentException) { lib.notice(tr(R.string.link_failed)) }
            catch (_: SecurityException) { lib.notice(tr(R.string.link_failed)) }
        }, if (seek == null) null else { time -> currentSeek?.invoke(time) })
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).gutter().sheetEnd(30.dp)) {
        Text(ep.title, style = type.titleLarge, modifier = Modifier.padding(bottom = 16.dp))
        SelectionContainer { Text(notes, style = type.bodyLarge) }
    }
}

@Composable
internal fun ChaptersPanel(chapters: List<Chapter>, position: () -> Long, seek: (Long) -> Unit) {
    val list = rememberLazyListState()
    val now by rememberUpdatedState(position)
    val activeStart by remember(chapters) { derivedStateOf { currentChapter(chapters, now())?.startMs } }
    LaunchedEffect(chapters) {
        val index = chapters.indexOfFirst { it.startMs == activeStart }
        if (index > 0) list.scrollToItem((index - 1).coerceAtLeast(0))
    }
    val reduced = LocalReducedMotion.current
    LazyColumn(Modifier.fillMaxWidth(), state = list, contentPadding = sheetEnd(16.dp)) {
        items(chapters, key = { it.startMs }) { chapter ->
            val active = chapter.startMs == activeStart
            val lit = animateFloatAsState(if (active) 1f else 0f, tween(if (active) 220 else 320), label = "Kapitel")
            val ground = ink.primaryContainer
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(10.dp))
                    .drawBehind {
                        val alpha = if (reduced) (if (active) 1f else 0f) else lit.value
                        if (alpha > 0f) drawRect(ground, alpha = alpha)
                    }
                    .clickable { Haptics.play(Buzz.Tap); seek(chapter.startMs) }
                    .padding(horizontal = 10.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    clock(chapter.startMs),
                    color = ink.primary,
                    style = type.labelMedium.copy(fontFeatureSettings = "tnum"),
                )
                Text(
                    chapter.title,
                    Modifier.weight(1f),
                    style = type.bodyMedium,
                    color = fading(if (active) ink.onPrimaryContainer else ink.onSurface, active, tween(220)),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
