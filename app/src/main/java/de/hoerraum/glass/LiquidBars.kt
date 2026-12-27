// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp


/** One destination. [filled] is shown while selected, [icon] otherwise. */
class LiquidItem(val label: String, val icon: ImageVector, val filled: ImageVector = icon)

@Composable
private fun inkOf(selected: Boolean): Color = with(MaterialTheme.colorScheme) {
    when {
        !selected -> onSurface
        // On the solid pill; once the pill has turned into a lens the colour moves to the icon.
        LocalLensHeld.current -> primary
        else -> onPrimary
    }
}

/** The floating tab bar, with names under the icons or icons alone. */
@Composable
fun LiquidTabBar(
    items: List<LiquidItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
    labels: Boolean = true,
    /** See [LiquidSwitcher]: set both when the places are pages that can be swiped. */
    position: (() -> Float)? = null,
    onDrag: (suspend (Float) -> Unit)? = null
) {
    LiquidSwitcher(
        items.size, selected, onSelect, backdrop, modifier, if (labels) 64.dp else 56.dp,
        position = position, onDrag = onDrag
    ) { i, on ->
        val item = items[i]
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                if (on) item.filled else item.icon,
                if (labels) null else item.label,
                Modifier.size(if (labels) 24.dp else 26.dp),
                tint = inkOf(on)
            )
            if (labels) Text(item.label, style = MaterialTheme.typography.labelSmall, color = inkOf(on), maxLines = 1)
        }
    }
}

enum class RailStyle(val width: Dp, val cell: Dp) { Icons(64.dp, 56.dp), Labelled(88.dp, 66.dp) }

/** A floating column of destinations for wide screens. */
@Composable
fun LiquidRail(
    items: List<LiquidItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
    style: RailStyle = RailStyle.Icons
) {
    val labels = style == RailStyle.Labelled
    LiquidSwitcher(
        items.size, selected, onSelect, backdrop, modifier.width(style.width),
        height = style.cell * items.size + 10.dp, vertical = true, cornerRadius = 30.dp
    ) { i, on ->
        val item = items[i]
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (on) item.filled else item.icon, if (labels) null else item.label, Modifier.size(24.dp), tint = inkOf(on))
            if (labels) Text(item.label, style = MaterialTheme.typography.labelSmall, color = inkOf(on), maxLines = 1)
        }
    }
}
