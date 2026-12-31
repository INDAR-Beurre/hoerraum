package de.hoerraum

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import de.hoerraum.motion.Glide
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.motion.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** How far a page has come in from the right: 0 is outside, 1 covers what lies below. */
@Stable
internal class Push(open: Boolean) {
    val glide = Glide(if (open) 1f else 0f)
    val progress get() = glide.value
    val shown by derivedStateOf { glide.value > 0f }
    val covering by derivedStateOf { glide.value >= 1f }
}

/** A page below another one gives way to it, darkens a little, and is not drawn once it is covered. */
internal fun Modifier.beneath(above: () -> Float, covered: () -> Boolean) = whileTrue { !covered() }
    .graphicsLayer { translationX = -.24f * size.width * above().coerceIn(0f, 1f) }
    .drawWithContent {
        drawContent()
        val p = above().coerceIn(0f, 1f)
        if (p > 0f) drawRect(Color.Black, alpha = .22f * p)
    }

/**
 * A solid page that slides over the one below and back out again. The back gesture moves it along with
 * the finger, and letting go carries on from there. A [page] of null is closed.
 */
@Composable
internal fun <T : Any> PushPage(push: Push, page: T?, onTop: Boolean, back: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(page) }
    val open = page != null
    val close by rememberUpdatedState(back)
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    if (page != null) SideEffect { last = page }
    LaunchedEffect(open, reduced) {
        if (reduced) {
            push.glide.jump(if (open) 1f else 0f)
            if (!open) last = null
            return@LaunchedEffect
        }
        if (open) {
            // Built first, then moved, so the first frames have nothing else to do.
            withFrameNanos { }
            withFrameNanos { }
            push.glide.glideTo(1f, Motion.push())
        } else {
            while (!push.glide.glideTo(0f, Motion.push())) { }
            last = null
        }
    }
    PredictiveBackHandler(enabled = open && onTop) { events ->
        try {
            events.collect { push.glide.jump(1f - .2f * FastOutSlowInEasing.transform(it.progress)) }
            close()
        } catch (e: CancellationException) {
            // Also ends this way when something else closed the page, which then moves it itself.
            if (open) scope.launch { push.glide.glideTo(1f, Motion.push()) }
            throw e
        }
    }
    val current = page ?: last ?: return
    val ground = ink.background
    Box(modifier.fillMaxSize().whileTrue { push.shown }.graphicsLayer {
        val p = push.progress.coerceIn(0f, 1f)
        translationX = (1f - p) * size.width
        clip = p < 1f
        if (p < 1f) shape = RoundedCornerShape(30.dp * ((1f - p) * 8f).coerceAtMost(1f))
    }.pointerInput(Unit) { }.background(ground)) { key(current) { content(current) } }
}
