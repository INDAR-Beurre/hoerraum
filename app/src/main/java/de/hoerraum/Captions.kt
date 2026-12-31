package de.hoerraum

import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.ui.fading
import de.hoerraum.glass.sheetEnd
import de.hoerraum.ui.Reveal
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.*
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
import androidx.compose.ui.unit.dp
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
            tr(R.string.voice, speaker.toIntOrNull()?.takeIf { it < Int.MAX_VALUE }?.plus(1) ?: speaker) + " · " else ""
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
fun PublisherTranscript(lib: Library, ep: Episode, position: () -> Long, seek: (Long) -> Unit,
    session: PublisherSession? = null) {
    var captions by remember(ep.id) { mutableStateOf<List<Caption>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    LaunchedEffect(ep.id, attempt) {
        captions = null
        captions = try { lib.captions(ep) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
    }
    val all = remember(captions) { readableCaptions(captions.orEmpty()) }
    val rows = remember(all, query) { all.withIndex().filter { query.isBlank() || it.value.text.contains(query.trim(), true) } }
    val now by rememberUpdatedState(position)
    val current by remember(rows) { derivedStateOf {
        rows.binarySearchBy(now()) { it.value.start }.let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }
    } }
    LaunchedEffect(rows) {
        if (rows.isNotEmpty()) list.scrollToItem(if (query.isBlank()) current else 0)
    }
    // The text follows the voice until it is scrolled by hand. The locate button takes it up again.
    var follow by remember(ep.id) { mutableStateOf(true) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) follow = false }
    LaunchedEffect(current, follow, reduced) {
        if (follow && query.isBlank() && rows.isNotEmpty() && !list.isScrollInProgress) list.readTo(current, reduced)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically) {
            Text(ep.show, Modifier.weight(1f), style = type.titleMedium, maxLines = 1)
            if (session == null) PlayIcon(lib, ep) { lib.toggle(ep) }
            else Action(if (session.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (session.playing) tr(R.string.pause) else tr(R.string.play)) { session.request(!session.playing) }
            Action(Icons.Rounded.MyLocation, tr(R.string.to_position)) {
                focus.clearFocus()
                query = ""
                follow = true
            }
        }
        AnimatedContent(if (captions == null) 0 else if (all.isEmpty()) 1 else 2, Modifier.fillMaxWidth().weight(1f), transitionSpec = {
            if (reduced) EnterTransition.None.togetherWith(ExitTransition.None).using(null)
            else (fadeIn(tween(220, 60)) + slideInVertically(spring(1f, 380f)) { it / 24 }).togetherWith(fadeOut(tween(110))).using(null)
        }, label = "Transkript") { state -> when (state) {
            0 -> Box(Modifier.fillMaxSize()) { LinearProgressIndicator(Modifier.fillMaxWidth().gutter().padding(vertical = 30.dp)) }
            1 -> Note(Icons.Rounded.CloudOff, tr(R.string.transcript_missing), tr(R.string.check_connection),
                tr(R.string.reload)) { attempt++ }
            else -> Column(Modifier.fillMaxSize()) {
                SearchField(query, tr(R.string.search_text)) { query = it }
                Reveal(rows.isEmpty()) { Text(tr(R.string.no_matches), Modifier.gutter()) }
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, contentPadding = sheetEnd(14.dp)) {
                    items(rows, key = { it.index }) { (_, cue) ->
                        val active by remember(cue) { derivedStateOf { now() in cue.start until cue.end } }
                        val itemMotion = if (reduced) Modifier else Modifier.animateItem(fadeInSpec = tween(140),
                            placementSpec = null, fadeOutSpec = tween(100))
                        CueRow(clock(cue.start), cue.text, active, Modifier.padding(horizontal = 10.dp).then(itemMotion)) { focus.clearFocus(); seek(cue.start) }
                    }
                }
            }
        } }
    }
}

/** A line of spoken text. The one being said is lit, and the light moves on softly to the next. */
@Composable
internal fun CueRow(time: String, text: String, active: Boolean, modifier: Modifier, click: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val lit = animateFloatAsState(if (active) 1f else 0f, tween(if (active) 260 else 420), label = "Zeile")
    val ground = ink.primaryContainer
    val quiet = ink.onSurface.copy(alpha = .82f)
    val loud = ink.onSurface
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).drawBehind {
        val alpha = if (reduced) (if (active) 1f else 0f) else lit.value
        if (alpha > 0f) drawRect(ground, alpha = alpha)
    }
        .clickable { Haptics.play(Buzz.Tap); click() }.padding(horizontal = 10.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(time, color = ink.primary, style = type.labelMedium.copy(fontFeatureSettings = "tnum"))
        // Its weight stays the same: heavier letters would break the lines anew under the eye.
        Text(text, Modifier.weight(1f), style = type.bodyMedium, color = fading(if (active) loud else quiet, active, tween(260)))
    }
}

/** Brings line [index] to where it is read, a quarter down. A near one glides there, a far one is gone to at once and then settles. */
internal suspend fun LazyListState.readTo(index: Int, reduced: Boolean = false) {
    val quarter = layoutInfo.viewportSize.height / 4
    if (reduced) {
        scrollToItem(index, -quarter)
        return
    }
    val near = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (near != null) animateScrollBy((near.offset - quarter).toFloat(), spring(dampingRatio = 1f, stiffness = 90f))
    else animateScrollToItem(index, -quarter)
}
