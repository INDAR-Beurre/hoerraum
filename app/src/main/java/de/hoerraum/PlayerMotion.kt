package de.hoerraum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.GlassIconButton
import de.hoerraum.glass.LiquidSheet
import de.hoerraum.ui.rememberAcknowledgement
import android.os.SystemClock

// Only the cover moves. The title and transport controls keep their touch targets.
@Composable
internal fun PlayerCover(art: String, show: String, side: Int, playing: Boolean) {
    val scale = animateFloatAsState(if (playing) 1f else .91f,
        spring(dampingRatio = .79f, stiffness = 360f), label = "cover")
    androidx.compose.animation.Crossfade(art to show, label = "Cover") { (url, name) ->
        Artwork(url, name, side, 26, Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scaleX
            shadowElevation = ((scale.value - .91f) * 130f).coerceAtLeast(0f).dp.toPx()
            shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
        })
    }
}

@Composable
internal fun PlayerSurface(minimize: () -> Unit, content: @Composable (Modifier) -> Unit) {
    val density = LocalDensity.current
    var distance by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { distance = (distance + it).coerceAtLeast(0f) }
    val returning = remember { Animatable(0f) }
    val offset = Modifier.graphicsLayer {
        val pull = distance + returning.value
        translationY = pull / (1f + pull / 180.dp.toPx())
        val progress = (pull / 160.dp.toPx()).coerceIn(0f, 1f)
        scaleX = 1f - .065f * progress
        scaleY = scaleX
        if (progress > .001f) {
            shape = androidx.compose.foundation.shape.RoundedCornerShape((progress * 32).dp)
            clip = true
        } else clip = false
    }
    // Drag from the header only, leaving vertical scrolling and slider gestures independent.
    val handle = Modifier.draggable(drag, Orientation.Vertical, onDragStopped = { velocity ->
        val release = distance
        if (release > with(density) { 84.dp.toPx() } || velocity > 1200 * density.density) {
            minimize()
        } else {
            returning.snapTo(release)
            distance = 0f
            returning.animateTo(0f, spring(dampingRatio = .9f, stiffness = 520f))
        }
    })
    Box(Modifier.fillMaxSize().then(offset)) { content(handle) }
}

@Composable
internal fun TransportToggle(playing: Boolean, click: () -> Unit) {
    val pulse = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(playing) }
    LaunchedEffect(playing) {
        if (previous != playing) {
            previous = playing
            pulse.snapTo(.86f)
            pulse.animateTo(1f, spring(dampingRatio = .57f, stiffness = 590f))
        }
    }
    GlassIconButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        if (playing) "Pausieren" else "Abspielen", Modifier.graphicsLayer {
            scaleX = pulse.value
            scaleY = scaleX
        }, size = 86.dp, iconSize = 48.dp, tint = ink.primary.copy(.9f), iconColor = ink.onPrimary,
        onClick = click)
}

@Composable
internal fun PublisherControls(lib: Library, session: PublisherSession, handle: Modifier) {
    val episode = session.episode ?: return
    val saved = episode.page in lib.links
    val response = rememberAcknowledgement(saved)
    val feed = remember(episode, lib.episodes) { matchingFeedEpisode(episode, lib.episodes) }
    val transcript = remember(episode, lib.episodes) { matchingTranscript(episode, lib.episodes) }
    var reading by remember(episode) { mutableStateOf(false) }
    var notes by remember(episode) { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = ink.background) {
        Column(Modifier.systemBarsPadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(handle.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Player minimieren") { session.showControls = false }
                Text(episode.show.ifBlank { "FAZ+" }, Modifier.weight(1f).padding(horizontal = 10.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = type.titleSmall)
                GlassIconButton(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (saved) "Von Merkliste entfernen" else "FAZ+ merken",
                    Modifier.graphicsLayer { scaleX = response; scaleY = response },
                    selected = saved) { lib.toggleLink(episode) }
            }
            PublisherBody(session, episode, transcript != null, { reading = true }) {
                if (feed != null) {
                    DownloadButton(lib, feed, publicEdition = true)
                    if (feed.showNotes.isNotBlank()) TextButton(onClick = { notes = true }) { Text("Shownotes") }
                }
            }
        }
    }
    LiquidSheet(notes, { notes = false }, "Shownotes · RSS", expanded = true) {
        if (feed != null) ShowNotes(lib, feed, if (session.durationMs > 0) session::seek else null)
    }
    LiquidSheet(reading, { reading = false }, "Transkript", expanded = true) {
        if (transcript != null) PublisherTranscript(lib, transcript, session.positionMs, session::seek, session)
        else Note(Icons.Rounded.Subtitles, "Kein Transkript für diese Folge")
    }
}

@Composable
private fun PublisherBody(session: PublisherSession, episode: PublisherEpisode,
    hasTranscript: Boolean, read: () -> Unit, extras: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
        val side = minOf(maxWidth * .74f, maxHeight * .37f, 340.dp).value.toInt().coerceAtLeast(120)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly) {
            PlayerCover(episode.art, episode.show, side, session.playing)
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("FAZ+", color = ink.primary, style = type.labelLarge)
                Text(episode.title, style = type.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            if (session.durationMs > 0) PublisherTimeline(session)
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                if (session.durationMs > 0) de.hoerraum.ui.SeekResponseButton(Icons.Rounded.Replay10,
                    "10 Sekunden zurück", -42f) { session.skip(-10_000) }
                TransportToggle(session.playing) { session.request(!session.playing) }
                if (session.durationMs > 0) de.hoerraum.ui.SeekResponseButton(Icons.Rounded.Forward30,
                    "30 Sekunden vor", 42f) { session.skip(30_000) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { session.showTools = !session.showTools }) {
                    Text(rateLabel(session.rate), style = type.titleMedium)
                }
                if (hasTranscript) TextButton(onClick = read) {
                    Icon(Icons.Rounded.Subtitles, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Transkript")
                }
                PlayerMenu(session)
            }
            Row(verticalAlignment = Alignment.CenterVertically) { extras() }
            androidx.compose.animation.AnimatedVisibility(session.showTools,
                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()) {
                Column(Modifier.fillMaxWidth()) {
                    val rates = listOf(.75f, 1f, 1.25f, 1.5f, 2f)
                    Options(rates.map(::rateLabel), rates.indexOf(session.rate).coerceAtLeast(0)) { index ->
                        session.requestRate(rates[index])
                    }
                    if (!session.rateAvailable) Text("Diese FAZ-Seite erlaubt keine Geschwindigkeitsänderung.",
                        style = type.bodySmall, modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayerMenu(session: PublisherSession) {
    var expanded by remember { mutableStateOf(false) }
    val timer = session.sleepUntil > 0
    Box {
        Action(if (timer) Icons.Rounded.Bedtime else Icons.Rounded.MoreHoriz, "Weitere Optionen",
            if (timer) ink.primary else ink.onSurface) { expanded = true }
        DropdownMenu(expanded, { expanded = false }) {
            if (session.durationMs > 0) DropdownMenuItem(
                text = { Text("Von vorn beginnen") },
                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                onClick = { session.seek(0); expanded = false })
            if (timer) DropdownMenuItem(
                text = { Text("Timer ausschalten") },
                leadingIcon = { Icon(Icons.Rounded.Close, null) },
                onClick = { session.sleepUntil = 0; expanded = false })
            for (minutes in listOf(15, 30, 60)) {
                DropdownMenuItem(text = { Text("In $minutes Min. pausieren") },
                    leadingIcon = { Icon(Icons.Rounded.Bedtime, null) },
                    onClick = {
                        session.sleepUntil = SystemClock.elapsedRealtime() + minutes * 60_000L
                        expanded = false
                    })
            }
        }
    }
}

@Composable
private fun PublisherTimeline(session: PublisherSession) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = session.durationMs.coerceAtLeast(1)
    val ratio = drag ?: (session.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val position = drag?.let { (it * duration).toLong() } ?: session.positionMs
    Column {
        de.hoerraum.ui.GlassSlider(ratio, { drag = it }, "Abspielposition", onFinished = {
            drag?.let { session.seek((it * duration).toLong()) }
            drag = null
        })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(position), style = type.labelMedium, color = ink.onSurfaceVariant)
            Text("−" + clock(duration - position), style = type.labelMedium, color = ink.onSurfaceVariant)
        }
    }
}
