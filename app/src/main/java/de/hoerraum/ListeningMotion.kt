package de.hoerraum

import de.hoerraum.ui.QuietButton
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import de.hoerraum.glass.LocalGlassLook
import de.hoerraum.glass.LocalGlassSource
import de.hoerraum.glass.liquidGlass
import de.hoerraum.motion.LocalReducedMotion
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// Identity matters here. Two identical swipes must restart the acknowledgement and undo timeout.
internal class ListeningChange(val id: String, val heard: Boolean, val manual: Boolean?, val completed: Boolean)

@Composable
internal fun ListeningFeedback(lib: Library, modifier: Modifier = Modifier) {
    val change = lib.lastChange
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(change) {
        if (change == null) return@LaunchedEffect
        delay(accessibility?.calculateRecommendedTimeoutMillis(3200, containsIcons = true,
            containsText = true, containsControls = true) ?: 3200)
        if (lib.lastChange === change) lib.lastChange = null
    }
    val reduced = LocalReducedMotion.current
    AnimatedContent(change, modifier = modifier, contentAlignment = Alignment.Center,
        transitionSpec = {
            if (reduced) EnterTransition.None.togetherWith(ExitTransition.None).using(null)
            else (slideInVertically(spring(.82f, 460f)) { it / 2 } + scaleIn(initialScale = .87f) + fadeIn(tween(125)))
                .togetherWith(slideOutVertically(tween(145)) { it / 3 } + fadeOut(tween(120)))
                .using(null)
        }, label = "Hörstatus") { event ->
        if (event == null) return@AnimatedContent
        val glass = LocalGlassSource.current != null && LocalGlassLook.current.refracts
        Surface(if (glass) Modifier.liquidGlass(26.dp, ink.inverseSurface.copy(alpha = .74f)) else Modifier, shape = CircleShape,
            color = if (glass) Color.Transparent else ink.inverseSurface, shadowElevation = if (glass) 0.dp else 5.dp) {
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 14.dp, end = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListeningGlyph(event.heard)
                Text(if (event.heard) tr(R.string.heard) else tr(R.string.unheard), style = type.titleSmall, color = ink.inverseOnSurface)
                QuietButton(onClick = { lib.undoListening(event) }) { Text(tr(R.string.undo), color = ink.inversePrimary) }
            }
        }
    }
}

@Composable
private fun ListeningGlyph(heard: Boolean) {
    val reduced = LocalReducedMotion.current
    val progress = remember(reduced) { Animatable(if (reduced) 1f else 0f) }
    val color = ink.inversePrimary
    LaunchedEffect(reduced) {
        if (reduced) progress.snapTo(1f)
        else progress.animateTo(1f, tween(440, easing = LinearOutSlowInEasing))
    }
    Canvas(Modifier.size(26.dp)) {
        val p = progress.value
        val w = size.width
        val stroke = w * .082f
        drawCircle(color, radius = w * (.22f + .27f * p), alpha = .32f * (1f - p), style = Stroke(stroke))
        if (heard) {
            val a = Offset(.19f * w, .51f * w)
            val b = Offset(.42f * w, .73f * w)
            val c = Offset(.84f * w, .27f * w)
            drawLine(color, a, a + (b - a) * (p / .36f).coerceAtMost(1f), stroke, StrokeCap.Round)
            if (p > .36f) drawLine(color, b, b + (c - b) * ((p - .36f) / .64f), stroke, StrokeCap.Round)
        } else {
            drawArc(color, 150f, -275f * p, false, topLeft = Offset(.18f*w, .18f*w),
                size = size * .64f, style = Stroke(stroke, cap = StrokeCap.Round))
            val tip = Offset(.31f*w, .23f*w)
            drawLine(color, tip, tip + Offset(.17f*w, -.09f*w)*p, stroke, StrokeCap.Round)
            drawLine(color, tip, tip + Offset(.09f*w, .17f*w)*p, stroke, StrokeCap.Round)
        }
    }
}

@Composable
internal fun LazyItemScope.MovingRow(late: Boolean = false, content: @Composable () -> Unit) {
    if (LocalReducedMotion.current) {
        Column { content() }
        return
    }
    // [late] waits until what stood in the same place is gone.
    Column(Modifier.animateItem(fadeInSpec = tween(165, if (late) 150 else 0), placementSpec = spring(.9f, 450f),
        fadeOutSpec = tween(165))) { content() }
}
