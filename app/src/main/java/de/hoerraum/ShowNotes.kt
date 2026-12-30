package de.hoerraum

import de.hoerraum.glass.sheetEnd
import android.graphics.Typeface
import android.text.Html
import android.text.style.BulletSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

internal val Episode.showNotes get() = notes.ifBlank { description }

private val noteTag = Regex("""(?i)</?(?:p|a|br|div|li|ul|ol|strong|em|b|i|h[1-6]|span|blockquote|img)\b[^>]*>""")
private val webAddress = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)
private val timestamp = Regex("""(?m)^[\t •–—*-]*[\[(]?(\d{1,3}:[0-5]\d(?::[0-5]\d)?)(?=[\])\s–—-]|$)""")

internal fun chapterTimes(text: String, duration: Long): List<Pair<IntRange, Long>> =
    timestamp.findAll(text).mapNotNull { match ->
        val time = match.groups[1] ?: return@mapNotNull null
        val parts = time.value.split(':')
        val millis = parts.fold(0L) { sum, part -> sum * 60 + part.toLong() } * 1000L
        if (millis >= 7 * 86_400_000L || duration > 0 && millis >= duration) null else time.range to millis
    }.toList()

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
