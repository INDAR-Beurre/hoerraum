// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.hoerraum.motion.LocalReducedMotion

class LensShape(val rect: Rect, val radius: Float = rect.minDimension / 2f)

/**
 * 0 at rest, 1 lifted, on the tab bar's springs. A quick tap still lifts most of the way,
 * so the droplet is seen. Read the result while drawing.
 */
@Composable
fun rememberLift(held: Boolean): () -> Float {
    val reduced = LocalReducedMotion.current
    val lift = remember { Animatable(0f, 0.001f) }
    LaunchedEffect(held, reduced) {
        if (reduced) {
            lift.snapTo(0f)
            return@LaunchedEffect
        }
        if (held) {
            lift.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 380f))
        } else {
            if (lift.value > 0.001f && lift.value < 0.7f) lift.animateTo(0.7f, spring(1f, 1200f))
            lift.animateTo(0f, spring(dampingRatio = 1f, stiffness = 700f))
        }
    }
    return remember { { lift.value } }
}

/**
 * The lens over a control that [source] records: it magnifies and bends what it slides over. Without
 * real glass it is a washed droplet with a line around it.
 */
@Composable
internal fun BoxScope.LiquidLens(lift: () -> Float, source: GlassSource? = null, shape: Density.(Size) -> LensShape) {
    val accent = MaterialTheme.colorScheme.primary
    if (source != null && LocalGlassLook.current.refracts) {
        val wash = if (isLightSurface()) accent.copy(alpha = .07f) else Color.White.copy(alpha = .09f)
        val optic = remember(lift) { Optic(dome = true, formed = lift) }
        Box(Modifier.matchParentSize().glassPanes(source, optic) {
            if (lift() <= 0f) emptyList() else {
                val lens = shape(size)
                listOf(Pane(lens.rect, lens.radius, wash))
            }
        })
        return
    }
    Box(Modifier.matchParentSize().drawBehind {
        val amount = lift().coerceIn(0f, 1f)
        if (amount == 0f) return@drawBehind
        val lens = shape(size)
        val bounds = lens.rect
        val radius = CornerRadius(lens.radius)
        drawRoundRect(accent.copy(.19f * amount), bounds.topLeft, bounds.size, radius)
        drawRoundRect(Color.White.copy(.58f * amount), bounds.topLeft, bounds.size, radius,
            style = Stroke(1.dp.toPx()))
    })
}

/**
 * Records a control for the lens that slides over it, and leaves out what the lens stands on: that part
 * is only seen through the glass. Nothing changes while there is no real glass.
 */
@Composable
internal fun Modifier.underLens(source: GlassSource, lift: () -> Float, shape: Density.(Size) -> LensShape): Modifier {
    if (!LocalGlassLook.current.refracts) return this
    val hole = remember { Path() }
    return drawWithContent {
        if (lift() <= 0f) drawContent() else {
            val lens = shape(size)
            hole.rewind()
            hole.addRoundRect(RoundRect(lens.rect, CornerRadius(lens.radius)))
            clipPath(hole, ClipOp.Difference) { this@drawWithContent.drawContent() }
        }
    }.glassSource(source) { }
}
