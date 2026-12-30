package de.hoerraum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.CancellationException

private val speakerPrefix = Regex("""^Speaker\s+(\d+):\s*(?=\S)""", RegexOption.IGNORE_CASE)

// Keep the cached WebVTT intact. Only the reader hides machine labels.
internal fun readableCaptions(cues: List<Caption>): List<Caption> {
    val speakers = cues.map { speakerPrefix.find(it.text)?.groupValues?.get(1) }
    val multiple = speakers.filterNotNull().distinct().size > 1
    return cues.mapIndexed { index, cue ->
        val speaker = speakers[index] ?: return@mapIndexed cue
        val label = if (multiple && speakers.getOrNull(index - 1) != speaker)
            "Stimme " + (speaker.toIntOrNull()?.takeIf { it < Int.MAX_VALUE }?.plus(1) ?: speaker) + " · " else ""
        cue.copy(text = label + cue.text.replaceFirst(speakerPrefix, ""))
    }
}

// A show landing page alone never identifies a particular recording.
private val punctuation = Regex("""[^\p{L}\p{N}]+""")
private fun titleKey(value: String) = value.lowercase().replace(punctuation, " ").trim()

private class Edition(val episode: Episode) {
    val link = publisherLink(episode.page)
    val title by lazy(LazyThreadSafetyMode.PUBLICATION) { titleKey(episode.title) }
    val ownArticle by lazy(LazyThreadSafetyMode.PUBLICATION) { isPodcastArticle(link.orEmpty()) }
}

private class Editions(val feed: List<Episode>) {
    val shows = feed.filter { it.page.isNotEmpty() && !it.local && !it.preview }.groupBy { it.show }
        .mapValues { (_, episodes) -> lazy(LazyThreadSafetyMode.PUBLICATION) { episodes.map(::Edition) } }
}

// Every FAZ+ row asks while the list scrolls, always about the same immutable catalogue.
@Volatile private var editions = Editions(emptyList())

internal fun matchingFeedEpisode(episode: PublisherEpisode, feed: List<Episode>): Episode? {
    if (!isPodcastArticle(episode.page)) return null
    val known = editions.takeIf { it.feed === feed } ?: Editions(feed).also { editions = it }
    val candidates = known.shows[episode.show]?.value ?: return null
    val linked = candidates.filter { it.link == episode.page }
    if (linked.isNotEmpty()) return linked.singleOrNull()?.episode
    val key = titleKey(episode.title)
    if (key.length < 12) return null
    return candidates.singleOrNull { it.title == key && !it.ownArticle }?.episode
}

internal fun matchingTranscript(episode: PublisherEpisode, feed: List<Episode>) =
    matchingFeedEpisode(episode, feed)?.takeIf { it.transcript.httpsOn("podigee-cdn.net").isNotEmpty() }

@Composable
fun PublisherTranscript(lib: Library, ep: Episode, position: Long, seek: (Long) -> Unit,
    session: PublisherSession? = null) {
    var captions by remember(ep.id) { mutableStateOf<List<Caption>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    LaunchedEffect(ep.id, attempt) {
        captions = null
        captions = try { lib.captions(ep) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
    }
    val all = remember(captions) { readableCaptions(captions.orEmpty()) }
    val rows = remember(all, query) { if (query.isBlank()) all else all.filter { it.text.contains(query.trim(), true) } }
    val current = rows.binarySearchBy(position) { it.start }.let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }
    LaunchedEffect(rows) {
        if (rows.isNotEmpty()) list.scrollToItem(if (query.isBlank()) current else 0)
    }
    // The text follows the voice until it is scrolled by hand. The locate button takes it up again.
    var follow by remember(ep.id) { mutableStateOf(true) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) follow = false }
    LaunchedEffect(current, follow) {
        if (follow && query.isBlank() && rows.isNotEmpty() && !list.isScrollInProgress) {
            list.animateScrollToItem(current, -list.layoutInfo.viewportSize.height / 4)
        }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically) {
            Text(ep.show, Modifier.weight(1f), style = type.titleMedium, maxLines = 1)
            if (session == null) PlayIcon(lib, ep) { lib.toggle(ep) }
            else Action(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (session.playing) "Pausieren" else "Abspielen") { session.request(!session.playing) }
            Action(Icons.Rounded.MyLocation, "Zur aktuellen Stelle") {
                focus.clearFocus()
                query = ""
                follow = true
            }
        }
        when {
            captions == null -> LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(vertical = 30.dp))
            all.isEmpty() -> Note(Icons.Rounded.CloudOff, "Transkript nicht verfügbar", "Verbindung prüfen und erneut versuchen.",
                "Erneut laden") { attempt++ }
            else -> {
                SearchField(query, "Im Text suchen") { query = it }
                if (rows.isEmpty()) Text("Keine Treffer", Modifier.gutter())
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                    items(rows) { cue ->
                        val active = position in cue.start until cue.end
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (active) ink.primaryContainer else Color.Transparent)
                            .clickable { Haptics.play(Buzz.Tap); focus.clearFocus(); seek(cue.start) }
                            .padding(horizontal = 10.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(clock(cue.start), color = ink.primary, style = type.labelMedium)
                            Text(cue.text, style = type.bodyMedium, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal)
                        }
                    }
                }
            }
        }
    }
}
