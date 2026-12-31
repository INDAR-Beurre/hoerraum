// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.draw.drawBehind
import de.hoerraum.glass.isLightSurface
import de.hoerraum.glass.stretchOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.hoerraum.glass.liquidTug
import de.hoerraum.glass.LensShape
import de.hoerraum.glass.LiquidLens
import de.hoerraum.glass.LocalGlassLook
import de.hoerraum.glass.GlassSource
import de.hoerraum.glass.underLens
import de.hoerraum.glass.fillOf
import de.hoerraum.glass.rememberLift
import de.hoerraum.motion.LocalReducedMotion
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Material's in-content controls with Apple forms. They sit in the content layer, so they are solid;
 * while held, a thumb or pill lifts into the same glass lens as the tab bar's droplet.
 * Colours all come from the Material colour scheme.
 */

/**
 * A thumb's colour, as the tab bar's pill has it: thinning evenly as the lens rises, back as it
 * settles. The thumb is the lens's own size all the way, so the two are one body going up and down.
 */
private fun thumbAlpha(lift: Float) = (1f - lift).coerceIn(0f, 1f)

/** A round shadow that fades with its thumb. Alpha is applied per draw, so nothing clips the tail. */
private fun Modifier.fadingShadow(elevation: Dp, opacity: () -> Float): Modifier = graphicsLayer {
    alpha = opacity()
    shadowElevation = elevation.toPx()
    shape = CircleShape
    clip = false
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Switch: a wide capsule whose thumb lifts into a lens while pressed, and can be dragged across. */
@Composable
fun GlassSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val track = fading(if (checked) scheme.primary else scheme.outlineVariant.copy(alpha = 0.55f), checked)
    val dragged by source.collectIsDraggedAsState()
    // Where the finger has carried the thumb, 0 to 1; null when it is not being dragged.
    var finger by remember { mutableStateOf<Float?>(null) }
    val reduced = LocalReducedMotion.current
    val at = animateFloatAsState(
        finger ?: if (checked) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = 0.72f, stiffness = 420f), 0.001f, label = "at"
    )
    val lift = rememberLift(pressed || dragged)
    // On dark, a white thumb would make what is off the brightest thing in the list.
    val dim = !checked && !isLightSurface()
    val thumb = fading(if (checked) scheme.onPrimary else if (dim) scheme.onSurfaceVariant else Color.White, checked)
    val travel = with(LocalDensity.current) { 24.dp.toPx() }
    Box(
        modifier
            .liquidTug(maxX = 6.dp, maxY = 5.dp)
            .semantics { contentDescription = label }
            .toggleable(checked, source, indication = null, role = Role.Switch) { Haptics.play(if (it) Buzz.On else Buzz.Off); onCheckedChange(it) }
            .draggable(
                orientation = Orientation.Horizontal,
                interactionSource = source,
                state = rememberDraggableState { delta ->
                    val before = finger ?: 0f
                    val now = (before + delta / travel).coerceIn(0f, 1f)
                    if (before > 0.5f != now > 0.5f) Haptics.play(if (now > 0.5f) Buzz.On else Buzz.Off)
                    finger = now
                },
                onDragStarted = { finger = if (checked) 1f else 0f },
                onDragStopped = {
                    val on = (finger ?: 0f) > 0.5f
                    finger = null
                    if (on != checked) onCheckedChange(on)
                }
            )
            .size(64.dp, 48.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // A track this tall would flood the droplet. Drawn smaller in the middle and full size at the
        // rim, it shows the glass at its edges, as the slider's does, and the middle stays light.
        fun Density.drop(): Size {
            val up = lift().coerceAtLeast(0f)
            return Size(36.dp.toPx() + 18.dp.toPx() * up, 26.dp.toPx() + 14.dp.toPx() * up)
        }
        val lens: Density.(Size) -> LensShape = { size ->
            val (w, h) = drop()
            val x = 20.dp.toPx() + travel * at.value
            LensShape(Rect(Offset(x - w / 2f, (size.height - h) / 2f), Size(w, h)))
        }
        val under = remember { GlassSource(open = true) }
        Box(Modifier.matchParentSize().underLens(under, lift, lens), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.size(64.dp, 30.dp).clip(CircleShape).background(track).border(softBorder(), CircleShape))
        }
        LiquidLens(lift, under, lens)
        // Over the lens, which does not record it: under, it would stay hidden until the lens had gone.
        Box(
            Modifier
                .offset { IntOffset((2.dp + 24.dp * at.value).roundToPx(), 0) }
                .size(36.dp, 26.dp)
                .graphicsLayer {
                    val d = drop()
                    scaleX = d.width / size.width
                    scaleY = d.height / size.height
                }
                .fadingShadow(2.dp) { thumbAlpha(lift()) }
                .background(thumb, CircleShape)
                .border(1.dp, Color.White.copy(alpha = if (dim) 0.2f else 0.8f), CircleShape)
        )
    }
}

/** Slider: a thin filled track and a capsule thumb that lifts into a lens. [steps] as Material. */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    marks: Int = 20,
    tickMarks: List<Float> = emptyList(),
    onFinished: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onFinished)
    var held by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val sway = 12.dp * LocalGlassLook.current.sway
    val span = range.endInclusive - range.start
    val share = ((value - range.start) / span).coerceIn(0f, 1f)
    fun valueAt(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val snapped = if (steps > 0) (f * (steps + 1)).roundToInt() / (steps + 1f) else f
        return range.start + snapped * span
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .liquidTug(maxX = 8.dp, maxY = sway)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range, steps)
                setProgress { change(it.coerceIn(range.start, range.endInclusive)); finish(); true }
            }
    ) {
        val thumbWidth = 38.dp
        val travel = maxWidth - thumbWidth
        val travelPx = with(LocalDensity.current) { travel.toPx() }
        val halfPx = with(LocalDensity.current) { thumbWidth.toPx() / 2f }
        // The finger's place along the travel, kept apart from the value so steps do not swallow drags.
        var finger by remember { mutableStateOf(0f) }
        // Twenty marks to feel on the way, and something firmer at both ends.
        fun feel(from: Float, to: Float) {
            val a = from.coerceIn(0f, 1f)
            val b = to.coerceIn(0f, 1f)
            if (a == b) return
            if (b == 0f || b == 1f) Haptics.play(Buzz.Edge)
            else if ((a * marks).toInt() != (b * marks).toInt()) Haptics.play(Buzz.Detent)
        }
        val lift = rememberLift(held)
        val reduced = LocalReducedMotion.current
        // Where the thumb is drawn: on the tab bar's springs, close behind a finger and softer to rest.
        val at = remember { Animatable(share, 0.001f) }
        // Under a dragging finger it sits where the finger is: a spring restarted by every move never
        // gets under way, and the thumb would stand still until the finger did.
        LaunchedEffect(share, held, dragging, reduced) {
            if (reduced || (dragging && steps == 0)) at.snapTo(share)
            else at.animateTo(share, spring(dampingRatio = 0.8f, stiffness = if (held) 700f else 300f))
        }
        fun Density.drop(): Size {
            val up = lift().coerceAtLeast(0f)
            val stretch = stretchOf(at)
            return Size(
                thumbWidth.toPx() * (1f + 0.3f * stretch) + 18.dp.toPx() * up,
                24.dp.toPx() * (1f - 0.1f * stretch) + 16.dp.toPx() * up
            )
        }
        Box(
            Modifier
                .matchParentSize()
                // Lifted from the moment of touch. A scroll that takes the gesture changes nothing.
                .pointerInput(travelPx, range, steps) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        held = true
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
                        if (start != null) {
                            dragging = true
                            Haptics.play(Buzz.Grab)
                            finger = (start.position.x - halfPx) / travelPx
                            change(valueAt(finger))
                            horizontalDrag(start.id) {
                                val before = finger
                                finger += it.positionChange().x / travelPx
                                feel(before, finger)
                                it.consume()
                                change(valueAt(finger))
                            }
                            Haptics.play(Buzz.Drop)
                        } else {
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && !up.pressed && !up.isConsumed) {
                                Haptics.play(Buzz.Tap)
                                change(valueAt((up.position.x - halfPx) / travelPx))
                            }
                        }
                        finish()
                        dragging = false
                        held = false
                    }
                }
        )
        // A track this thin only reaches the rim if the rim bends hard; the middle stays flat.
        val lens: Density.(Size) -> LensShape = { size ->
            val (w, h) = drop()
            val x = halfPx + travelPx * at.value
            LensShape(Rect(Offset(x - w / 2f, (size.height - h) / 2f), Size(w, h)))
        }
        val under = remember { GlassSource(open = true) }
        Box(Modifier.matchParentSize().underLens(under, lift, lens), contentAlignment = Alignment.CenterStart) {
            Box(
                Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.32f))
            ) {
                val fill = scheme.primary
                val filledTick = scheme.onPrimary.copy(alpha = 0.55f)
                val emptyTick = scheme.onSurfaceVariant.copy(alpha = 0.55f)
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val filledEnd = halfPx + travelPx * at.value
                        drawRect(fill, size = Size(filledEnd, size.height))
                        if (tickMarks.isNotEmpty()) {
                            val tickWidth = 2.dp.toPx()
                            for (tick in tickMarks) {
                                if (tick <= 0f || tick >= 1f) continue
                                val x = halfPx + travelPx * tick
                                drawRect(
                                    color = if (x <= filledEnd) filledTick else emptyTick,
                                    topLeft = Offset(x - tickWidth / 2f, 0f),
                                    size = Size(tickWidth, size.height),
                                )
                            }
                        }
                    }
                )
            }
        }
        LiquidLens(lift, under, lens)
        // Over the lens, which does not record it: under, it would stay hidden until the lens had gone.
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((travelPx * at.value).roundToInt(), 0) }
                .size(thumbWidth, 24.dp)
                .graphicsLayer {
                    val d = drop()
                    scaleX = d.width / size.width
                    scaleY = d.height / size.height
                }
                .fadingShadow(3.dp) { thumbAlpha(lift()) }
                .background(Color.White, CircleShape)
        )
    }
}

/**
 * Segmented button, button group and text tabs: one track with a pill that slides to the choice.
 * Holding lifts the pill into a lens that rides under the finger, as on the tab bar.
 */
@Composable
fun GlassSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val select by rememberUpdatedState(onSelect)
    val chosen by rememberUpdatedState(selected)
    val count = options.size
    val reduced = LocalReducedMotion.current
    val reducedNow by rememberUpdatedState(reduced)
    val at = remember { Animatable(selected.toFloat(), 0.001f) }
    var held by remember { mutableStateOf(false) }
    val lift = rememberLift(held)
    val pill = scheme.primary
    LaunchedEffect(selected, held, reduced) {
        if (!held) {
            if (reduced) at.snapTo(selected.toFloat())
            else at.animateTo(selected.toFloat(), spring(dampingRatio = 0.8f, stiffness = 420f))
        }
    }
    Box(
        modifier.fillMaxWidth().height(44.dp)
            .liquidTug(maxX = 8.dp, maxY = 6.dp)
            .pointerInput(count) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pad = 3.dp.toPx()
                    val slot = (size.width - pad * 2) / count
                    fun under(x: Float) = ((x - pad) / slot - 0.5f).coerceIn(0f, count - 1f)
                    var x = down.position.x
                    var travelled = 0f
                    var passing = under(x).roundToInt()
                    fun follow() {
                        scope.launch {
                            if (reducedNow) at.snapTo(under(x))
                            else at.animateTo(under(x), spring(dampingRatio = 0.8f, stiffness = 700f))
                        }
                    }
                    val hold = scope.launch {
                        delay(100)
                        held = true
                        Haptics.play(Buzz.Press)
                        follow()
                    }
                    val released = drag(down.id) { change ->
                        x = change.position.x
                        travelled += abs(change.positionChange().x)
                        if (travelled > viewConfiguration.touchSlop) held = true
                        if (held) {
                            change.consume()
                            val now = under(x).roundToInt()
                            if (now != passing) { passing = now; Haptics.play(Buzz.Detent) }
                            follow()
                        }
                    }
                    hold.cancel()
                    if (released) {
                        val choice = under(x).roundToInt()
                        if (choice != chosen) Haptics.play(Buzz.Tap)
                        select(choice)
                    }
                    held = false
                }
            }
    ) {
        val lens: Density.(Size) -> LensShape = { size ->
            val pad = 3.dp.toPx()
            val slot = (size.width - pad * 2) / count
            val up = lift().coerceAtLeast(0f)
            val stretch = stretchOf(at)
            val w = slot * (1f + 0.25f * stretch) + 18.dp.toPx() * up
            val h = size.height - pad * 2 + 26.dp.toPx() * up
            val x = pad + slot * (at.value + 0.5f)
            LensShape(Rect(Offset(x - w / 2f, (size.height - h) / 2f), Size(w, h)))
        }
        val under = remember { GlassSource(open = true) }
        Box(
            Modifier.matchParentSize().underLens(under, lift, lens).clip(CircleShape)
                .background(fillOf(scheme.surfaceContainerHigh))
                .border(softBorder(), CircleShape).padding(3.dp)
        ) {
            // The labels twice: in grey and primary on the track, and in the pill's ink, clipped to the
            // pill. The pill fades as the lens rises; the ink changes over once, half way, so it never
            // passes through the colour of its ground.
            val labels: @Composable (Boolean) -> Unit = { onPill ->
                Row(Modifier.fillMaxSize()) {
                    options.forEachIndexed { i, name ->
                        Box(
                            Modifier.weight(1f).fillMaxHeight().then(
                                if (onPill) {
                                    Modifier.clearAndSetSemantics {}
                                } else {
                                    Modifier
                                        .semantics { this.selected = i == selected }
                                        // For accessibility services; touches are handled by the gesture above.
                                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { select(i) }
                                }
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                name, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                                color = if (onPill) scheme.onPrimary else fading(
                                    if (i == selected) scheme.primary else scheme.onSurfaceVariant, i == selected)
                            )
                        }
                    }
                }
            }
            labels(false)
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    val solid = (1f - lift()).coerceIn(0f, 1f)
                    val slot = size.width / count
                    val middle = Offset(slot * (at.value + 0.5f), size.height / 2f)
                    val half = Offset(slot, size.height) / 2f
                    val p = Rect(middle - half, middle + half)
                    val round = CornerRadius(p.minDimension / 2f)
                    drawRoundRect(pill.copy(alpha = solid), p.topLeft, p.size, round)
                    if (solid > 0.55f) clipPath(Path().apply { addRoundRect(RoundRect(p, round)) }) { this@drawWithContent.drawContent() }
                }
            ) { labels(true) }
        }
        LiquidLens(lift, under, lens)
    }
}
