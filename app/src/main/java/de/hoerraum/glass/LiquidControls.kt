// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * How far a travelling droplet is drawn out by its own speed, 0 to 1. Call it while drawing.
 *
 * The speed is not observed, the value is: reading it draws every frame of the animation, so the
 * droplet eases back as it slows. A droplet placed by something else (the pages) would otherwise
 * stop being redrawn with the pages, part way, and rest drawn out.
 */
internal fun stretchOf(at: Animatable<Float, *>): Float {
    at.value
    return if (at.isRunning) (abs(at.velocity) / 14f).coerceAtMost(1f) else 0f
}

/** False for the copy of a switcher's items drawn on its solid pill; true for the copy on bare glass. */
val LocalLensHeld = compositionLocalOf { false }

/**
 * The body of floating glass: Material's container colour, as strong as the person set it. Painted
 * glass has to hide what scrolls under it by itself, so it is solid.
 */
@Composable
fun glassTint(): Color = with(MaterialTheme.colorScheme) {
    // Inside a page there is nothing to look through: a plain surface, not a coloured one.
    if (LocalGlassSource.current == null) return if (LocalOnGlass.current) fillOf(surfaceContainerHigh) else if (isLightSurface()) surfaceContainerLowest else surfaceContainerHigh
    val look = LocalGlassLook.current
    barColour().copy(alpha = if (look.refracts) .16f + .80f * look.tint else 1f)
}

/** The colour of the floating bars before any of it is seen through. */
@Composable
internal fun barColour(): Color = with(MaterialTheme.colorScheme) {
    if (isLightSurface()) lerp(surfaceContainerLowest, primaryContainer, .55f) else lerp(surfaceContainerHigh, primaryContainer, .45f)
}

/** True on a sheet or dialog that is glass itself. What lies on it is a lighter layer, not a second solid. */
val LocalOnGlass = compositionLocalOf { false }

/** [solid] on a page; on a glass sheet a thin wash, so the sheet stays one piece of glass. */
@Composable
fun fillOf(solid: Color): Color = when {
    !LocalOnGlass.current -> solid
    isLightSurface() -> Color.White.copy(alpha = .58f)
    else -> Color.White.copy(alpha = .075f)
}

/** The body of a large sheet of glass: enough colour to read on, whatever is behind it. */
@Composable
internal fun sheetTint(): Color = with(MaterialTheme.colorScheme) {
    val color = if (isLightSurface()) lerp(surfaceContainerLow, primaryContainer, .18f) else lerp(surfaceContainerLow, primaryContainer, .16f)
    color.copy(alpha = .58f + .34f * LocalGlassLook.current.tint)
}

/** A round or wide glass button. Pressed, it squishes into a rounded rectangle and swells a little. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    width: Dp = size,
    iconSize: Dp = 24.dp,
    tint: Color = glassTint(),
    iconColor: Color = MaterialTheme.colorScheme.onSurface,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val press = rememberGlassPress(source)
    Box(
        modifier
            .size(width, maxOf(size, 48.dp))
            .glassPanes {
                val body = Size(this.size.width, size.toPx()) * press.scale
                val corner = androidx.compose.ui.util.lerp(size.toPx() / 2f, pressedCorner(size).toPx(), press.squished)
                listOf(Pane(Rect(Offset(center.x - body.width / 2f, center.y - body.height / 2f), body), corner, tint))
            }
            .clickable(source, indication = null, role = Role.Button) { Haptics.play(Buzz.Tap); onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, Modifier.size(iconSize).graphicsLayer { scaleX = press.scale; scaleY = scaleX },
            tint = if (selected) MaterialTheme.colorScheme.primary else iconColor)
    }
}

/** A glass capsule button. [tint] colours the body for the one primary action on screen. */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = glassTint(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val corner = pressCorner(source, 26.dp)
    Row(
        modifier
            .height(52.dp)
            .liquidTouch(RoundedCornerShape(corner))
            .liquidGlass(corner, tint)
            .clip(RoundedCornerShape(corner))
            .clickable(source, indication = null, role = Role.Button) { Haptics.play(Buzz.Tap); onClick() }
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) { content() }
    }
}

/**
 * The droplet switcher, used for the floating tab bar and for segmented choices. A tap sends the
 * droplet across on a spring, stretched by its own speed. Holding lifts it into a glass lens that
 * rides under the finger and magnifies what it passes; letting go picks the choice beneath.
 *
 * The lens samples a recording of the page behind with the capsule and labels over it.
 *
 * With pages that can be swiped, give [position] (the pager's page plus its offset, read while
 * drawing) so the droplet travels with the swipe, [onDrag] so the pages follow a held droplet, and
 * [onHold] to know when it is held.
 */
@Composable
fun LiquidSwitcher(
    count: Int,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    vertical: Boolean = false,
    cornerRadius: Dp = height / 2,
    position: (() -> Float)? = null,
    onDrag: (suspend (Float) -> Unit)? = null,
    onHold: ((Boolean) -> Unit)? = null,
    item: @Composable (index: Int, selected: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val select by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selectedIndex)
    val reduced = LocalReducedMotion.current
    val reducedNow by rememberUpdatedState(reduced)
    val at = remember { Animatable(selectedIndex.toFloat(), 0.001f) }
    var held by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(
        if (held && !reduced) 1f else 0f,
        if (reduced) snap() else if (held) spring(dampingRatio = 0.6f, stiffness = 380f) else spring(dampingRatio = 1f, stiffness = 700f),
        visibilityThreshold = 0.001f,
        label = "lift"
    )
    LaunchedEffect(selectedIndex, held, reduced) {
        if (!held) {
            if (reduced) at.snapTo(selectedIndex.toFloat())
            else at.animateTo(selectedIndex.toFloat(), spring(dampingRatio = 0.8f, stiffness = 300f))
        }
    }

    val place by rememberUpdatedState(position)
    val drag by rememberUpdatedState(onDrag)
    LaunchedEffect(held) {
        // Letting go starts the pages' own way to rest, which one more step from here would break off.
        if (held) snapshotFlow { at.value }.collect { if (held) drag?.invoke(it) }
    }
    val hold by rememberUpdatedState(onHold)
    DisposableEffect(held) {
        if (held) hold?.invoke(true)
        onDispose { if (held) hold?.invoke(false) }
    }

    val lifted = remember { { lift } }
    val page = remember { GlassSource(open = true) }
    val dropColor = MaterialTheme.colorScheme.primary
    val inset = 5.dp

    // Where the droplet is, read in the draw phase so motion never recomposes.
    fun Density.drop(size: Size): Rect {
        val pad = inset.toPx()
        val main = if (vertical) size.height else size.width
        val cross = if (vertical) size.width else size.height
        val slot = (main - pad * 2) / count
        val raised = lift.coerceAtLeast(0f)
        val rest = cross - pad * 2
        val here = if (held) at.value else place?.invoke() ?: at.value
        val stretch = stretchOf(at)
        val along = slot * (1f + 0.3f * stretch) + 18.dp.toPx() * raised
        val across = rest * (1f - 0.1f * stretch) + minOf(rest * 0.6f, 30.dp.toPx()) * raised
        val c = pad + slot * (here + 0.5f)
        return if (vertical) {
            Rect(Offset(size.width / 2f - across / 2f, c - along / 2f), Size(across, along))
        } else {
            Rect(Offset(c - along / 2f, size.height / 2f - across / 2f), Size(along, across))
        }
    }

    // In a rounded column the droplet follows the column's corners; in a capsule it is a capsule.
    fun Density.dropRadius(d: Rect): Float =
        if (vertical) minOf((cornerRadius - inset).toPx(), d.minDimension / 2f) else d.minDimension / 2f

    // The items are laid out twice: in their own ink on the glass, and again in the pill's ink, clipped
    // to the pill. The pill's colour fades as the lens rises and settles; the ink changes over once, half
    // way, because ink that faded too would pass through the colour of its ground and vanish.
    val cells: @Composable (Modifier, Boolean) -> Unit = { cell, onPill ->
        repeat(count) { i ->
            Box(
                cell.then(
                    if (onPill) {
                        Modifier.clearAndSetSemantics {}
                    } else {
                        Modifier
                            .semantics { selected = i == current }
                            // For accessibility services; touches are handled by the gesture above.
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) { select(i) }
                    }
                ),
                contentAlignment = Alignment.Center
            ) {
                CompositionLocalProvider(LocalLensHeld provides !onPill) { item(i, onPill || i == current) }
            }
        }
    }
    val row: @Composable (Boolean) -> Unit = { onPill ->
        if (vertical) {
            Column(Modifier.fillMaxSize().padding(vertical = inset)) { cells(Modifier.weight(1f).fillMaxWidth(), onPill) }
        } else {
            Row(Modifier.fillMaxSize().padding(horizontal = inset)) { cells(Modifier.weight(1f).fillMaxHeight(), onPill) }
        }
    }

    Box(
        modifier
            .height(height)
            // The bar itself gives under a held finger; only the droplet inside it is kept calm.
            .liquidTug(vertical)
            .pointerInput(count, vertical) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pad = inset.toPx()
                    val slot = ((if (vertical) size.height else size.width) - pad * 2) / count
                    fun under(x: Float) = ((x - pad) / slot - 0.5f).coerceIn(0f, count - 1f)
                    fun along(o: Offset) = if (vertical) o.y else o.x
                    var x = along(down.position)
                    var travelled = 0f
                    var passing = under(x).roundToInt()
                    // Pick the droplet up where the pages have it, which may be part way across.
                    place?.let { here -> scope.launch { at.snapTo(here()) } }
                    fun follow() {
                        scope.launch {
                            if (reducedNow) at.snapTo(under(x))
                            else at.animateTo(under(x), spring(dampingRatio = 0.8f, stiffness = 700f))
                        }
                    }
                    val lifting = scope.launch {
                        delay(150)
                        held = true
                        Haptics.play(Buzz.Grab)
                        follow()
                    }
                    var released = false
                    try {
                        released = drag(down.id) { change ->
                            x = along(change.position)
                            travelled += abs(along(change.positionChange()))
                            if (travelled > viewConfiguration.touchSlop) held = true
                            if (held) {
                                change.consume()
                                val now = under(x).roundToInt()
                                if (now != passing) { passing = now; Haptics.play(Buzz.Detent) }
                                follow()
                            }
                        }
                    } finally {
                        lifting.cancel()
                        val moved = held
                        held = false
                        // A gesture the system took away still has to leave the pages on one of them.
                        if (released) {
                            Haptics.play(if (moved) Buzz.Drop else Buzz.Tap)
                            select(under(x).roundToInt())
                        } else if (moved) select(at.value.roundToInt().coerceIn(0, count - 1))
                    }
                }
            }
    ) {
        // Capsule, resting droplet and labels: this is what the lifted lens looks through.
        val lens: Density.(Size) -> LensShape = { size ->
            val d = drop(size)
            LensShape(d, dropRadius(d))
        }
        Box(
            Modifier
                .fillMaxSize()
                .underLens(page, lifted, lens)
                .liquidGlass(cornerRadius, glassTint())
        ) {
            row(false)
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    val p = drop(size)
                    val solid = (1f - lift).coerceIn(0f, 1f)
                    val round = CornerRadius(dropRadius(p))
                    drawRoundRect(dropColor.copy(alpha = solid), p.topLeft, p.size, round)
                    if (solid > 0.55f) clipPath(Path().apply { addRoundRect(RoundRect(p, round)) }) { this@drawWithContent.drawContent() }
                }
            ) { row(true) }
        }
        // The lens, drawn over everything, and past the capsule's edge.
        LiquidLens(lifted, page, lens)
    }
}
