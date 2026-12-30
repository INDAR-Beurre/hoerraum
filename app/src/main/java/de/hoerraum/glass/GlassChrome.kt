package de.hoerraum.glass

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

/** True inside [GlassChrome] while it floats: the page's own title row then leaves its buttons out. */
val LocalFloatingChrome = compositionLocalOf { false }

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
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (floats) Modifier.glassSource(page) { drawRect(ground) } else Modifier)) {
            CompositionLocalProvider(LocalFloatingChrome provides floats, content = content)
        }
        if (floats) CompositionLocalProvider(LocalGlassSource provides page) {
            // Drawn last, but read out first, as the buttons stand at the top of the page.
            val place = Modifier.padding(start = 14.dp, end = 20.dp, top = 6.dp).semantics { isTraversalGroup = true; traversalIndex = -1f }
            if (back != null) LiquidToolbar(listOf(ToolbarAction(Icons.AutoMirrored.Rounded.ArrowBack, "Zurück", onClick = back)),
                Modifier.align(Alignment.TopStart).then(place))
            if (actions.isNotEmpty()) LiquidToolbar(actions, Modifier.align(Alignment.TopEnd).then(place))
        }
    }
}
