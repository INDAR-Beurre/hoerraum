package de.hoerraum.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.hoerraum.motion.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

data class SwipeVisual(
    val label: String,
    val icon: ImageVector,
    val background: Color,
    val foreground: Color,
)

/** Gmail-style reveal: the row follows the finger, commits once, then springs back. */
@Composable
fun SwipeRow(
    key: Any?,
    enabled: Boolean,
    start: SwipeVisual?,
    end: SwipeVisual?,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val threshold = with(density) { 84.dp.toPx() }
    val maximum = with(density) { 132.dp.toPx() }
    var offset by remember(key) { mutableFloatStateOf(0f) }
    var passed by remember(key) { mutableStateOf(false) }
    var settling by remember(key) { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val startVisual by rememberUpdatedState(start)
    val endVisual by rememberUpdatedState(end)
    val startAction by rememberUpdatedState(onStart)
    val endAction by rememberUpdatedState(onEnd)
    val reducedNow by rememberUpdatedState(LocalReducedMotion.current)

    LaunchedEffect(key, enabled) {
        settling?.cancel()
        offset = 0f
        passed = false
    }

    fun settle(released: Boolean) {
        val at = offset
        val direction = if (at >= 0f) 1f else -1f
        val visual = if (direction > 0f) startVisual else endVisual
        val commit = released && visual != null && abs(at) >= threshold
        settling?.cancel()
        if (reducedNow) {
            if (commit) {
                if (direction > 0f) startAction() else endAction()
            }
            passed = false
            offset = 0f
            return
        }
        settling = scope.launch {
            val motion = Animatable(at)
            if (commit) {
                if (direction > 0f) startAction() else endAction()
                motion.animateTo(direction * maximum, tween(95)) { offset = value }
            }
            passed = false
            motion.animateTo(0f, spring(dampingRatio = .91f, stiffness = 510f)) {
                offset = if (direction > 0) value.coerceAtLeast(0f) else value.coerceAtMost(0f)
            }
        }
    }

    // Which side is open. The distance itself is only read while drawing.
    val side by remember(key) { derivedStateOf { if (offset > 0f) 1 else if (offset < 0f) -1 else 0 } }
    Box(modifier.fillMaxWidth().graphicsLayer {
        clip = side != 0
        shape = RowShape
    }.pointerInput(key, enabled) {
        if (!enabled) return@pointerInput
        detectHorizontalDragGestures(
            onDragStart = {
                settling?.cancel()
                passed = false
            },
            onDragCancel = { settle(false) },
            onDragEnd = { settle(true) },
            onHorizontalDrag = { change, amount ->
                val next = offset + amount
                offset = when {
                    next > 0f -> if (startVisual == null) 0f else next.coerceAtMost(maximum)
                    next < 0f -> if (endVisual == null) 0f else next.coerceAtLeast(-maximum)
                    else -> 0f
                }
                change.consume()
                val now = abs(offset) >= threshold
                if (now != passed) {
                    passed = now
                    Haptics.play(if (now) Buzz.Tap else Buzz.Detent)
                }
            }
        )
    }) {
        val visual = if (side > 0) startVisual else endVisual
        if (side != 0 && visual != null) SwipeReveal(visual, side < 0, { abs(offset) }, passed, threshold, maximum)
        Box(Modifier.graphicsLayer {
            translationX = offset
            scaleX = 1f - .022f * abs(offset) / maximum
            scaleY = 1f - .05f * abs(offset) / maximum
        }) { content() }
    }
}

private val RowShape = RoundedCornerShape(12.dp)

@Composable
private fun BoxScope.SwipeReveal(visual: SwipeVisual, reverse: Boolean, distance: () -> Float,
    passed: Boolean, threshold: Float, maximum: Float) {
    val reduced = LocalReducedMotion.current
    val pop = animateFloatAsState(if (passed) 1f else 0f, if (reduced) snap() else spring(.52f, 530f), label = "Wischschwelle")
    // Draw the reveal at the row's actual height, without remeasuring text on each drag.
    Canvas(Modifier.matchParentSize()) {
        val reveal = distance()
        drawRoundRect(visual.background, Offset(if (reverse) size.width - reveal else 0f, 0f),
            Size(reveal, size.height), CornerRadius(12.dp.toPx()), alpha = .72f + .28f * pop.value.coerceIn(0f, 1f))
    }
    Row(Modifier.align(if (reverse) Alignment.CenterEnd else Alignment.CenterStart)
        .width(132.dp).padding(horizontal = 10.dp).graphicsLayer {
            val reveal = distance()
            translationX = (if (reverse) -1 else 1) * (reveal - maximum) * .32f
            alpha = ((reveal / threshold - .25f) * 2f).coerceIn(0f, 1f)
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val icon: @Composable () -> Unit = {
            Icon(visual.icon, null, tint = visual.foreground, modifier = Modifier.size(22.dp).graphicsLayer {
                if (!reduced) {
                    scaleX = .76f + .36f * pop.value
                    scaleY = scaleX
                    rotationZ = (if (reverse) 1f else -1f) * 26f * (1f - pop.value)
                }
            })
        }
        if (!reverse) icon()
        Text(visual.label, color = visual.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp)
                .graphicsLayer { alpha = ((distance() - threshold) / (maximum - threshold)).coerceIn(0f, 1f) })
        if (reverse) icon()
    }
}
