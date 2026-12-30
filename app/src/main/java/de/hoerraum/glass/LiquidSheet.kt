// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import de.hoerraum.motion.Glide
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import de.hoerraum.motion.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Heights a sheet rests at, as shares of the screen. */
private const val Medium = 0.64f
private const val Large = 0.92f

enum class SheetSize {
    /** As tall as its content: a few choices. */
    Fit,

    /** Opens part way and grows when pulled up. */
    Medium,

    /** Opens tall: a page of text. */
    Large
}

@Stable
private class SheetMotion {
    val shown = Glide(0f)
    var size by mutableStateOf(SheetSize.Medium)

    /** The measured height of the content, as a share of the screen. Only for [SheetSize.Fit]. */
    var natural by mutableFloatStateOf(0f)

    val rest get() = when (size) {
        SheetSize.Fit -> natural
        SheetSize.Medium -> Medium
        SheetSize.Large -> Large
    }
    val top get() = if (size == SheetSize.Fit) natural else Large

    fun drag(delta: Float, screen: Float) {
        val next = shown.value - delta / screen
        // The heights where letting go would lead somewhere else can be felt.
        fun passed(at: Float) = shown.value > at != next > at
        if (passed(top / 3f) || size != SheetSize.Fit && passed(Medium)) Haptics.play(Buzz.Press)
        // Past the top detent the sheet resists.
        shown.jump((if (next > top) shown.value - delta / screen * .15f else next).coerceAtLeast(0f))
    }

    /** How far the content has been scrolled, for the soft edge under the title. */
    var scrolled by mutableFloatStateOf(0f)

    /** Where it last came to rest or was sent to, whatever it is doing right now. */
    private var detent = Float.NaN
    val home get() = if (size == SheetSize.Fit || detent.isNaN()) rest else detent

    fun arriveAt(share: Float) { detent = share }

    val resting get() = abs(shown.value - top) < .001f || size != SheetSize.Fit && abs(shown.value - Medium) < .001f

    /** Where a flick would carry it, then the nearest resting height to that. */
    suspend fun release(velocity: Float, screen: Float, dismiss: () -> Unit) {
        val projected = shown.value - velocity / screen * .18f
        val target = (if (size == SheetSize.Fit) listOf(0f, top) else listOf(0f, Medium, Large))
            .minBy { abs(it - projected) }
        if (target == 0f) { Haptics.play(Buzz.Drop); dismiss() } else arriveAt(target)
        shown.glideTo(target, Motion.sheet(), -velocity / screen)
    }
}

/**
 * A sheet that rises from the bottom on one spring, follows the finger from anywhere on it and keeps
 * its speed when let go. Its height and place are read in layout, so moving it recomposes nothing.
 */
@Composable
fun LiquidSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    size: SheetSize = SheetSize.Medium,
    /** Set on a page inside another one: back returns there. Close, a tap outside and a pull still close everything. */
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val motion = remember { SheetMotion() }
    val shown = motion.shown
    var present by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val dismissed by rememberUpdatedState(onDismiss)
    val back by rememberUpdatedState(onBack)
    motion.size = size
    // On its way out it no longer listens: a late grab must not hold up or revive it.
    val live by rememberUpdatedState(visible)

    LaunchedEffect(visible, size) {
        if (visible) {
            present = true
            // The content is composed and measured first, so the first moving frame has nothing else to do.
            withFrameNanos { }
            withFrameNanos { }
            if (size == SheetSize.Fit) snapshotFlow { motion.natural }.first { it > 0f }
            motion.arriveAt(motion.rest)
            shown.glideTo(motion.rest, Motion.sheet())
            // Content that grows or shrinks while open takes the sheet along.
            if (size == SheetSize.Fit) snapshotFlow { motion.natural }.collect { shown.glideTo(it, Motion.sheet()) }
        } else if (present) {
            // A last push from the finger that let it go may cut in. It still has to be gone before it is taken away.
            while (!shown.glideTo(0f, Motion.sheet())) { }
            present = false
            motion.natural = 0f
        }
    }
    if (!present) return
    val source = LocalGlassSource.current
    val glass = source != null && LocalGlassLook.current.refracts
    val body = sheetTint()
    // The sheet has to look at another part of the page wherever it is.
    val moved: () -> Unit = remember { { shown.value } }

    PredictiveBackHandler(enabled = visible) { events ->
        val start = shown.value
        fun settle() = scope.launch { shown.glideTo(motion.home, Motion.sheet()) }
        try {
            events.collect { shown.jump(start * (1f - 0.12f * it.progress)) }
            val up = back
            if (up == null) dismissed() else {
                up()
                // Both pages can have the same size, and then nothing else brings the sheet up again.
                settle()
            }
        } catch (e: CancellationException) {
            if (live) settle()
            throw e
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        val screen = with(LocalDensity.current) { screenHeight.toPx() }
        val dim = remember { { (shown.value / motion.rest.coerceAtLeast(.2f)).coerceIn(0f, 1f) } }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = 0.36f * dim()) }
                // A sheet on its way out lets taps through, so it can be called back at once.
                .then(if (visible) Modifier.pointerInput(Unit) { detectTapGestures { dismissed() } } else Modifier)
        )
        // Dragging the content itself: down from its top moves the sheet, up from part way opens it first.
        val nested = remember(screen) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (!live || source != NestedScrollSource.UserInput || available.y >= 0f || shown.value >= motion.top) return Offset.Zero
                    val before = shown.value
                    shown.jump((before - available.y / screen).coerceAtMost(motion.top))
                    return Offset(0f, (before - shown.value) * screen)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    motion.scrolled = (motion.scrolled - consumed.y).coerceAtLeast(0f)
                    if (!live || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                    motion.drag(available.y, screen)
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!live || motion.resting) return Velocity.Zero
                    motion.release(available.y, screen) { dismissed() }
                    return available
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, ((Large - shown.value) * screen).roundToInt()) }
                // A tablet gets a sheet in the middle, not one stretched from edge to edge.
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .height(screenHeight * Large)
                // Words behind words are never decoration: the glass blurs them away, and without it the sheet is solid.
                .then(if (glass) Modifier.frosted(source, 20.dp, 30.dp, body, isLightSurface(), moved) else Modifier)
                .clip(SheetShape)
                .then(if (glass) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow))
                .nestedScroll(nested)
                .draggable(
                    orientation = Orientation.Vertical,
                    enabled = visible,
                    state = rememberDraggableState { if (live) motion.drag(it, screen) },
                    onDragStopped = { velocity -> if (live) scope.launch { motion.release(velocity, screen) { dismissed() } } }
                )
                .pointerInput(Unit) { detectTapGestures { } }
                .semantics {
                    paneTitle = title
                    dismiss { dismissed(); true }
                }
        ) {
            CompositionLocalProvider(LocalOnGlass provides glass, LocalGlassSource provides null) { Column(Modifier.layout { measurable, constraints ->
                val fit = motion.size == SheetSize.Fit
                val limit = (screen * if (fit) Large else shown.value.coerceIn(Medium, Large)).roundToInt()
                    .coerceAtMost(constraints.maxHeight)
                val placeable = measurable.measure(constraints.copy(minHeight = if (fit) 0 else limit, maxHeight = limit))
                if (fit) motion.natural = placeable.height / screen
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }) {
                // Grabber: shows the sheet can be dragged; a tap switches detent.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .pointerInput(Unit) {
                            detectTapGestures {
                                if (live && motion.size != SheetSize.Fit) scope.launch {
                                    motion.arriveAt(if (shown.value > (Medium + Large) / 2) Medium else Large)
                                    shown.glideTo(motion.home, Motion.sheet())
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(36.dp, 4.dp)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f), CircleShape)
                    )
                }
                // Title at the start, the way out at the end.
                Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp).height(56.dp)) {
                    val inside = onBack != null
                    if (inside) IconButton(onClick = { Haptics.play(Buzz.Tap); back?.invoke() }, Modifier.align(Alignment.CenterStart).offset(x = (-12).dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        title,
                        Modifier.align(Alignment.CenterStart).padding(start = if (inside) 36.dp else 0.dp, end = 60.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    GlassIconButton(Icons.Rounded.Close, "Schließen", Modifier.align(Alignment.CenterEnd),
                        size = 44.dp, iconSize = 21.dp, tint = fillOf(MaterialTheme.colorScheme.surfaceContainerHigh)) { dismissed() }
                }
                Box {
                    Column((if (glass) Modifier.fadeUnderTitle { motion.scrolled } else Modifier).navigationBarsPadding()) { content() }
                    // Only once something has moved up under the title.
                    LaunchedEffect(title) { motion.scrolled = 0f }
                    if (!glass) ScrollFade(MaterialTheme.colorScheme.surfaceContainerLow, Modifier.fillMaxWidth().height(12.dp)
                        .graphicsLayer { alpha = (motion.scrolled / 12.dp.toPx()).coerceIn(0f, 1f) })
                }
            } }
        }
    }
}

/** On glass there is no ground to fade into: what scrolls up under the title thins out by itself. */
private fun Modifier.fadeUnderTitle(scrolled: () -> Float): Modifier = graphicsLayer {
    compositingStrategy = if (scrolled() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val height = 14.dp.toPx()
    val amount = (scrolled() / height).coerceIn(0f, 1f)
    if (amount > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - amount), Color.Black), 0f, height),
        size = Size(size.width, height), blendMode = BlendMode.DstIn)
}

private val SheetShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
