// The shader and its sizing are adapted from Rahkeen/MaterialGlass b7e7b67 (MIT, Copyright (c) 2026
// Rikin Marfatia, see licenses/MaterialGlass-MIT.txt). Changed: glass draws in place instead of in an
// overlay, so gestures and transitions above it keep working, samples are held inside the recorded
// page, and strengths are in dp and set by the person using the app.
package de.hoerraum.glass

import androidx.compose.ui.graphics.drawscope.scale
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language
import kotlin.math.ceil
import kotlin.math.floor

/** One piece of glass inside a control. Pieces drawn together melt into each other within [merge]. */
class Pane(val bounds: Rect, val radius: Float, val tint: Color, val merge: Float = 0f)

/**
 * The page that floating glass looks through. Never put glass inside the content it samples. A [flat]
 * page is a single colour: there is nothing to blur, and glass over it only changes with its own shape.
 * An [open] one is a control on a page of its own, seen through a lens: where it is empty, so is the lens.
 * Glass is drawn again whenever what [moves] reads changes, for a page that shifts without being drawn anew.
 */
@Stable
class GlassSource(internal val flat: Boolean = false, internal val open: Boolean = false,
    internal val moves: () -> Unit = {}) {
    internal var layer by mutableStateOf<GraphicsLayer?>(null)
    internal var coordinates: LayoutCoordinates? = null
}

/** Set around a floating layer. Glass without a source is painted. */
val LocalGlassSource = compositionLocalOf<GlassSource?> { null }

/**
 * Records this content for [source] and draws it as usual. [ground] fills the recording behind it, so
 * the glass never samples an empty pixel. While [visible] is false it is recorded but not drawn, and
 * while it is not [needed] it is drawn as if this were not here.
 */
fun Modifier.glassSource(source: GlassSource, visible: () -> Boolean = { true }, needed: () -> Boolean = { true },
    ground: DrawScope.() -> Unit): Modifier = this then SourceElement(source, visible, needed, ground)

private data class SourceElement(val source: GlassSource, val visible: () -> Boolean, val needed: () -> Boolean, val ground: DrawScope.() -> Unit) :
    ModifierNodeElement<SourceNode>() {
    override fun create() = SourceNode(source, visible, needed, ground)
    override fun update(node: SourceNode) {
        if (node.source !== source) node.move(source)
        node.visible = visible
        node.needed = needed
        node.ground = ground
        node.invalidateDraw()
    }
}

private class SourceNode(var source: GlassSource, var visible: () -> Boolean, var needed: () -> Boolean, var ground: DrawScope.() -> Unit) :
    Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var layer: GraphicsLayer? = null
    private var placed: LayoutCoordinates? = null

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer()
        source.layer = layer
    }

    override fun onDetach() {
        leave()
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        placed = null
    }

    private fun leave() {
        if (source.layer === layer) { source.layer = null; source.coordinates = null }
    }

    fun move(to: GlassSource) {
        leave()
        source = to
        to.layer = layer
        to.coordinates = placed
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        placed = coordinates
        source.coordinates = coordinates
    }

    override fun ContentDrawScope.draw() {
        val page = layer
        if (page == null || !needed()) { drawContent(); return }
        page.record {
            // It may paint a whole page. Only this part of it belongs here.
            clipRect { ground() }
            this@draw.drawContent()
        }
        if (visible()) drawLayer(page)
    }
}

/** How one piece of glass differs from the others. */
@Immutable
internal class Optic(
    /** A lens that draws in what it slides over towards its rim, not a pane with a bevelled edge. */
    val dome: Boolean = false,
    /** 0 to 1, read while drawing: how far the glass has formed. */
    val formed: () -> Float = { 1f },
)

private val Plain = Optic()

/** Glass made of [panes], which are read while drawing: moving them never recomposes or measures. */
@Composable
internal fun Modifier.glassPanes(source: GlassSource? = LocalGlassSource.current, optic: Optic = Plain,
    panes: DrawScope.() -> List<Pane>): Modifier {
    val look = LocalGlassLook.current
    val light = isLightSurface()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && look.refracts && source != null) {
        return this then RefractElement(source, look, light, optic, panes)
    }
    return this then PaintedElement(light, panes)
}

private data class PaintedElement(val light: Boolean, val panes: DrawScope.() -> List<Pane>) : ModifierNodeElement<PaintedNode>() {
    override fun create() = PaintedNode(light, panes)
    override fun update(node: PaintedNode) { node.light = light; node.panes = panes; node.invalidateDraw() }
}

private class PaintedNode(var light: Boolean, var panes: DrawScope.() -> List<Pane>) : Modifier.Node(), DrawModifierNode {
    override fun ContentDrawScope.draw() {
        for (pane in panes()) paintPane(pane, light)
        drawContent()
    }
}

/** Glass without a page to look through: its tint, a soft highlight and a rim. */
internal fun DrawScope.paintPane(pane: Pane, light: Boolean) {
    val box = pane.bounds
    if (box.width <= 0f || box.height <= 0f) return
    val radius = CornerRadius(pane.radius.coerceIn(0f, box.minDimension / 2f))
    drawRoundRect(pane.tint, box.topLeft, box.size, radius)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(.10f), Color.White.copy(0f)), box.top, box.bottom),
        box.topLeft, box.size, radius)
    drawRoundRect(Brush.verticalGradient(listOf(
        Color.White.copy(if (light) .9f else .22f),
        if (light) Color(0x162B2236) else Color.White.copy(.07f),
        if (light) Color(0x262B2236) else Color.White.copy(.12f)
    ), box.top, box.bottom), box.topLeft, box.size, radius, style = Stroke(.85.dp.toPx()))
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private data class RefractElement(val source: GlassSource, val look: GlassLook, val light: Boolean,
    val optic: Optic, val panes: DrawScope.() -> List<Pane>) : ModifierNodeElement<RefractNode>() {
    override fun create() = RefractNode(source, look, light, optic, panes)
    override fun update(node: RefractNode) {
        node.source = source
        node.look = look
        node.light = light
        node.optic = optic
        node.panes = panes
        node.invalidateDraw()
    }
}

internal const val MaxPanes = 4

/** Heights with the bevel and extrusion tuned by eye for them, all about a fifth of the height. */
private val sized = listOf(floatArrayOf(32f, 6f, 2.5f), floatArrayOf(40f, 8f, 3f), floatArrayOf(56f, 12f, 4f), floatArrayOf(96f, 20f, 6f))

/** Bevel and extrusion in dp for glass [height] dp tall. */
internal fun edgeFor(height: Float): Pair<Float, Float> {
    if (height <= sized.first()[0]) return sized.first()[1] to sized.first()[2]
    val at = sized.indexOfFirst { height <= it[0] }.let { if (it < 0) sized.lastIndex else it }
    val (low, high) = sized[at - 1] to sized[at]
    val t = ((height - low[0]) / (high[0] - low[0])).coerceAtMost(1.6f)
    return low[1] + (high[1] - low[1]) * t to low[2] + (high[2] - low[2]) * t
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class RefractNode(var source: GlassSource, var look: GlassLook, var light: Boolean, var optic: Optic,
    var panes: DrawScope.() -> List<Pane>) :
    Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var layer: GraphicsLayer? = null
    private var fog: GraphicsLayer? = null
    private var coordinates: LayoutCoordinates? = null
    private var drawn: Any? = null
    private val centers = FloatArray(MaxPanes * 2)
    private val halves = FloatArray(MaxPanes * 2)
    private val radii = FloatArray(MaxPanes)
    private val merges = FloatArray(MaxPanes)
    private val tints = FloatArray(MaxPanes * 4)

    override fun onPlaced(coordinates: LayoutCoordinates) { this.coordinates = coordinates }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        fog?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        fog = null
        drawn = null
        coordinates = null
    }

    override fun ContentDrawScope.draw() {
        val shapes = panes().filter { it.bounds.width > 0f && it.bounds.height > 0f }.take(MaxPanes)
        if (shapes.isNotEmpty() && !refract(shapes)) for (pane in shapes) paintPane(pane, light)
        drawContent()
    }

    private fun DrawScope.refract(shapes: List<Pane>): Boolean {
        source.moves()
        val page = source.layer?.takeIf { !it.isReleased && it.size.width > 0 && it.size.height > 0 } ?: return false
        val root = source.coordinates?.takeIf { it.isAttached } ?: return false
        val here = coordinates?.takeIf { it.isAttached } ?: return false
        val at = root.localPositionOf(here, Offset.Zero)
        val formed = optic.formed().coerceIn(0f, 1f)
        val strength = if (optic.dome) 0f else (4f + 64f * look.bend).dp.toPx() * formed
        val fringe = (if (optic.dome) 1.8f else 24f).dp.toPx() * look.fringe * (.35f + .65f * look.bend) * formed
        val blur = if (source.flat || optic.dome) 0f else (14f * look.blur * look.blur).dp.toPx()
        val merge = shapes.maxOf { it.merge }
        var area = shapes.first().bounds
        for (shape in shapes) area = Rect(minOf(area.left, shape.bounds.left), minOf(area.top, shape.bounds.top),
            maxOf(area.right, shape.bounds.right), maxOf(area.bottom, shape.bounds.bottom))
        area = area.inflate(merge / 4f + (strength + fringe) * .6f + blur * 1.2f)
        // Whole pixels, and only where the page was recorded. Around an open one there is simply nothing.
        val left = floor(if (source.open) area.left else maxOf(area.left, -at.x))
        val top = floor(if (source.open) area.top else maxOf(area.top, -at.y))
        val right = ceil(if (source.open) area.right else minOf(area.right, page.size.width - at.x))
        val bottom = ceil(if (source.open) area.bottom else minOf(area.bottom, page.size.height - at.y))
        val size = IntSize((right - left).toInt(), (bottom - top).toInt())
        if (size.width <= 0 || size.height <= 0) return false
        val glass = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }

        // What changes on the page reaches the glass by itself. It is only set up anew for another shape or place.
        val now = Setup(page, size, if (source.flat) Offset.Zero else at, left, top, look, light, formed, shapes)
        if (now == drawn) { translate(left, top) { drawLayer(glass) }; return true }
        drawn = now
        // Splitting the colours takes two more looks at the page for every pixel. On a weak phone they stay together.
        val swift = look.power != Power.Full
        val shader = Shaders.of(shapes.size == 1, swift)
        val height = shapes.minOf { it.bounds.height }.toDp().value
        val fitting = edgeFor(height)
        // A lens over words and symbols keeps its middle flat, so they stay readable. A small one is all dome.
        val bevel = if (optic.dome) (if (height <= 50f) height * .5f else 13f) else fitting.first
        val extrusion = if (optic.dome) bevel * .6f else fitting.second
        shapes.forEachIndexed { i, pane ->
            centers[i * 2] = pane.bounds.center.x - left
            centers[i * 2 + 1] = pane.bounds.center.y - top
            halves[i * 2] = pane.bounds.width / 2f
            halves[i * 2 + 1] = pane.bounds.height / 2f
            radii[i] = pane.radius
            merges[i] = pane.merge
            tints[i * 4] = pane.tint.red
            tints[i * 4 + 1] = pane.tint.green
            tints[i * 4 + 2] = pane.tint.blue
            tints[i * 4 + 3] = pane.tint.alpha
        }
        if (shapes.size == 1) {
            shader.setFloatUniform("middle", centers[0], centers[1])
            shader.setFloatUniform("reach", halves[0], halves[1])
            shader.setFloatUniform("curve", radii[0].coerceIn(0f, minOf(halves[0], halves[1])))
            shader.setFloatUniform("tone", tints[0], tints[1], tints[2], tints[3])
        } else {
            shader.setIntUniform("count", shapes.size)
            shader.setFloatUniform("centers", centers)
            shader.setFloatUniform("halves", halves)
            shader.setFloatUniform("radii", radii)
            shader.setFloatUniform("merges", merges)
            shader.setFloatUniform("tints", tints)
        }
        shader.setFloatUniform("page", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("extrusion", extrusion.dp.toPx() * (.4f + 1.2f * look.bend))
        shader.setFloatUniform("bevel", bevel.dp.toPx())
        shader.setFloatUniform("strength", strength)
        if (!swift) shader.setFloatUniform("fringe", fringe)
        // Never so much that the same spot is seen twice, or a thin track would flood the whole rim.
        shader.setFloatUniform("dome", if (optic.dome) .08f * formed else 0f, if (optic.dome) (.22f + .40f * look.bend) * formed else 0f)
        shader.setFloatUniform("rim", (if (light) .85f else .55f) * formed)
        shader.setFloatUniform("edge", (if (light) .10f else 0f) * formed)
        // The effect keeps the values it is made with, so one shader serves every piece of glass.
        glass.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "background").asComposeRenderEffect()
        if (blur < .5f) glass.record(size = size) { translate(-at.x - left, -at.y - top) { drawLayer(page) } }
        else {
            // The page is painted and blurred small. After the blur nobody can tell, and it is a fraction of the work.
            val shrink = shrinkFor(blur, swift)
            val soft = fog ?: requireGraphicsContext().createGraphicsLayer().also { fog = it }
            soft.renderEffect = RenderEffect.createBlurEffect(blur / shrink, blur / shrink, Shader.TileMode.CLAMP).asComposeRenderEffect()
            soft.record(size = IntSize(ceil(size.width / shrink).toInt() + 1, ceil(size.height / shrink).toInt() + 1)) {
                scale(1f / shrink, Offset.Zero) { translate(-at.x - left, -at.y - top) { drawLayer(page) } }
            }
            glass.record(size = size) { scale(shrink, Offset.Zero) { drawLayer(soft) } }
        }
        translate(left, top) { drawLayer(glass) }
        return true
    }

    /** Everything one setup of the glass depends on. */
    private class Setup(val page: GraphicsLayer, val size: IntSize, val at: Offset, val left: Float, val top: Float,
        val look: GlassLook, val light: Boolean, val formed: Float, val panes: List<Pane>) {
        override fun equals(other: Any?) = other is Setup && page === other.page && size == other.size && at == other.at &&
            left == other.left && top == other.top && look == other.look && light == other.light && formed == other.formed &&
            panes.size == other.panes.size && panes.indices.all { panes[it].same(other.panes[it]) }
        override fun hashCode() = size.hashCode()
        private fun Pane.same(other: Pane) = bounds == other.bounds && radius == other.radius && tint == other.tint && merge == other.merge
    }
}

/** By how much the page may shrink before a blur of [blur] pixels without the text in it starting to flicker. */
internal fun shrinkFor(blur: Float, swift: Boolean): Float = when {
    blur < 3f -> 1f
    swift && blur >= 6f -> 4f
    else -> 2f
}

/** Building one takes a while on a slow phone, and there are only four. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object Shaders {
    private val made = arrayOfNulls<RuntimeShader>(4)
    fun of(single: Boolean, swift: Boolean): RuntimeShader {
        val index = (if (single) 2 else 0) + if (swift) 1 else 0
        return made[index] ?: RuntimeShader(glassShader(single, swift)).also { made[index] = it }
    }
}

/**
 * All panes of one control merge into one distance field, raised into a bevelled surface. The page is
 * bent through its normals, the colours split a little, each pane adds its tint, and light runs along
 * the rim. Past the bevel the surface is flat, which skips the normals. A [single] pane knows its own
 * slope and needs no field; a [swift] one keeps the colours together.
 */
internal fun glassShader(single: Boolean, swift: Boolean) = """
    uniform shader background;
    uniform float2 page;
    uniform float extrusion;
    uniform float bevel;
    uniform float strength;
    uniform float2 dome;
    uniform float rim;
    uniform float edge;
    ${if (swift) "" else "uniform float fringe;"}

    const float eps = 2.0;

    float raised(float d) {
        float t = clamp(d / bevel, 0.0, 1.0);
        return extrusion * sqrt(1.0 - (1.0 - t) * (1.0 - t));
    }

    ${if (single) SingleField else MergedField}

    half4 look(float2 at) {
        return background.eval(clamp(at, float2(0.5), page - 0.5));
    }

    half4 tinted(half4 seen, float4 tint) {
        return half4(mix(seen.rgb, half3(tint.rgb), half(tint.a)), mix(seen.a, 1.0, half(tint.a)));
    }

    half4 main(float2 point) {
        float4 tint;
        float d = pane(point, tint);
        float mask = smoothstep(-0.75, 0.75, d);
        if (mask <= 0.0) return half4(0.0);
        if (d > bevel + eps) return tinted(look(point), tint);

        float3 n = normalize(float3(slope(point, d), 2.0 * eps));
        float2 facing = normalize(n.xy + float2(1.0e-5, 0.0));
        float2 offset;
        ${if (swift) "" else "float2 split;"}
        if (dome.x + dome.y > 0.0) {
            // A lens: magnified in the middle, and drawn in more and more towards the rim.
            float far = clamp(1.0 - d / bevel, 0.0, 1.0);
            offset = -facing * bevel * far * (dome.x + dome.y * far);
            ${if (swift) "" else "split = -facing * fringe * far * far;"}
        } else {
            float2 bent = refract(float3(0.0, 0.0, 1.0), n, 1.0 / 1.5).xy;
            offset = bent * strength;
            ${if (swift) "" else "split = bent * fringe;"}
        }
        half4 green = look(point + offset);
        ${if (swift) "half4 color = tinted(green, tint);" else """
        half4 red = look(point + offset + split);
        half4 blue = look(point + offset - split);
        // Where one of the split looks finds nothing, there is no colour to split.
        half4 color = tinted(half4(mix(green.r, red.r, red.a), green.g, mix(green.b, blue.b, blue.a), green.a), tint);"""}

        float along = pow(abs(dot(facing, float2(0.7071, 0.7071))), 4.0);
        // Light and shade cover what is behind an open lens as much as they show themselves.
        half glow = half((1.0 - n.z) * (0.15 + 0.85 * along) * rim);
        half shade = half(edge * (1.0 - smoothstep(0.0, 2.5, d)));
        half alpha = min(color.a + glow + shade, 1.0);
        // On a white page light alone cannot show an edge.
        return half4(clamp(color.rgb + glow - shade, 0.0, alpha), alpha) * half(mask);
    }
""".trimIndent()

/** One rounded pane. How steep it is follows from the distance to its rim alone. */
@Language("AGSL", prefix = "const float eps = 2.0; float raised(float d) { return d; }")
private const val SingleField = """
    uniform float2 middle;
    uniform float2 reach;
    uniform float curve;
    uniform float4 tone;

    float pane(float2 point, out float4 tint) {
        tint = tone;
        float2 q = abs(point - middle) - reach + curve;
        return curve - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0);
    }

    float2 slope(float2 point, float d) {
        float2 p = point - middle;
        float2 q = abs(p) - reach + curve;
        float2 away = q.x > 0.0 && q.y > 0.0 ? normalize(q) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
        return away * float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0) * (raised(d + eps) - raised(d - eps));
    }
"""

@Language("AGSL", prefix = "const float eps = 2.0; float raised(float d) { return d; }")
private const val MergedField = """
    uniform int count;
    uniform float2 centers[$MaxPanes];
    uniform float2 halves[$MaxPanes];
    uniform float radii[$MaxPanes];
    uniform float merges[$MaxPanes];
    uniform float4 tints[$MaxPanes];

    float box(float2 p, float2 halfSize, float radius) {
        float r = clamp(radius, 0.0, min(halfSize.x, halfSize.y));
        float2 q = abs(p) - halfSize + r;
        return -(length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r);
    }

    float join(float a, float b, float k) {
        if (k <= 0.0) return max(a, b);
        float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
        return mix(b, a, h) + k * h * (1.0 - h);
    }

    float height(float2 point) {
        float d = -1.0e5;
        for (int i = 0; i < $MaxPanes; i++) {
            if (i >= count) break;
            d = join(d, box(point - centers[i], halves[i], radii[i]), merges[i]);
        }
        return raised(d);
    }

    float pane(float2 point, out float4 tint) {
        float d = -1.0e5;
        tint = float4(0.0);
        for (int i = 0; i < $MaxPanes; i++) {
            if (i >= count) break;
            float next = box(point - centers[i], halves[i], radii[i]);
            float k = merges[i];
            float h = k <= 0.0 ? (d > next ? 1.0 : 0.0) : clamp(0.5 + 0.5 * (d - next) / k, 0.0, 1.0);
            tint = mix(tints[i], tint, h);
            d = join(d, next, k);
        }
        return d;
    }

    float2 slope(float2 point, float d) {
        return float2(height(point - float2(eps, 0.0)) - height(point + float2(eps, 0.0)),
            height(point - float2(0.0, eps)) - height(point + float2(0.0, eps)));
    }
"""
