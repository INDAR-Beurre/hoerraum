package de.hoerraum

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import de.hoerraum.ui.SmoothShape
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import de.hoerraum.ui.glassEdge
import androidx.compose.ui.semantics.Role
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
import de.hoerraum.ui.LocalLowPlayer
import de.hoerraum.ui.Transport
import android.os.SystemClock
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

@Composable
internal fun PlayerPage(lib: Library, nav: Pages, ep: Episode, stage: PlayerStage, handle: Modifier, wash: CoverWash) {
    val saved = ep.id in lib.saved
    val art = ep.artwork(lib)
    Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        PlayerBar(handle, stage) { nav.player = false }
        val keys: @Composable () -> Unit = {
            Transport(lib.classicPlayer, lib.playing, lib.buffering, true, { lib.toggle(ep) },
                { lib.seek(lib.position - 10_000) }, { lib.seek(lib.position + 30_000) })
        }
        PlayerLayout(Modifier.weight(1f), stage, lib.classicPlayer, { side ->
            CoverStage(art, ep.show, side, stage, wash, keys.takeIf { !lib.classicPlayer })
        }, {
            Tool(onClick = { nav.panel = Panel.Speed }, label = "Geschwindigkeit " + rateLabel(lib.speed), active = lib.speed != 1f) {
                Text(rateLabel(lib.speed), style = type.titleMedium, maxLines = 1, softWrap = false)
            }
            SleepButton(nav)
            Tool({ lib.bookmark() }, "Zeitmarke speichern") { Icon(Icons.Rounded.Flag, null) }
            if (ep.showNotes.isNotBlank()) Tool({ nav.detail = ep.id; nav.panel = Panel.Notes }, "Shownotes") { Icon(Icons.Rounded.Info, null) }
            if (ep.transcript.isNotEmpty() || ep.local) Tool({ nav.detail = ep.id; nav.panel = Panel.Transcript },
                if (ep.local) "KI-Transkript" else "Transkript") { Icon(Icons.Rounded.Subtitles, null) }
            Tool({ nav.panel = Panel.Queue }, "Warteschlange") { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) }
            Tool({ nav.info(ep) }, "Mehr zur Folge") { Icon(Icons.Rounded.MoreHoriz, null) }
        }) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(ep.title, Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { Haptics.play(Buzz.Tap); nav.info(ep) },
                    style = if (lib.classicPlayer) BoldTitle else type.titleLarge, maxLines = if (LocalLowPlayer.current) 1 else 3, lineHeight = if (lib.classicPlayer && !LocalLowPlayer.current) 30.sp else 27.sp, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Text(ep.show, Modifier.clickable(remember { MutableInteractionSource() }, null, enabled = !ep.local, role = Role.Button) {
                                Haptics.play(Buzz.Tap)
                                nav.player = false
                                nav.show = ep.show
                            }.padding(vertical = 10.dp), style = type.titleSmall, color = ink.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Its last symbol ends where the bar ends.
                    Row(Modifier.offset(x = 14.dp)) {
                        DownloadButton(lib, ep)
                        Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            if (saved) "Von Merkliste entfernen" else "Folge merken",
                            if (saved) ink.primary else ink.onSurfaceVariant) { lib.save(ep) }
                    }
                }
                lib.playbackError?.let {
                    Text(it, color = ink.error, style = type.bodyMedium, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
            if (lib.duration > 0) SeekRow({ lib.position }, lib.duration, ep.id, lib::seek)
            else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 20.dp))
            if (lib.classicPlayer) keys()
        }
    }
}

/** One of the small controls under the transport: quiet until it changes something. */
@Composable
internal fun Tool(onClick: () -> Unit, label: String, active: Boolean = false, content: @Composable () -> Unit) {
    val ground by androidx.compose.animation.animateColorAsState(
        if (active) ink.primaryContainer else ink.primaryContainer.copy(alpha = 0f), label = "Werkzeug")
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val give = animateFloatAsState(if (pressed) .88f else 1f, spring(.6f, 560f), label = "Werkzeug")
    Box(Modifier.heightIn(min = 48.dp).widthIn(min = 46.dp)
        .clickable(source, null, onClickLabel = label, role = Role.Button) { Haptics.play(Buzz.Tap); onClick() }
        .semantics { contentDescription = label }
        .graphicsLayer { scaleX = give.value; scaleY = scaleX }
        .drawBehind {
            val pill = Size(size.width - 2.dp.toPx(), 36.dp.toPx())
            drawRoundRect(ground, Offset((size.width - pill.width) / 2, (size.height - pill.height) / 2), pill,
                CornerRadius(18.dp.toPx()))
        }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides if (active) ink.onPrimaryContainer else ink.onSurface, content = content)
    }
}

@Composable
private fun SleepButton(nav: Pages) {
    val deadline by SleepTimer.deadline.collectAsState()
    TimerTool(deadline) { nav.panel = Panel.Timer }
}

/** Shows what is left once a timer runs. */
@Composable
internal fun TimerTool(deadline: Long, open: () -> Unit) {
    var time by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(deadline) {
        while (deadline > 0 && deadline > SystemClock.elapsedRealtime()) { time = SystemClock.elapsedRealtime(); delay(1000) }
    }
    Tool(open, "Schlaftimer", active = deadline != 0L) {
        when {
            deadline > 0 -> Text(clock(deadline - time), style = type.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
            deadline < 0 -> Text("Ende", style = type.labelLarge, maxLines = 1, softWrap = false)
            else -> Icon(Icons.Rounded.Bedtime, null)
        }
    }
}

/** Two decimals at most: 1×, 1,2×, 1,25×. */
fun rateLabel(speed: Float) = (Math.round(speed * 100) / 100.0).toString().removeSuffix(".0").replace('.', ',') + "×"
