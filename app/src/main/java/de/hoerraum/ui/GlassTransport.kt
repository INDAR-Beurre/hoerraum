// Form and motion adapted from GlassMediaControls in Rahkeen/MaterialGlass b7e7b67 (MIT, see
// licenses/MaterialGlass-MIT.txt). Changed: the skip buttons stay available while paused.
package de.hoerraum.ui

import de.hoerraum.tr
import de.hoerraum.R
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import de.hoerraum.glass.*
import de.hoerraum.motion.LocalReducedMotion
import kotlinx.coroutines.launch

internal val TransportHeight = 88.dp
private const val Side = 64f
private const val Play = 128f
private const val Gap = 8f

/** Left, width and scale of the three pieces in dp, around the middle of the control. */
internal class TransportShape(val left: FloatArray, val width: FloatArray, val scale: FloatArray)

/**
 * The pressed piece grows into the gaps before its neighbours give way, and the total width stays put.
 * [out] is 1 with the skip buttons in place and 0 with them behind the play button.
 */
internal fun transportShape(out: Float, back: FloatArray, play: FloatArray, forward: FloatArray): TransportShape {
    val (r, rs) = back
    val (p, ps) = play
    val (f, fs) = forward
    val side = Side * PressGrowth
    val middle = Play * PressGrowth
    val left = Side + r * side - ps * middle / 2f
    val right = Side + f * side - ps * middle / 2f
    val centre = (Play + p * middle - (rs + fs) * side).coerceAtLeast(0f)
    val leftGap = Gap - ((r - rs) * side + (p - ps) * middle / 2f)
    val rightGap = Gap - ((f - fs) * side + (p - ps) * middle / 2f)
    val playAt = out * (left + leftGap)
    val forwardAt = playAt + centre - right + out * (right + rightGap)
    val shift = -maxOf(playAt + centre, forwardAt + right) / 2f
    return TransportShape(floatArrayOf(shift, shift + playAt, shift + forwardAt), floatArrayOf(left, centre, right),
        floatArrayOf(1f + r * PressGrowth, 1f + p * PressGrowth, 1f + f * PressGrowth))
}

/** Back, play and forward as one liquid body: apart at rest, melting into each other while it moves. */
@Composable
internal fun GlassTransport(playing: Boolean, buffering: Boolean, canSkip: Boolean, toggle: () -> Unit,
    back: () -> Unit, forward: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val sources = remember { List(3) { MutableInteractionSource() } }
    val presses = sources.map { rememberGlassPress(it) }
    // The keys give under the finger, and click when they are let go.
    LaunchedEffect(sources) {
        for (source in sources) launch {
            source.interactions.collect { if (it is androidx.compose.foundation.interaction.PressInteraction.Press) Haptics.play(Buzz.Press) }
        }
    }
    // Starting and stopping draws the skip buttons in for a moment and lets them spring out again.
    val reduced = LocalReducedMotion.current
    val out = remember { Animatable(if (canSkip) 1f else 0f, .0005f) }
    var last by remember { mutableStateOf(playing) }
    LaunchedEffect(playing, canSkip, reduced) {
        if (reduced) {
            out.snapTo(if (canSkip) 1f else 0f)
        } else if (!canSkip) out.animateTo(0f, spring(1f, 160f))
        else {
            if (last != playing) out.animateTo(.42f, tween(130))
            out.animateTo(1f, spring(.58f, 210f))
        }
        last = playing
    }
    val state = animateFloatAsState(if (playing) 1f else 0f, if (reduced) snap() else spring(.7f, 420f), label = "Form")
    val look = LocalGlassLook.current
    val density = if (look.refracts) .30f + .45f * look.tint else 1f
    val sideTint = scheme.primaryContainer.copy(alpha = density)
    val playTint = fading((if (playing) scheme.primary else scheme.primaryContainer)
        .copy(alpha = if (playing) (density + .12f).coerceAtMost(1f) else density), playing)
    val ink = rememberUpdatedState(fading(if (playing) scheme.onPrimary else scheme.onPrimaryContainer, playing))
    // One geometry per frame for the glass and the three symbols on it.
    val geometry = remember { derivedStateOf { transportShape(out.value, presses[0].pair(), presses[1].pair(), presses[2].pair()) } }
    fun shape() = geometry.value
    // Behind the play button they are not there to be pressed.
    val apart by remember { derivedStateOf { out.value > .72f } }

    Box(modifier.size((Side * 2 + Play + Gap * 2).dp, TransportHeight).glassPanes {
        val at = shape()
        val travel = (4f * out.value * (1f - out.value)).coerceIn(0f, 1f)
        // A resting control is crisp. It only turns gooey on the way.
        val merge = (46.dp * travel).toPx()
        val rest = TransportHeight.toPx() / 2f
        val pressed = pressedCorner(TransportHeight).toPx()
        List(3) { i ->
            val height = size.height * at.scale[i]
            val corner = if (i == 1) lerp(rest, 26.dp.toPx(), state.value) else rest
            Pane(Rect(Offset(center.x + at.left[i].dp.toPx(), center.y - height / 2f),
                androidx.compose.ui.geometry.Size(at.width[i].dp.toPx(), height)),
                lerp(corner, pressed, presses[i].squished), if (i == 1) playTint else sideTint, merge)
        }
    }) {
        @Composable
        fun Key(index: Int, start: Dp, width: Dp, enabled: Boolean, label: String, click: () -> Unit, content: @Composable () -> Unit) {
            Box(Modifier.offset(x = start).width(width).fillMaxHeight()
                .clickable(sources[index], null, enabled, onClickLabel = label, role = Role.Button) { Haptics.play(if (index != 1) Buzz.Tap else if (playing) Buzz.Pause else Buzz.Play); click() }
                .graphicsLayer {
                    val at = shape()
                    val home = start.toPx() + size.width / 2f
                    val middle = (Side + Gap + Play / 2f).dp.toPx() + (at.left[index] + at.width[index] / 2f).dp.toPx()
                    translationX = middle - home
                    scaleX = at.scale[index]
                    scaleY = scaleX
                    if (index != 1) alpha = ((out.value - .72f) / .2f).coerceIn(0f, 1f)
                }, contentAlignment = Alignment.Center) { content() }
        }
        val scope = rememberCoroutineScope()
        val turns = remember { List(2) { Animatable(0f) } }
        fun turn(which: Int) {
            if (reduced) return
            scope.launch {
                turns[which].snapTo(1f)
                turns[which].animateTo(0f, spring(dampingRatio = .54f, stiffness = 420f))
            }
        }
        Key(0, 0.dp, Side.dp, canSkip && apart, tr(R.string.back_10), { turn(0); back() }) {
            Glyph(Icons.Rounded.Replay10, tr(R.string.back_10), 32.dp, scheme.onPrimaryContainer, Modifier.graphicsLayer { rotationZ = -42f * turns[0].value })
        }
        Key(2, (Side + Play + Gap * 2).dp, Side.dp, canSkip && apart, tr(R.string.forward_30), { turn(1); forward() }) {
            Glyph(Icons.Rounded.Forward30, tr(R.string.forward_30), 32.dp, scheme.onPrimaryContainer, Modifier.graphicsLayer { rotationZ = 42f * turns[1].value })
        }
        Key(1, (Side + Gap).dp, Play.dp, true, if (playing) tr(R.string.pause) else tr(R.string.play), toggle) {
            PlayPause(playing, if (playing) tr(R.string.pause) else tr(R.string.play), Modifier.size(44.dp), ink.value)
            Loading(buffering, ink.value)
        }
    }
}

/** A player on a phone held sideways: little height, so everything is kept low. */
internal val LocalLowPlayer = staticCompositionLocalOf { false }

/** The keys of either player: one body of glass for over the cover, or three plain keys for under the bar. */
@Composable
internal fun Transport(classic: Boolean, playing: Boolean, buffering: Boolean, canSkip: Boolean, toggle: () -> Unit,
    back: () -> Unit, forward: () -> Unit) =
    if (classic) ClassicTransport(playing, buffering, canSkip, toggle, back, forward)
    else GlassTransport(playing, buffering, canSkip, toggle, back, forward)

/**
 * Three solid keys as wide as the bar above them. The one under the finger grows and the others give way,
 * and the play key turns from a pill into a rounded block while something plays.
 */
@Composable
private fun ClassicTransport(playing: Boolean, buffering: Boolean, canSkip: Boolean, toggle: () -> Unit,
    back: () -> Unit, forward: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val low = LocalLowPlayer.current
    val sources = remember { List(3) { MutableInteractionSource() } }
    val presses = sources.map { rememberGlassPress(it) }
    val reduced = LocalReducedMotion.current
    val turns = remember { List(2) { Animatable(0f) } }
    // 0 is the pill, 1 the block. It overshoots a little on the way, which is what makes it feel soft.
    val form = animateFloatAsState(if (playing) 1f else 0f, if (reduced) snap() else spring(dampingRatio = .5f, stiffness = 380f), label = "Form")
    fun turn(which: Int) {
        if (reduced) return
        scope.launch {
            turns[which].snapTo(1f)
            turns[which].animateTo(0f, spring(dampingRatio = .5f, stiffness = 380f))
        }
    }

    @Composable
    fun Key(index: Int, ground: androidx.compose.ui.graphics.Color, enabled: Boolean, label: String, feel: Buzz, click: () -> Unit,
        content: @Composable () -> Unit) {
        Box(Modifier.graphicsLayer {
            val full = size.height / 2f
            val rest = if (index == 1) lerp(full, 26.dp.toPx(), form.value) else full
            shape = androidx.compose.foundation.shape.RoundedCornerShape(
                lerp(rest, 18.dp.toPx(), presses[index].squished).coerceIn(0f, full))
            clip = true
        }.background(ground).clickable(sources[index], null, enabled, onClickLabel = label, role = Role.Button) {
            Haptics.play(feel); click()
        }, contentAlignment = Alignment.Center) { content() }
    }
    val side = scheme.primaryContainer
    val onSide = scheme.onPrimaryContainer.copy(alpha = if (canSkip) 1f else .38f)
    androidx.compose.ui.layout.Layout({
        Key(0, side, canSkip, tr(R.string.back_10), Buzz.Tap, { turn(0); back() }) {
            Glyph(Icons.Rounded.Replay10, tr(R.string.back_10), 34.dp, onSide, Modifier.graphicsLayer { rotationZ = -50f * turns[0].value })
        }
        Key(1, scheme.primary, true, if (playing) tr(R.string.pause) else tr(R.string.play), if (playing) Buzz.Pause else Buzz.Play, toggle) {
            PlayPause(playing, if (playing) tr(R.string.pause) else tr(R.string.play), Modifier.size(46.dp), scheme.onPrimary)
            Loading(buffering, scheme.onPrimary)
        }
        Key(2, side, canSkip, tr(R.string.forward_30), Buzz.Tap, { turn(1); forward() }) {
            Glyph(Icons.Rounded.Forward30, tr(R.string.forward_30), 34.dp, onSide, Modifier.graphicsLayer { rotationZ = 50f * turns[1].value })
        }
    }, Modifier.fillMaxWidth().padding(top = if (low) 2.dp else 8.dp, bottom = if (low) 0.dp else 6.dp)) { keys, constraints ->
        val gap = 8.dp.roundToPx()
        val height = (if (low) 54.dp else 80.dp).roundToPx()
        val widths = classicShares(presses[0].grown, presses[1].grown, presses[2].grown).map { ((constraints.maxWidth - 2 * gap) * it).toInt() }
        val placed = keys.mapIndexed { i, key -> key.measure(androidx.compose.ui.unit.Constraints.fixed(widths[i].coerceAtLeast(0), height)) }
        layout(constraints.maxWidth, height) {
            var x = 0
            placed.forEach { it.place(x, 0); x += it.width + gap }
        }
    }
}

/** How the three keys share the row. Together they are always 1, so a pressed one takes its room from the others. */
internal fun classicShares(back: Float, play: Float, forward: Float): FloatArray {
    val all = floatArrayOf(1f + .28f * back, 1.9f + .28f * play, 1f + .28f * forward)
    val sum = all.sum()
    return FloatArray(3) { all[it] / sum }
}

private fun GlassPress.pair() = floatArrayOf(grown, shoved)

@Composable
private fun Glyph(icon: ImageVector, label: String, side: Dp, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) =
    Icon(icon, label, modifier.size(side), tint = color)

@Composable
private fun Loading(on: Boolean, color: androidx.compose.ui.graphics.Color) =
    Box(Modifier.pop(on)) { if (on) BufferingRing(color) else Spacer(Modifier.size(64.dp)) }

@Composable
private fun BufferingRing(color: androidx.compose.ui.graphics.Color) {
    if (LocalReducedMotion.current) {
        Canvas(Modifier.size(64.dp)) {
            drawArc(color.copy(alpha = .8f), -90f, 120f, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        }
        return
    }
    val turn = rememberInfiniteTransition(label = "Laden").animateFloat(0f, 360f,
        infiniteRepeatable(tween(900, easing = LinearEasing)), label = "Laden")
    Canvas(Modifier.size(64.dp)) {
        rotate(turn.value) { drawArc(color.copy(alpha = .8f), 0f, 100f, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)) }
    }
}
