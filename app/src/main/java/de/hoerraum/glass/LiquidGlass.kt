// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun isLightSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() >= .5f

/** Cache the tint and rim per control. Scrolling never needs to replay the page behind it. */
@Composable
fun Modifier.liquidGlass(cornerRadius: Dp, tint: Color): Modifier {
    val light = isLightSurface()
    return drawWithCache {
        val radius = CornerRadius(minOf(cornerRadius.toPx(), size.minDimension / 2))
        val highlight = Brush.verticalGradient(listOf(Color.White.copy(.09f), Color.White.copy(0f)))
        val edge = Brush.verticalGradient(listOf(
            Color.White.copy(if (light) .95f else .24f),
            if (light) Color(0x242B2236) else Color.White.copy(.09f),
            if (light) Color(0x352B2236) else Color.White.copy(.15f)
        ))
        val rim = Stroke(.85.dp.toPx())
        onDrawBehind {
            drawRoundRect(tint, cornerRadius = radius)
            drawRoundRect(highlight, cornerRadius = radius)
            drawRoundRect(edge, cornerRadius = radius, style = rim)
        }
    }
}
