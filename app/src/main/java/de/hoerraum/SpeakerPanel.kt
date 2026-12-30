package de.hoerraum

import android.os.SystemClock
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.fillOf
import de.hoerraum.ui.*
import kotlinx.coroutines.delay

/** Opens the list of speakers, or Android's own where only that may look around the Wi-Fi. */
@Composable
internal fun rememberSpeakerPicker(nav: Pages): () -> Unit {
    val context = LocalContext.current
    return remember(context, nav) { {
        Speakers.turnOn(context)
        if (!Speakers.systemFirst || !Speakers.systemPicker(context)) nav.panel = Panel.Speakers
    } }
}

/** Stands beside the grip of the player. While a speaker plays it carries its name. */
@Composable
internal fun SpeakerButton(open: () -> Unit) {
    val active = Speakers.active
    val on = active != null
    var name by remember { mutableStateOf("") }
    if (active != null) SideEffect { name = active.name }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val give = animateFloatAsState(if (pressed) .92f else 1f, spring(.6f, 560f), label = "Lautsprecher")
    val color = fading(if (on) ink.onPrimaryContainer else ink.onSurface.copy(alpha = .72f), on)
    val ground = fading(if (on) ink.primaryContainer else ink.primaryContainer.copy(alpha = 0f), on)
    val label = if (active != null) tr(R.string.playing_on, active.name) else tr(R.string.play_on_speaker)
    Box(Modifier.heightIn(min = 48.dp).clickable(source, null, role = Role.Button) { Haptics.play(Buzz.Tap); open() }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Row(Modifier.graphicsLayer { scaleX = give.value; scaleY = scaleX }.clip(CircleShape).background(ground).height(36.dp)
            .padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            SwapIcon(if (on) SpeakerIcons.Casting else SpeakerIcons.Cast, null, Modifier.size(20.dp), color)
            AnimatedVisibility(on, enter = expandHorizontally(spring(.85f, 420f, IntSize(1, 1))) + fadeIn(),
                exit = shrinkHorizontally(spring(1f, 520f, IntSize(1, 1))) + fadeOut()) {
                Text(name, Modifier.padding(start = 6.dp, end = 3.dp), color = color, style = type.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun SpeakerPanel() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        Speakers.search(true)
        onDispose { Speakers.search(false) }
    }
    val all = Speakers.all
    val active = Speakers.active
    // Whatever was seen while this is open keeps its place, so nothing changes seats under the finger.
    val seen = remember { mutableStateMapOf<String, Speaker>().apply { all.forEach { put(it.id, it) } } }
    val first = remember { all.mapTo(hashSetOf()) { it.id } }
    LaunchedEffect(all) { all.forEach { seen[it.id] = it } }
    var patient by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(7_000); patient = false }
    PanelColumn {
        Group("") {
            PlaceRow(SpeakerIcons.Phone, tr(R.string.this_phone), "", if (active == null) SpeakerState.Connected else SpeakerState.Free) { Speakers.choose(null) }
            seen.values.sortedBy { it.name.lowercase() }.forEach { known -> key(known.id) {
                val there = all.any { it.id == known.id }
                val shown = remember { MutableTransitionState(known.id in first) }.apply { targetState = there }
                AnimatedVisibility(shown, enter = expandVertically(spring(.9f, 420f, IntSize(1, 1)), Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(spring(1f, 520f, IntSize(1, 1)), Alignment.Top) + fadeOut()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val now = all.firstOrNull { it.id == known.id } ?: known
                        PlaceRow(now.kind.icon, now.name, when (now.state) {
                            SpeakerState.Connecting -> tr(R.string.connecting)
                            else -> now.model
                        }, now.state) { Speakers.choose(now) }
                        Reveal(now.state == SpeakerState.Connected && now.steps > 0) { VolumeRow(now) }
                    }
                }
            } }
            Reveal(all.isEmpty()) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(fillOf(ink.surfaceContainerHigh))
                    .padding(horizontal = 16.dp).heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val able = remember { Speakers.available(context) }
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        if (able && patient) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(SpeakerIcons.Speaker, null, tint = ink.onSurfaceVariant)
                    }
                    SwapText(when {
                        !able -> tr(R.string.cast_needs_play)
                        patient -> tr(R.string.cast_searching)
                        else -> tr(R.string.cast_none)
                    }, style = type.bodyMedium, color = ink.onSurfaceVariant, maxLines = 2)
                }
            }
        }
        if (Speakers.hasSystemPicker) Group("") {
            LinkRow(tr(R.string.bluetooth_headphones), "") { Speakers.systemPicker(context) }
        }
        Text(tr(R.string.cast_note), Modifier.gutter().padding(start = 4.dp, top = 14.dp),
            style = type.bodySmall, color = ink.onSurfaceVariant)
    }
}

private val SpeakerKind.icon: ImageVector get() = when (this) {
    SpeakerKind.Speaker -> SpeakerIcons.Speaker
    SpeakerKind.Group -> SpeakerIcons.Speakers
    SpeakerKind.Hub -> SpeakerIcons.Hub
    SpeakerKind.Screen -> SpeakerIcons.Screen
}

@Composable
private fun PlaceRow(icon: ImageVector, name: String, detail: String, state: SpeakerState, choose: () -> Unit) {
    val chosen = state != SpeakerState.Free
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(fading(if (chosen) ink.primaryContainer else fillOf(ink.surfaceContainerHigh), chosen))
        .selectable(chosen, source, LocalIndication.current, role = Role.RadioButton) { Haptics.play(Buzz.On); choose() }
        .semantics { if (state == SpeakerState.Connecting) stateDescription = tr(R.string.connecting_state) }
        .padding(horizontal = 16.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val words = fading(if (chosen) ink.onPrimaryContainer else ink.onSurface, chosen)
        Icon(icon, null, tint = words)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(name, style = type.titleSmall, color = words, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) SwapText(detail, style = type.bodySmall, color = words.copy(alpha = .72f))
        }
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (state == SpeakerState.Connecting) CircularProgressIndicator(Modifier.size(18.dp), color = words, strokeWidth = 2.dp)
            Icon(Icons.Rounded.Check, null, Modifier.size(20.dp).pop(state == SpeakerState.Connected), tint = words)
        }
    }
}

@Composable
private fun VolumeRow(speaker: Speaker) {
    var held by remember { mutableStateOf<Float?>(null) }
    // The speaker answers a moment later. Until then the slider stays where it was let go.
    LaunchedEffect(speaker.volume, held == null) { if (held != null) { delay(900); held = null } }
    var sent by remember { mutableIntStateOf(-1) }
    var at by remember { mutableLongStateOf(0L) }
    fun send(value: Float, last: Boolean) {
        val step = Math.round(value * speaker.steps)
        val now = SystemClock.uptimeMillis()
        // Heard while it moves, without a message for every pixel.
        if (step == sent && !last || !last && now - at < 120) return
        sent = step; at = now
        Speakers.volume(step)
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(fillOf(ink.surfaceContainerHigh)).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        GlassSlider(held ?: (speaker.volume.toFloat() / speaker.steps), { held = it; send(it, false) }, tr(R.string.volume), Modifier.weight(1f)) {
            held?.let { send(it, true) }
        }
    }
}
