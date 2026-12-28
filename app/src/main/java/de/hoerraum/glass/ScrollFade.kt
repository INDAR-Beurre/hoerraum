// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// The final eighth is fully opaque so the clipping boundary cannot show through.
internal fun edgeOpacity(distanceFromContent: Float): Float {
    val t = (distanceFromContent / .875f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
fun ScrollFade(tint: Color, modifier: Modifier, fromTop: Boolean = true) {
    val fade = remember(tint, fromTop) {
        Brush.verticalGradient(List(17) { index ->
            val t = (if (fromTop) 16 - index else index) / 16f
            tint.copy(alpha = edgeOpacity(t))
        })
    }
    Box(modifier.background(fade))
}
