package de.hoerraum

import android.os.SystemClock
import android.graphics.PointF
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.LayoutModifierNode
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import de.hoerraum.motion.Glide
import de.hoerraum.motion.LocalReducedMotion
import de.hoerraum.motion.Motion
import de.hoerraum.ui.Buzz
import de.hoerraum.ui.Haptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The mini player and the full player are one body: 0 is docked over the tab bar, 1 fills the screen.
 * Finger, back gesture and spring all move the same value, and it is only read while placing or drawing.
 */
@Stable
internal class PlayerStage(open: Boolean) {
    val glide = Glide(if (open) 1f else 0f)
    val progress get() = glide.value
    val shown by derivedStateOf { glide.value > 0f }

    /**
     * How far the card has grown. It first covers the mini player where that stands, and only then moves.
     * It is there a little before the spring is, whose last pixels would be seen creeping.
     */
    val reach get() = ((progress - Cover) / (Arrived - Cover)).coerceIn(0f, 1f)

    /** The page behind is neither drawn, touched nor read aloud while this is true. */
    val covering by derivedStateOf { glide.value >= 1f }

    private var root: LayoutCoordinates? = null
    private var page: LayoutCoordinates? = null
    private var cover: LayoutCoordinates? = null
    var dock by mutableStateOf(Rect.Zero)
        private set
    var coverSide by mutableIntStateOf(0)
        private set
    private var handoff = 0f
    private val travel get() = dock.top.coerceAtLeast(200f)

    fun rootAt(at: LayoutCoordinates) { root = at }
    fun pageAt(at: LayoutCoordinates) { page = at }
    fun coverAt(at: LayoutCoordinates) { cover = at }

    /** Known from measuring alone, so the large image can load before the player is first shown. */
    fun coverMeasured(width: Int) { coverSide = width }

    /** Nothing is loaded any more: put it away at once. */
    fun close() = glide.jump(0f)
    fun dockAt(at: LayoutCoordinates) {
        val box = root?.takeIf { it.isAttached } ?: return
        if (at.isAttached) dock = box.localBoundingBoxOf(at, clipBounds = false)
    }

    /** Where a part of the page is, without the page's own movement. */
    fun onPage(at: LayoutCoordinates): Offset {
        val box = page?.takeIf { it.isAttached } ?: return Offset.Zero
        return if (at.isAttached) box.localPositionOf(at, Offset.Zero) else Offset.Zero
    }

    val pageSize get() = page?.takeIf { it.isAttached }?.size

    /** Where the cover rests in the open player, or null until it has been laid out. */
    fun coverRect(): Rect? {
        val box = page?.takeIf { it.isAttached } ?: return null
        val art = cover?.takeIf { it.isAttached } ?: return null
        return box.localBoundingBoxOf(art, clipBounds = false).takeIf { it.width > 0f }
    }

    /** A dragged player never quite reaches either end, so the node under the finger stays in place. */
    fun drag(delta: Float) = glide.jump((progress - delta / travel).coerceIn(.002f, .998f))

    suspend fun release(velocity: Float, open: Boolean, setOpen: (Boolean) -> Unit) {
        val speed = -velocity / travel
        val projected = progress + speed * .12f
        val stay = if (open) projected > .82f else projected > .14f
        if (stay == open) glide.glideTo(if (open) 1f else 0f, Motion.player(), speed)
        else { handoff = speed; Haptics.play(Buzz.Drop); setOpen(stay) }
    }

    suspend fun settle(open: Boolean, reduced: Boolean = false) {
        val speed = handoff
        handoff = 0f
        if (reduced) glide.jump(if (open) 1f else 0f)
        else glide.glideTo(if (open) 1f else 0f, Motion.player(), speed)
    }
}

/** Swipe the mini player up to open it. */
@Composable
internal fun Modifier.playerDock(stage: PlayerStage, enabled: Boolean = true, open: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState(open)
    return onGloballyPositioned(stage::dockAt)
        .draggable(rememberDraggableState(stage::drag), Orientation.Vertical, enabled, onDragStopped = { velocity ->
            scope.launch { stage.release(velocity, open = false) { if (it) action() } }
        })
}

/** What is written on the mini player is there once: the moment the card is on its way, only the card has it. */
internal fun Modifier.handedOver(stage: PlayerStage) = graphicsLayer { alpha = if (stage.shown) 0f else 1f }

private class Window(private val bounds: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
}

private const val Cover = .012f
private const val Arrived = .992f
private const val ThumbSide = 42
private const val ThumbStart = 11
private const val ThumbRadius = 8f
internal const val CoverRadius = 14

private fun Density.thumb(dock: Rect): Rect {
    val side = ThumbSide.dp.toPx()
    return Rect(Offset(dock.left + ThumbStart.dp.toPx(), dock.center.y - side / 2f), Size(side, side))
}

/**
 * The cover on its way from the mini player to [rest]. It has its full size well before the page is there,
 * and from then on only moves with it, so nothing on the open player is still growing at the end.
 */
internal fun travelling(from: Rect, rest: Rect, reach: Float): Rect {
    val grown = reach + reach * reach * reach * (1f - reach)
    return Rect(Offset(lerp(from.left, rest.left, grown), lerp(from.top, rest.top, reach)),
        lerp(from.size, rest.size, grown))
}

private fun Density.window(stage: PlayerStage, size: Size): Rect =
    lerp(stage.dock.takeIf { it.width > 0f } ?: Rect(0f, size.height - 180.dp.toPx(), size.width, size.height - 100.dp.toPx()),
        Rect(Offset.Zero, size), stage.reach)

/**
 * Opens [content] out of the mini player and folds it back in. The cover travels between both places.
 * The content stays composed after the first idle moment, so opening only has to move it. On the way
 * down [mini], the words and keys of the mini player, come in beside the cover before the page is gone.
 */
@Composable
internal fun PlayerHost(stage: PlayerStage, open: Boolean, art: String, show: String, setOpen: (Boolean) -> Unit,
    mini: @Composable RowScope.() -> Unit,
    content: @Composable (Modifier, CoverWash) -> Unit) {
    val scope = rememberCoroutineScope()
    val isOpen by rememberUpdatedState(open)
    val change by rememberUpdatedState(setOpen)
    var warm by remember { mutableStateOf(open) }
    LaunchedEffect(Unit) { delay(1400); warm = true }
    // Turning the phone rebuilds the page under a finger that was pulling it, and nobody would let go.
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val reduced = LocalReducedMotion.current
    LaunchedEffect(open, screen.screenWidthDp, screen.screenHeightDp, reduced) {
        if (open && !warm) {
            warm = true
            if (!reduced) {
                withFrameNanos { }
                withFrameNanos { }
            }
        }
        stage.settle(open, reduced)
    }
    PredictiveBackHandler(enabled = open) { events ->
        try {
            events.collect { stage.glide.jump(1f - .13f * FastOutSlowInEasing.transform(it.progress)) }
            change(false)
        } catch (e: CancellationException) {
            // Also ends this way when the player was closed by something else during the gesture.
            scope.launch { stage.settle(isOpen) }
            throw e
        }
    }
    if (!warm && !stage.shown) return

    val nested = remember(stage) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f || stage.progress >= .998f) return Offset.Zero
                stage.drag(available.y)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                stage.drag(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (stage.covering || !stage.shown) return Velocity.Zero
                scope.launch { stage.release(available.y, isOpen, change) }
                return available
            }
        }
    }
    val handle = Modifier.draggable(rememberDraggableState(stage::drag), Orientation.Vertical, onDragStopped = { velocity ->
        scope.launch { stage.release(velocity, isOpen, change) }
    })
    val ground = ink.background
    val wash = rememberCoverWash(art, show)
    // The mini player's own colour, so the card arrives in the one it is about to be.
    val dockColor = de.hoerraum.glass.barColour()
    Box(Modifier.fillMaxSize().whileTrue { stage.shown }) {
        // The page behind steps back while the player is on its way.
        Box(Modifier.fillMaxSize().drawBehind {
            if (!stage.covering) drawRect(Color.Black, alpha = .34f * stage.progress.coerceIn(0f, 1f))
        })
        Box(Modifier.fillMaxSize().graphicsLayer {
            val p = stage.progress
            clip = p < 1f
            if (p < 1f) shape = Window(window(stage, size), 32.dp.toPx() * (1f - stage.reach.let { it * it * it * it }))
        }.pointerInput(Unit) { }
            .drawBehind {
                val p = stage.progress.coerceIn(0f, 1f)
                if (p < Cover) drawRect(dockColor, alpha = p / Cover)
                else drawWash(wash, androidx.compose.ui.graphics.lerp(dockColor, ground, (p * 2.5f).coerceAtMost(1f)), size,
                    ((p - .07f) * 3f).coerceIn(0f, 1f))
            }) {
            // Loaded at its full size ahead of time, so the open player finds the image in memory.
            if (stage.coverSide > 0) TravellingCover(stage, art, show)
            Box(Modifier.fillMaxSize().graphicsLayer {
                val p = stage.progress.coerceIn(0f, 1f)
                translationY = window(stage, size).top
                alpha = ((p - .32f) / .28f).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }) {
                Box(Modifier.fillMaxSize().onGloballyPositioned(stage::pageAt).nestedScroll(nested)) { content(handle, wash) }
            }
            TravellingRow(stage, mini)
        }
    }
}

@Composable
private fun TravellingCover(stage: PlayerStage, art: String, show: String) {
    val side = with(LocalDensity.current) { stage.coverSide.toDp() }
    Box(Modifier.whileTrue { !stage.covering }.size(side).graphicsLayer {
        val p = stage.reach
        val from = thumb(stage.dock)
        val rest = stage.coverRect() ?: from
        val at = travelling(from, rest, p)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = at.width / size.width
        scaleY = scaleX
        translationX = at.left
        translationY = at.top
        shadowElevation = p * CoverShadow.toPx()
        // The shadow has to be cast by the same corners the cover is cut to, or it shows around them.
        val shrink = from.width / size.width
        shape = RoundedCornerShape(lerp(ThumbRadius / shrink.coerceAtLeast(.05f), CoverRadius.toFloat(), p).dp)
        clip = true
    }) { Artwork(art, show, side.value.toInt(), 0, Modifier.fillMaxSize()) }
}

/** Beside the travelling cover, and in the end exactly where the mini player has them. */
@Composable
private fun TravellingRow(stage: PlayerStage, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.whileTrue { stage.progress < RowGone }.clearAndSetSemantics { }.layout { measurable, constraints ->
        val p = stage.progress.coerceIn(0f, 1f)
        val from = thumb(stage.dock)
        val cover = travelling(from, stage.coverRect() ?: from, stage.reach)
        val all = window(stage, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        val width = (all.right - cover.right).toInt().coerceAtLeast(0)
        val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(cover.right.toInt(), (cover.center.y - placeable.height / 2f).toInt()) {
                alpha = ((RowGone - p) / .22f).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
        }
    }.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

private const val RowGone = .42f

/** What stands under the cover moves up with its lower edge, so the shrinking page never tears open. */
internal fun Modifier.followCover(stage: PlayerStage) = graphicsLayer {
    val p = stage.reach
    if (p >= 1f) return@graphicsLayer
    val rest = stage.coverRect() ?: return@graphicsLayer
    val page = stage.pageSize ?: return@graphicsLayer
    val top = window(stage, Size(page.width.toFloat(), page.height.toFloat())).top
    translationY = travelling(thumb(stage.dock), rest, p).bottom - top - rest.bottom
}

/** The bar and the keys over the cover give way before the shrinking cover gets to them. */
internal fun Modifier.goneBy(stage: PlayerStage, from: Float, to: Float) = graphicsLayer {
    alpha = ((stage.progress - to) / (from - to)).coerceIn(0f, 1f)
}

internal val CoverShadow = 11.dp

/** Whether any finger is on the app's window. Set by the activity, after a lifted finger was handled. */
internal object Touch {
    var down by mutableStateOf(false)
    private var last = PointF()
    private var at = 0L
    fun moved(x: Float, y: Float) { last = PointF(x, y); at = SystemClock.uptimeMillis() }
    /** Where the finger just was, if what happens now can be its doing. */
    fun recent() = last.takeIf { SystemClock.uptimeMillis() - at < 1_000 }
}

/**
 * Keeps its content composed and measured, but places it only while [visible]: not drawn, touched or read.
 *
 * Compose sends nothing to a part that is not placed, not even that the finger on it was lifted. A list or
 * pager under that finger would then wait for it for good and ignore everything else, so what is in place
 * stays there until the last finger is up.
 */
internal fun Modifier.whileTrue(visible: () -> Boolean) = this then WhileTrue(visible)

private data class WhileTrue(val visible: () -> Boolean) : ModifierNodeElement<WhileTrueNode>() {
    override fun create() = WhileTrueNode(visible)
    override fun update(node: WhileTrueNode) { node.visible = visible }
}

private class WhileTrueNode(var visible: () -> Boolean) : Modifier.Node(), LayoutModifierNode {
    private var there = false

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            there = visible() || there && Touch.down
            if (there) placeable.place(0, 0)
        }
    }
}
