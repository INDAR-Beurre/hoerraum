package de.hoerraum.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val view = LocalView.current
    val startVisual by rememberUpdatedState(start)
    val endVisual by rememberUpdatedState(end)
    val startAction by rememberUpdatedState(onStart)
    val endAction by rememberUpdatedState(onEnd)

    LaunchedEffect(key, enabled) {
        settling?.cancel()
        offset = 0f
        passed = false
    }

    fun settle() {
        val at = offset
        val direction = if (at >= 0f) 1f else -1f
        val visual = if (direction > 0f) startVisual else endVisual
        val commit = visual != null && abs(at) >= threshold
        settling?.cancel()
        settling = scope.launch {
            val motion = Animatable(at)
            if (commit) {
                motion.animateTo(direction * maximum, tween(85)) { offset = value }
                view.tactile()
                if (direction > 0f) startAction() else endAction()
                delay(80)
            }
            motion.animateTo(0f, spring(dampingRatio = .72f, stiffness = 460f)) { offset = value }
            passed = false
        }
    }

    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pointerInput(key, enabled, start, end) {
        if (!enabled) return@pointerInput
        detectHorizontalDragGestures(
            onDragStart = {
                settling?.cancel()
                passed = false
            },
            onDragCancel = { settle() },
            onDragEnd = { settle() },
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
                    if (now) view.tactile()
                }
            }
        )
    }) {
        val width = with(density) { abs(offset).coerceAtLeast(0f).toDp() }
        if (offset > 0f && startVisual != null) {
            SwipeHint(startVisual!!, Modifier.align(Alignment.CenterStart).fillMaxHeight().width(width), false)
        } else if (offset < 0f && endVisual != null) {
            SwipeHint(endVisual!!, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(width), true)
        }
        Box(Modifier.graphicsLayer { translationX = offset }) { content() }
    }
}

@Composable
private fun SwipeHint(visual: SwipeVisual, modifier: Modifier, reversed: Boolean) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(visual.background).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (reversed) Arrangement.End else Arrangement.Start) {
        if (reversed) {
            Text(visual.label, color = visual.foreground, maxLines = 1,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(7.dp))
            Icon(visual.icon, null, tint = visual.foreground, modifier = Modifier.size(22.dp))
        } else {
            Icon(visual.icon, null, tint = visual.foreground, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(7.dp))
            Text(visual.label, color = visual.foreground, maxLines = 1,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
