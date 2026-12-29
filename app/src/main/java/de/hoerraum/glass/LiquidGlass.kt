// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp

@Composable
fun isLightSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() >= .5f

/** One pane as large as the control. */
@Composable
fun Modifier.liquidGlass(cornerRadius: Dp, tint: Color): Modifier = glassPanes {
    listOf(Pane(Rect(Offset.Zero, size), cornerRadius.toPx(), tint))
}
