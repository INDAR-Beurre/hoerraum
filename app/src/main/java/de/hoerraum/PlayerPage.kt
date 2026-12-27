package de.hoerraum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.hoerraum.glass.*
import de.hoerraum.ui.GlassSlider
import androidx.compose.ui.graphics.Brush
import android.os.SystemClock
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

@Composable
fun PlayerPage(lib: Library, nav: Pages, ep: Episode) {
    val backdrop = rememberGlassBackdrop()
    val bg = ink.background
    val current = ep.id in lib.saved
    val readerOpen = nav.panel == Panel.Transcript
    Box(Modifier.fillMaxSize().background(bg)) {
        BoxWithConstraints(Modifier.fillMaxSize().then(if (readerOpen) Modifier else Modifier.glassBackdrop(backdrop, bg))
            .background(Brush.verticalGradient(listOf(ink.primaryContainer.copy(.85f), bg, bg)))
            .systemBarsPadding()) {
            val side = minOf(maxWidth * .72f, maxHeight * .385f, 340.dp).value.toInt().coerceAtLeast(155)
            val height = maxHeight
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 520.dp).fillMaxSize()
                .verticalScroll(rememberScrollState()).heightIn(min = height)
                .padding(start = 24.dp, end = 24.dp, top = 72.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                Artwork(ep.art, ep.show, side, 26)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ep.title, Modifier.clickable { nav.info(ep) }, style = type.titleLarge, maxLines = 3,
                            lineHeight = 27.sp, letterSpacing = (-.5).sp, overflow = TextOverflow.Ellipsis)
                    }
                    Action(if (current) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        if (current) "Von Merkliste entfernen" else "Folge merken", ink.primary) { lib.save(ep) }
                }
                lib.playbackError?.let {
                    Text(it, color = ink.error, style = type.bodyMedium, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                Timeline(lib, ep)
                val controls = rememberGlassBackdrop()
                Box(Modifier.fillMaxWidth()) {
                    Box(Modifier.matchParentSize().glassBackdrop(controls, bg))
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        GlassIconButton(Icons.Rounded.Replay10, "10 Sekunden zurück", controls,
                            size = 56.dp, iconSize = 30.dp) { lib.seek(lib.position - 10_000) }
                        Box(contentAlignment = Alignment.Center) {
                            GlassIconButton(if (lib.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (lib.playing) "Pausieren" else "Abspielen", controls,
                                size = 78.dp, iconSize = 44.dp, tint = ink.primary.copy(.9f), iconColor = ink.onPrimary) {
                                lib.toggle(ep)
                            }
                            if (lib.buffering) CircularProgressIndicator(Modifier.size(86.dp), strokeWidth = 2.dp)
                        }
                        GlassIconButton(Icons.Rounded.Forward30, "30 Sekunden vor", controls,
                            size = 56.dp, iconSize = 30.dp) { lib.seek(lib.position + 30_000) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { nav.panel = Panel.Speed }) { Text(rateLabel(lib.speed), style = type.titleMedium) }
                    Action(Icons.Rounded.BookmarkAdd, "Zeitmarke speichern", ink.primary) { lib.bookmark() }
                    SleepButton(nav)
                    Action(Icons.AutoMirrored.Rounded.QueueMusic, "Warteschlange", ink.primary) { nav.panel = Panel.Queue }
                }
                if (ep.transcript.isNotEmpty() || ep.local) {
                    TextButton(onClick = { nav.detail = ep.id; nav.panel = Panel.Transcript },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Icon(Icons.Rounded.Subtitles, null)
                        Spacer(Modifier.width(10.dp))
                        Text(if (ep.local) "KI-Transkript" else "Transkript")
                    }
                } else {
                    OutlinedButton(onClick = { nav.info(ep) }, modifier = Modifier.fillMaxWidth()) { Text("Zur Folge") }
                }
            }
        }
        if (!readerOpen) ProgressiveBlurEdge(backdrop, bg, Modifier.fillMaxWidth().statusBarsPadding().height(64.dp))
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            GlassIconButton(Icons.Rounded.KeyboardArrowDown, "Player minimieren", backdrop) { nav.player = false }
            Text(ep.show, Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = type.titleSmall)
            GlassIconButton(Icons.Rounded.MoreHoriz, "Episodendetails", backdrop) { nav.info(ep) }
        }
    }
}

@Composable
private fun Timeline(lib: Library, ep: Episode) {
    var drag by remember(ep.id) { mutableStateOf<Float?>(null) }
    val max = lib.duration.coerceAtLeast(1L)
    val ratio = drag ?: (lib.position.toFloat() / max).coerceIn(0f,1f)
    val ms = if (drag == null) lib.position else (ratio * max).toLong()
    Column {
        if (lib.duration > 0) GlassSlider(ratio, { drag = it }, "Abspielposition", onFinished = {
            drag?.let { lib.seek((it * max).toLong()) }
            drag = null
        }) else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(ms), style = type.labelMedium.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant)
            Text(if (lib.duration > 0) "−" + clock(max - ms) else "–:–",
                style = type.labelMedium.copy(fontFeatureSettings = "tnum"), color = ink.onSurfaceVariant)
        }
    }
}

@Composable
private fun SleepButton(nav: Pages) {
    val deadline by SleepTimer.deadline.collectAsState()
    var time by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(deadline) {
        while (deadline > 0 && deadline > SystemClock.elapsedRealtime()) { time = SystemClock.elapsedRealtime(); delay(1000) }
    }
    when {
        deadline > 0 -> TextButton(onClick = { nav.panel = Panel.Timer }) { Text(clock(deadline - time)) }
        deadline < 0 -> TextButton(onClick = { nav.panel = Panel.Timer }) { Text("Ende") }
        else -> Action(Icons.Rounded.Bedtime, "Schlaftimer", ink.primary) { nav.panel = Panel.Timer }
    }
}

fun rateLabel(speed: Float) = speed.toString().removeSuffix(".0").replace('.', ',') + "×"
