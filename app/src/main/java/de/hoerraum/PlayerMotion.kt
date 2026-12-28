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

// Only the cover moves. The title and transport controls keep their touch targets.
@Composable
internal fun PlayerCover(art: String, show: String, side: Int, playing: Boolean) {
    val scale = animateFloatAsState(if (playing) 1f else .91f,
        spring(dampingRatio = .79f, stiffness = 360f), label = "cover")
    Artwork(art, show, side, 26, Modifier.graphicsLayer {
        scaleX = scale.value
        scaleY = scaleX
    })
}

@Composable
internal fun PlayerSurface(minimize: () -> Unit, content: @Composable (Modifier) -> Unit) {
    val density = LocalDensity.current
    var distance by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { distance = (distance + it).coerceAtLeast(0f) }
    val returning = remember { Animatable(0f) }
    val offset = Modifier.graphicsLayer {
        val pull = distance + returning.value
        translationY = pull / (1f + pull / 128.dp.toPx())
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
    Surface(Modifier.fillMaxSize(), color = ink.background) {
        Column(Modifier.systemBarsPadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(handle.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Player minimieren") { session.showControls = false }
                Text(episode.show.ifBlank { "FAZ+" }, Modifier.weight(1f).padding(horizontal = 10.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = type.titleSmall)
                GlassIconButton(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (saved) "Von Merkliste entfernen" else "FAZ+ merken") { lib.toggleLink(episode) }
            }
            PublisherBody(session, episode)
        }
    }
}

@Composable
private fun PublisherBody(session: PublisherSession, episode: PublisherEpisode) {
    BoxWithConstraints(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
        val side = minOf(maxWidth * .74f, maxHeight * .43f, 340.dp).value.toInt().coerceAtLeast(120)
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
                if (session.durationMs > 0) GlassIconButton(Icons.Rounded.Replay10, "10 Sekunden zurück",
                    size = 60.dp, iconSize = 32.dp) { session.skip(-10_000) }
                TransportToggle(session.playing) { session.request(!session.playing) }
                if (session.durationMs > 0) GlassIconButton(Icons.Rounded.Forward30, "30 Sekunden vor",
                    size = 60.dp, iconSize = 32.dp) { session.skip(30_000) }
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
