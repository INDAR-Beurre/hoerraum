package de.hoerraum.ui

import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import de.hoerraum.motion.LocalReducedMotion
import kotlin.math.roundToInt

/*
 * The small movements every menu shares. Whatever stands in a list is made of one layer and one spring
 * and does nothing at all while it rests, so a long list costs a slow phone no more than still pictures.
 */

/** One thing gives way to another in the same place: the old one shrinks away, the new one springs in. */
@Composable
internal fun <T> Swap(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    if (LocalReducedMotion.current) {
        Box(modifier, Alignment.Center, propagateMinConstraints = true) { content(target) }
        return
    }
    var shown by remember { mutableStateOf(target) }
    var old by remember { mutableStateOf<T?>(null) }
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (shown == target) return@LaunchedEffect
        old = shown
        shown = target
        try {
            arrival.snapTo(0f)
            arrival.animateTo(1f, spring(dampingRatio = .58f, stiffness = 480f))
        } finally { old = null }
    }
    Box(modifier, Alignment.Center, propagateMinConstraints = true) {
        old?.let { gone ->
            Box(Modifier.clearAndSetSemantics { }.graphicsLayer {
                val left = (1f - arrival.value * 1.7f).coerceIn(0f, 1f)
                alpha = left
                scaleX = .5f + .5f * left
                scaleY = scaleX
            }, Alignment.Center, propagateMinConstraints = true) { content(gone) }
        }
        Box(Modifier.graphicsLayer {
            alpha = (arrival.value * 1.6f).coerceIn(0f, 1f)
            scaleX = .5f + .5f * arrival.value
            scaleY = scaleX
        }, Alignment.Center, propagateMinConstraints = true) { content(shown) }
    }
}

/** A symbol that changes with what it stands for. Play and pause turn into each other. */
@Composable
internal fun SwapIcon(icon: ImageVector, label: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    if (icon === Icons.Rounded.PlayArrow || icon === Icons.Rounded.Pause) PlayPause(icon === Icons.Rounded.Pause, label, modifier, tint)
    else Swap(icon, if (label == null) modifier else modifier.semantics { contentDescription = label }) { Icon(it, null, tint = tint) }
}

/** The triangle, cut in two halves that become the two bars. Drawn in the shape Material gives both. */
private val PlayHalves = arrayOf(floatArrayOf(9f, 7.6f, 12.7f, 9.95f, 12.7f, 14.05f, 9f, 16.4f), floatArrayOf(12.5f, 9.8f, 16f, 12f, 16f, 12f, 12.5f, 14.2f))
private val PauseHalves = arrayOf(floatArrayOf(8f, 7f, 8f, 7f, 8f, 17f, 8f, 17f), floatArrayOf(16f, 7f, 16f, 7f, 16f, 17f, 16f, 17f))

@Composable
internal fun PlayPause(playing: Boolean, label: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val reduced = LocalReducedMotion.current
    val form = animateFloatAsState(if (playing) 1f else 0f, spring(dampingRatio = .68f, stiffness = 520f), label = "Abspielen")
    val path = remember { Path() }
    Box(modifier.then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }), propagateMinConstraints = true) {
        Canvas(Modifier.size(24.dp).graphicsLayer { alpha = tint.alpha }) {
            val t = if (reduced) (if (playing) 1f else 0f) else form.value
            val unit = size.minDimension / 24f
            path.rewind()
            for (half in 0..1) for (corner in 0..3) {
                val x = lerp(PlayHalves[half][corner * 2], PauseHalves[half][corner * 2], t) * unit
                val y = lerp(PlayHalves[half][corner * 2 + 1], PauseHalves[half][corner * 2 + 1], t) * unit
                if (corner == 0) path.moveTo(x, y) else path.lineTo(x, y)
                if (corner == 3) path.close()
            }
            val color = tint.copy(alpha = 1f)
            drawPath(path, color)
            // The line around it rounds the corners, as thick as each of the two needs it.
            drawPath(path, color, style = Stroke(lerp(2f, 4f, t.coerceIn(0f, 1.2f)) * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Words that change in place: the new ones rise into the line the old ones leave, and the line finds its width. */
@Composable
internal fun SwapText(text: String, modifier: Modifier = Modifier, style: TextStyle = androidx.compose.material3.LocalTextStyle.current,
    color: Color = Color.Unspecified, maxLines: Int = 1) {
    if (LocalReducedMotion.current) {
        Text(text, modifier, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    AnimatedContent(text, modifier, transitionSpec = {
        (slideInVertically(spring(.8f, 460f)) { it / 2 } + fadeIn(tween(150, 40)))
            .togetherWith(slideOutVertically(spring(1f, 700f)) { -it / 2 } + fadeOut(tween(90)))
            .using(SizeTransform(clip = false) { _, _ -> spring(.9f, 520f) })
    }, contentAlignment = Alignment.CenterStart, label = "Text") {
        Text(it, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** A figure whose digits roll, upwards when it grows. Only the digits that change move. */
@Composable
internal fun Rolling(text: String, value: Float, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val figures = style.copy(fontFeatureSettings = "tnum")
    if (LocalReducedMotion.current) {
        Text(text, modifier.clearAndSetSemantics { contentDescription = text }, style = figures, color = color, maxLines = 1)
        return
    }
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        // Counted from the end, so the seconds stay the seconds when the hours fall away.
        text.forEachIndexed { index, digit ->
            androidx.compose.runtime.key(text.length - index) {
                AnimatedContent(digit to value, transitionSpec = {
                    val up = if (targetState.second >= initialState.second) 1 else -1
                    (slideInVertically(spring(.78f, 420f)) { it * up / 2 } + fadeIn(tween(140)))
                        .togetherWith(slideOutVertically(spring(1f, 520f)) { -it * up / 2 } + fadeOut(tween(110)))
                        .using(SizeTransform(clip = false) { _, _ -> spring(1f, 800f) })
                }, contentKey = { it.first }, label = "Ziffer") { Text(it.first.toString(), style = figures, color = color, maxLines = 1) }
            }
        }
    }
}

/** A part of a menu that is only there some of the time. It takes and gives back its room on one spring. */
@Composable
internal fun Reveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (LocalReducedMotion.current) {
        if (visible) Box(modifier) { content() }
        return
    }
    AnimatedVisibility(visible, modifier,
        enter = expandVertically(spring(.88f, 420f, IntSize(1, 1)), Alignment.Top) + fadeIn(tween(190, 50)),
        exit = shrinkVertically(spring(1f, 520f, IntSize(1, 1)), Alignment.Top) + fadeOut(tween(110)), label = "Teil") { content() }
}

/** The same for a mark inside a line of words: it opens up its own width. */
@Composable
internal fun Appear(visible: Boolean, gap: Dp = 0.dp, content: @Composable () -> Unit) {
    if (LocalReducedMotion.current) {
        if (visible) Box(Modifier.padding(end = gap)) { content() }
        return
    }
    val at = animateFloatAsState(if (visible) 1f else 0f, spring(.72f, 480f), label = "Zeichen")
    val there by remember { derivedStateOf { at.value > .001f } }
    if (visible || there) Box(Modifier.layout { measurable, constraints ->
        val own = measurable.measure(constraints)
        val open = at.value.coerceAtLeast(0f)
        layout(((own.width + gap.roundToPx()) * open).roundToInt(), own.height) {
            own.placeWithLayer(0, 0) {
                scaleX = open
                scaleY = open
                alpha = open.coerceAtMost(1f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
            }
        }
    }) { content() }
}

/** Something always laid out that springs up when it is [on], such as the mark on the chosen line. */
@Composable
internal fun Modifier.pop(on: Boolean): Modifier {
    if (LocalReducedMotion.current) return graphicsLayer { alpha = if (on) 1f else 0f }
    val at = animateFloatAsState(if (on) 1f else 0f, spring(if (on) .52f else 1f, if (on) 520f else 900f), label = "Haken")
    return graphicsLayer {
        alpha = at.value.coerceIn(0f, 1f)
        scaleX = .3f + .7f * at.value
        scaleY = scaleX
    }
}

/** What is touched gives a little. */
@Composable
internal fun Modifier.gives(source: InteractionSource, to: Float = .965f): Modifier {
    if (LocalReducedMotion.current) return this
    val pressed by source.collectIsPressedAsState()
    val give = animateFloatAsState(if (pressed) to else 1f, spring(dampingRatio = .6f, stiffness = 520f), label = "Druck")
    return graphicsLayer { scaleX = give.value; scaleY = scaleX }
}

/**
 * Something that closes its own gap before it is really taken away. What is left out of sight halfway,
 * such as a sheet that closes over it, still takes it away.
 */
@Composable
internal fun Parting(remove: () -> Unit, content: @Composable (leave: () -> Unit) -> Unit) {
    val gone by rememberUpdatedState(remove)
    val once = remember { booleanArrayOf(false) }
    fun finish() { if (!once[0]) { once[0] = true; gone() } }
    if (LocalReducedMotion.current) {
        content { finish() }
        return
    }
    val there = remember { MutableTransitionState(true) }
    AnimatedVisibility(there, enter = EnterTransition.None,
        exit = shrinkOut(spring(1f, 520f, IntSize(1, 1)), Alignment.CenterStart) + fadeOut(tween(120)) + scaleOut(tween(160), .86f)) {
        content { there.targetState = false }
    }
    LaunchedEffect(there.isIdle, there.targetState) { if (there.isIdle && !there.targetState) finish() }
    DisposableEffect(Unit) { onDispose { if (!there.targetState) finish() } }
}

private class Tone(var state: Any?, var from: Color, var shown: Color)

/**
 * [color], reached by fading whenever the [state] it stands for changes. When the whole app changes its
 * colours it simply goes along: that is a fade already, and one behind another would trail after it.
 */
@Composable
internal fun fading(color: Color, state: Any?, spec: AnimationSpec<Float> = tween(200)): Color {
    if (LocalReducedMotion.current) return color
    val tone = remember { Tone(state, color, color) }
    val share = remember(state) {
        Animatable(if (tone.state == state) 1f else 0f).also { tone.state = state; tone.from = tone.shown }
    }
    LaunchedEffect(share) { share.animateTo(1f, spec) }
    return lerp(tone.from, color, share.value).also { tone.shown = it }
}
