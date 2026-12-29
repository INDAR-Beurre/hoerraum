// The shader and its sizing are adapted from Rahkeen/MaterialGlass b7e7b67 (MIT, Copyright (c) 2026
// Rikin Marfatia, see licenses/MaterialGlass-MIT.txt). Changed: glass draws in place instead of in an
// overlay, so gestures and transitions above it keep working, samples are held inside the recorded
// page, and strengths are in dp and set by the person using the app.
package de.hoerraum.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.unit.Density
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
 */
@Stable
class GlassSource(internal val flat: Boolean = false) {
    internal var layer by mutableStateOf<GraphicsLayer?>(null)
    internal var coordinates: LayoutCoordinates? = null
}

/** Set around a floating layer. Glass without a source is painted. */
val LocalGlassSource = compositionLocalOf<GlassSource?> { null }

/**
 * Records this content for [source] and draws it as usual. [ground] fills the recording behind it, so
 * the glass never samples an empty pixel. While [visible] is false it is recorded but not drawn.
 */
fun Modifier.glassSource(source: GlassSource, visible: () -> Boolean = { true }, ground: DrawScope.() -> Unit): Modifier =
    this then SourceElement(source, visible, ground)

private data class SourceElement(val source: GlassSource, val visible: () -> Boolean, val ground: DrawScope.() -> Unit) :
    ModifierNodeElement<SourceNode>() {
    override fun create() = SourceNode(source, visible, ground)
    override fun update(node: SourceNode) {
        if (node.source !== source) node.move(source)
        node.visible = visible
        node.ground = ground
        node.invalidateDraw()
    }
}

private class SourceNode(var source: GlassSource, var visible: () -> Boolean, var ground: DrawScope.() -> Unit) :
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
        if (page == null) { drawContent(); return }
        page.record {
            // It may paint a whole page. Only this part of it belongs here.
            clipRect { ground() }
            this@draw.drawContent()
        }
        if (visible()) drawLayer(page)
    }
}

/** Glass made of [panes], which are read while drawing: moving them never recomposes or measures. */
@Composable
fun Modifier.glassPanes(panes: DrawScope.() -> List<Pane>): Modifier {
    val look = LocalGlassLook.current
    val source = LocalGlassSource.current
    val light = isLightSurface()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && look.refracts && source != null) {
        return this then RefractElement(source, look, light, panes)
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
    val panes: DrawScope.() -> List<Pane>) : ModifierNodeElement<RefractNode>() {
    override fun create() = RefractNode(source, look, light, panes)
    override fun update(node: RefractNode) {
        node.source = source
        node.look = look
        node.light = light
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
private class RefractNode(var source: GlassSource, var look: GlassLook, var light: Boolean, var panes: DrawScope.() -> List<Pane>) :
    Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var layer: GraphicsLayer? = null
    private var coordinates: LayoutCoordinates? = null
    private val shader = RuntimeShader(GlassShader)
    private var drawn: Any? = null
    private val centers = FloatArray(MaxPanes * 2)
    private val halves = FloatArray(MaxPanes * 2)
    private val radii = FloatArray(MaxPanes)
    private val merges = FloatArray(MaxPanes)
    private val tints = FloatArray(MaxPanes * 4)

    override fun onPlaced(coordinates: LayoutCoordinates) { this.coordinates = coordinates }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        drawn = null
        coordinates = null
    }

    override fun ContentDrawScope.draw() {
        val shapes = panes().filter { it.bounds.width > 0f && it.bounds.height > 0f }.take(MaxPanes)
        if (shapes.isNotEmpty() && !refract(shapes)) for (pane in shapes) paintPane(pane, light)
        drawContent()
    }

    private fun DrawScope.refract(shapes: List<Pane>): Boolean {
        val page = source.layer?.takeIf { !it.isReleased && it.size.width > 0 && it.size.height > 0 } ?: return false
        val root = source.coordinates?.takeIf { it.isAttached } ?: return false
        val here = coordinates?.takeIf { it.isAttached } ?: return false
        val at = root.localPositionOf(here, Offset.Zero)
        val strength = (4f + 64f * look.bend).dp.toPx()
        val fringe = (24f * look.fringe).dp.toPx() * (.35f + .65f * look.bend)
        val blur = if (source.flat) 0f else (14f * look.blur * look.blur).dp.toPx()
        val merge = shapes.maxOf { it.merge }
        var area = shapes.first().bounds
        for (shape in shapes) area = Rect(minOf(area.left, shape.bounds.left), minOf(area.top, shape.bounds.top),
            maxOf(area.right, shape.bounds.right), maxOf(area.bottom, shape.bounds.bottom))
        area = area.inflate(merge / 4f + (strength + fringe) * .6f + blur * 1.2f)
        // Whole pixels, and only where the page was recorded.
        val left = floor(maxOf(area.left, -at.x))
        val top = floor(maxOf(area.top, -at.y))
        val right = ceil(minOf(area.right, page.size.width - at.x))
        val bottom = ceil(minOf(area.bottom, page.size.height - at.y))
        val size = IntSize((right - left).toInt(), (bottom - top).toInt())
        if (size.width <= 0 || size.height <= 0) return false
        val glass = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }

        if (source.flat) {
            val now = listOf(page, size, left, top, look, light, shapes.map { listOf(it.bounds, it.radius, it.tint, it.merge) })
            if (now == drawn) { translate(left, top) { drawLayer(glass) }; return true }
            drawn = now
        } else drawn = null
        val (bevel, extrusion) = edgeFor(shapes.minOf { it.bounds.height }.toDp().value)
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
        shader.setIntUniform("count", shapes.size)
        shader.setFloatUniform("centers", centers)
        shader.setFloatUniform("halves", halves)
        shader.setFloatUniform("radii", radii)
        shader.setFloatUniform("merges", merges)
        shader.setFloatUniform("tints", tints)
        shader.setFloatUniform("page", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("extrusion", extrusion.dp.toPx() * (.4f + 1.2f * look.bend))
        shader.setFloatUniform("bevel", bevel.dp.toPx())
        shader.setFloatUniform("strength", strength)
        shader.setFloatUniform("fringe", fringe)
        shader.setFloatUniform("rim", if (light) .85f else .55f)
        shader.setFloatUniform("edge", if (light) .10f else 0f)
        val bend = RenderEffect.createRuntimeShaderEffect(shader, "background")
        glass.renderEffect = (if (blur < .5f) bend else RenderEffect.createChainEffect(bend,
            RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))).asComposeRenderEffect()
        glass.record(size = size) { translate(-at.x - left, -at.y - top) { drawLayer(page) } }
        translate(left, top) { drawLayer(glass) }
        return true
    }
}

/**
 * All panes of one control merge into one distance field, raised into a bevelled surface. The page is
 * bent through its normals, the colours split a little, each pane adds its tint, and light runs along
 * the rim. Past the bevel the surface is flat, which skips the four extra field reads.
 */
@Language("AGSL")
private val GlassShader = """
    uniform shader background;
    uniform int count;
    uniform float2 centers[$MaxPanes];
    uniform float2 halves[$MaxPanes];
    uniform float radii[$MaxPanes];
    uniform float merges[$MaxPanes];
    uniform float4 tints[$MaxPanes];
    uniform float2 page;
    uniform float extrusion;
    uniform float bevel;
    uniform float strength;
    uniform float fringe;
    uniform float rim;
    uniform float edge;

    const float eps = 2.0;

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

    float field(float2 point) {
        float d = -1.0e5;
        for (int i = 0; i < $MaxPanes; i++) {
            if (i >= count) break;
            d = join(d, box(point - centers[i], halves[i], radii[i]), merges[i]);
        }
        return d;
    }

    float height(float2 point) {
        float t = clamp(field(point) / bevel, 0.0, 1.0);
        return extrusion * sqrt(1.0 - (1.0 - t) * (1.0 - t));
    }

    half3 look(float2 at) {
        return background.eval(clamp(at, float2(0.5), page - 0.5)).rgb;
    }

    half4 main(float2 point) {
        float d = -1.0e5;
        float4 tint = float4(0.0);
        for (int i = 0; i < $MaxPanes; i++) {
            if (i >= count) break;
            float next = box(point - centers[i], halves[i], radii[i]);
            float k = merges[i];
            float h = k <= 0.0 ? (d > next ? 1.0 : 0.0) : clamp(0.5 + 0.5 * (d - next) / k, 0.0, 1.0);
            tint = mix(tints[i], tint, h);
            d = join(d, next, k);
        }
        float mask = smoothstep(-0.75, 0.75, d);
        if (mask <= 0.0) return half4(0.0);
        if (d > bevel + eps) return half4(mix(look(point), half3(tint.rgb), half(tint.a)), 1.0);

        float3 n = normalize(float3(
            height(point - float2(eps, 0.0)) - height(point + float2(eps, 0.0)),
            height(point - float2(0.0, eps)) - height(point + float2(0.0, eps)),
            2.0 * eps));
        float3 bent = refract(float3(0.0, 0.0, 1.0), n, 1.0 / 1.5);
        float2 offset = bent.xy * strength;
        float2 split = bent.xy * fringe;
        half3 seen = half3(look(point + offset + split).r, look(point + offset).g, look(point + offset - split).b);
        half3 color = mix(seen, half3(tint.rgb), half(tint.a));

        float slope = 1.0 - n.z;
        float2 facing = normalize(n.xy + float2(1.0e-5, 0.0));
        float along = pow(abs(dot(facing, float2(0.7071, 0.7071))), 4.0);
        color += half3(slope * (0.15 + 0.85 * along) * rim);
        // On a white page light alone cannot show an edge.
        color -= half3(edge * (1.0 - smoothstep(0.0, 2.5, d)));
        return half4(clamp(color, 0.0, 1.0), 1.0) * half(mask);
    }
""".trimIndent()
