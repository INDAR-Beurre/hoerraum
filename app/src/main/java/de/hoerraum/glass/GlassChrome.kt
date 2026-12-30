package de.hoerraum.glass

import de.hoerraum.tr
import de.hoerraum.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/** True inside [GlassChrome] while it floats: the page's own title row then leaves its buttons out. */
val LocalFloatingChrome = compositionLocalOf { false }

/** What lies under the whole page if it is not plain: the glass has to see it too. */
val LocalPageGround = compositionLocalOf<(DrawScope.(LayoutCoordinates?) -> Unit)?> { null }

/**
 * A page whose buttons float over it as liquid glass and stay at hand while the list runs on beneath
 * them. Without real glass there are none here, and the title row carries them as part of the page.
 */
@Composable
fun GlassChrome(actions: List<ToolbarAction>, back: (() -> Unit)? = null, content: @Composable () -> Unit) {
    // The same tree both ways, so switching the glass off keeps the list where it is.
    val floats = LocalGlassLook.current.refracts
    val page = remember { GlassSource() }
    val ground = MaterialTheme.colorScheme.background
    val under = LocalPageGround.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (floats) Modifier.onGloballyPositioned { place[0] = it }
            .glassSource(page) { if (under != null) under(place[0]) else drawRect(ground) } else Modifier)) {
            CompositionLocalProvider(LocalFloatingChrome provides floats, content = content)
        }
        if (floats) CompositionLocalProvider(LocalGlassSource provides page) {
            // Drawn last, but read out first, as the buttons stand at the top of the page.
            val spot = Modifier.padding(start = 14.dp, end = 20.dp, top = 6.dp).semantics { isTraversalGroup = true; traversalIndex = -1f }
            if (back != null) LiquidToolbar(listOf(ToolbarAction(Icons.AutoMirrored.Rounded.ArrowBack, tr(R.string.back), onClick = back)),
                Modifier.align(Alignment.TopStart).then(spot))
            if (actions.isNotEmpty()) LiquidToolbar(actions, Modifier.align(Alignment.TopEnd).then(spot))
        }
    }
}
