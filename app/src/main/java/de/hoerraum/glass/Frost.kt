package de.hoerraum.glass

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** The page is blurred at a quarter of its size. Nobody can tell after a blur this wide. */
private const val Shrink = 4f

/**
 * Frosted glass for a surface nearly as large as the page, rounded at the top and open at the bottom.
 * The blurred page belongs to the page and not to the sheet: while the sheet moves over it nothing is
 * blurred again, only another part of the same picture shows. [moved] is read while drawing.
 */
internal fun Modifier.frosted(source: GlassSource, blur: Dp, radius: Dp, tint: Color, light: Boolean, moved: () -> Unit): Modifier =
    if (Build.VERSION.SDK_INT >= 31) this then FrostElement(source, blur, radius, tint, light, moved) else this

@RequiresApi(31)
private data class FrostElement(val source: GlassSource, val blur: Dp, val radius: Dp, val tint: Color, val light: Boolean,
    val moved: () -> Unit) : ModifierNodeElement<FrostNode>() {
    override fun create() = FrostNode(this)
    override fun update(node: FrostNode) { node.set = this; node.invalidateDraw() }
}

@RequiresApi(31)
private class FrostNode(var set: FrostElement) : Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode {
    private var layer: GraphicsLayer? = null
    private var recorded: Any? = null
    private var here: LayoutCoordinates? = null
    private val outline = Path()

    override fun onPlaced(coordinates: LayoutCoordinates) { here = coordinates }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        recorded = null
        here = null
    }

    override fun ContentDrawScope.draw() {
        set.moved()
        val page = set.source.layer?.takeIf { !it.isReleased && it.size.width > 0 && it.size.height > 0 }
        val root = set.source.coordinates?.takeIf { it.isAttached }
        val own = here?.takeIf { it.isAttached }
        val corner = set.radius.toPx()
        outline.rewind()
        outline.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner), CornerRadius(corner)))
        clipPath(outline) {
            if (page != null && root != null && own != null) {
                val frost = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }
                val small = IntSize((page.size.width / Shrink).toInt() + 1, (page.size.height / Shrink).toInt() + 1)
                val now = listOf(page, small, set.blur)
                // The page's own changes reach the picture by themselves. It is only set up anew for another page.
                if (now != recorded) {
                    recorded = now
                    val reach = set.blur.toPx() / Shrink
                    frost.renderEffect = RenderEffect.createBlurEffect(reach, reach, Shader.TileMode.CLAMP).asComposeRenderEffect()
                    frost.record(size = small) { scale(1f / Shrink, Offset.Zero) { drawLayer(page) } }
                }
                val at = root.localPositionOf(own, Offset.Zero)
                translate(-at.x, -at.y) { scale(Shrink, Offset.Zero) { drawLayer(frost) } }
                drawRect(set.tint)
            } else drawRect(set.tint.copy(alpha = 1f))
            // Light falls on the upper edge and thins out down the sides.
            val glow = 26.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (set.light) .55f else .07f), Color.Transparent), 0f, glow),
                size = Size(size.width, glow))
            drawPath(outline, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (set.light) 1f else .38f),
                Color.White.copy(alpha = if (set.light) .5f else .08f)), 0f, 120.dp.toPx()), style = Stroke(2.dp.toPx()))
        }
        drawContent()
    }
}
