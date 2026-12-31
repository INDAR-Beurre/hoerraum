package de.hoerraum

import de.hoerraum.ui.fading
import de.hoerraum.ui.gives
import de.hoerraum.ui.Reveal
import de.hoerraum.ui.SwapText
import de.hoerraum.motion.LocalReducedMotion
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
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
    val totalDuration = episodeDuration(lib, ep)
    val chapters = remember(ep.id, ep.showNotes, totalDuration) { parseChapters(ep.showNotes, totalDuration) }
    val markTimes = remember(lib.marks, ep.id) { lib.marks.filter { it.id == ep.id }.map { it.time } }
    Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        PlayerBar(handle, stage, { nav.player = false }) { SpeakerButton(rememberSpeakerPicker(nav)) }
        val keys: @Composable () -> Unit = {
            Transport(lib.classicPlayer, lib.playing, lib.buffering, true, { lib.toggle(ep) },
                { lib.seek(lib.position - 10_000) }, { lib.seek(lib.position + 30_000) })
        }
        PlayerLayout(Modifier.weight(1f), stage, lib.classicPlayer, { side ->
            CoverStage(art, ep.show, side, stage, wash, keys.takeIf { !lib.classicPlayer })
        }, {
            val hasShowSpeed = !ep.local && lib.showSpeed(ep.show) != null
            Tool(onClick = { nav.panel = Panel.Speed }, label = tr(R.string.speed_is, rateLabel(lib.speed)), active = lib.speed != 1f || hasShowSpeed) {
                SwapText(rateLabel(lib.speed), style = type.titleMedium.copy(fontFeatureSettings = "tnum"))
            }
            SleepButton(nav)
            Tool({ lib.bookmark() }, tr(R.string.mark_save)) { Icon(Icons.Rounded.Flag, null) }
            if (ep.transcript.isNotEmpty() || ep.local) Tool({ nav.detail = ep.id; nav.panel = Panel.Transcript },
                if (ep.local) tr(R.string.transcript_ai) else tr(R.string.transcript)) { Icon(Icons.Rounded.Subtitles, null) }
            Tool({ nav.panel = Panel.Queue }, tr(R.string.queue)) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) }
            Tool({ nav.info(ep) }, tr(R.string.episode_more)) { Icon(Icons.Rounded.MoreHoriz, null) }
        }) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(ep.title, Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) { Haptics.play(Buzz.Tap); nav.info(ep) },
                    style = (if (lib.classicPlayer) BoldTitle else type.titleLarge).dividing(ep.title, 22), maxLines = if (LocalLowPlayer.current) 1 else 3, lineHeight = if (lib.classicPlayer && !LocalLowPlayer.current) 30.sp else 27.sp, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Text(ep.origin, Modifier.clickable(remember { MutableInteractionSource() }, null, enabled = !ep.local, role = Role.Button) {
                                Haptics.play(Buzz.Tap)
                                nav.player = false
                                nav.show = ep.show
                            }.padding(vertical = 10.dp), style = type.titleSmall, color = ink.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    // Its last symbol ends where the bar ends.
                    Row(Modifier.offset(x = 14.dp)) {
                        DownloadButton(lib, ep)
                        Action(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            if (saved) tr(R.string.unsave_episode) else tr(R.string.save_episode),
                            if (saved) ink.primary else ink.onSurfaceVariant) { lib.save(ep) }
                    }
                }
                val fault = remember { arrayOf("") }
                lib.playbackError?.let { fault[0] = it }
                Reveal(lib.playbackError != null) {
                    Text(fault[0], color = ink.error, style = type.bodyMedium, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
            if (lib.duration > 0) SeekRow(
                position = { lib.position },
                durationMs = lib.duration,
                key = ep.id,
                chapters = chapters,
                markTimes = markTimes,
                onChapters = if (chapters.isNotEmpty()) ({ nav.detail = ep.id; nav.panel = Panel.Chapters }) else null,
                seek = lib::seek,
            )
            // As tall as the bar and its times, so nothing moves when they arrive.
            else Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                Text(" ", style = type.labelMedium)
            }
            if (lib.classicPlayer) keys()
        }
    }
}

/** One of the small controls under the transport: quiet until it changes something. */
@Composable
internal fun Tool(onClick: () -> Unit, label: String, active: Boolean = false, content: @Composable () -> Unit) {
    val ground = fading(if (active) ink.primaryContainer else ink.primaryContainer.copy(alpha = 0f), active)
    val source = remember { MutableInteractionSource() }
    Box(Modifier.heightIn(min = 48.dp).widthIn(min = 46.dp)
        .gives(source, .88f)
        .clickable(source, null, onClickLabel = label, role = Role.Button) { Haptics.play(Buzz.Tap); onClick() }
        .semantics { contentDescription = label }
        .drawBehind {
            val pill = Size(size.width - 2.dp.toPx(), 36.dp.toPx())
            drawRoundRect(ground, Offset((size.width - pill.width) / 2, (size.height - pill.height) / 2), pill,
                CornerRadius(18.dp.toPx()))
        }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides fading(
            if (active) ink.onPrimaryContainer else ink.onSurface, active), content = content)
    }
}

@Composable
internal fun rememberSleepRemaining(deadline: Long): Long {
    var left by remember(deadline) {
        mutableLongStateOf(if (deadline > 0) (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L) else 0L)
    }
    LaunchedEffect(deadline) {
        while (deadline > 0) {
            val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            left = remaining
            if (remaining <= 0L) break
            delay(nextSecondDelay(remaining))
        }
    }
    return left
}

@Composable
private fun SleepButton(nav: Pages) {
    val deadline by SleepTimer.deadline.collectAsState()
    TimerTool(deadline) { nav.panel = Panel.Timer }
}

/** Shows what is left once a timer runs. */
@Composable
internal fun TimerTool(deadline: Long, open: () -> Unit) {
    val left = rememberSleepRemaining(deadline)
    // Keep the last countdown reading during the exit transition when the timer turns off.
    val shown = remember { longArrayOf(0L) }
    if (deadline > 0) shown[0] = sleepDisplayMs(left)
    val reduced = LocalReducedMotion.current
    Tool(open, tr(R.string.sleep_timer), active = deadline != 0L) {
        AnimatedContent(deadline.compareTo(0L), transitionSpec = {
            if (reduced) EnterTransition.None.togetherWith(ExitTransition.None)
            else (fadeIn(tween(160, 60)) + scaleIn(spring(.6f, 480f), .5f)).togetherWith(fadeOut(tween(100)) + scaleOut(tween(120), .6f))
                .using(SizeTransform(clip = false) { _, _ -> spring(.9f, 480f) })
        }, contentAlignment = Alignment.Center, label = "Timer") { kind ->
            when {
                kind > 0 -> Text(clock(shown[0]), style = type.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
                kind < 0 -> Text(tr(R.string.timer_end_short), style = type.labelLarge, maxLines = 1, softWrap = false)
                else -> Icon(Icons.Rounded.Bedtime, null)
            }
        }
    }
}

/** Two decimals at most: 1×, 1,2×, 1,25×. */
fun rateLabel(speed: Float): String {
    val hundredths = Math.round(speed.coerceAtLeast(0f) * 100f)
    val whole = hundredths / 100
    val frac = hundredths % 100
    if (frac == 0) return StringBuilder(3).append(whole).append('×').toString()
    val tenths = frac / 10
    val ones = frac % 10
    return if (ones == 0) {
        StringBuilder(4).append(whole).append(Words.comma).append(('0'.code + tenths).toChar()).append('×').toString()
    } else {
        StringBuilder(5).append(whole).append(Words.comma).append(('0'.code + tenths).toChar()).append(('0'.code + ones).toChar()).append('×').toString()
    }
}
