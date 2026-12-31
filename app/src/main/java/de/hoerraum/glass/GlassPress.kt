// Press geometry and springs adapted from Rahkeen/MaterialGlass b7e7b67 (MIT, see licenses/MaterialGlass-MIT.txt).
package de.hoerraum.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import de.hoerraum.motion.LocalReducedMotion
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch

/** How much a pressed piece of glass grows, in both directions. */
internal const val PressGrowth = .12f

/**
 * One press on three springs: the shape squishes first, the size follows, and whatever stands next to
 * it is pushed away last and swings back. All three are read while drawing.
 */
@Stable
class GlassPress internal constructor() {
    internal val size = Animatable(0f, .001f)
    internal val shape = Animatable(0f, .001f)
    internal val push = Animatable(0f, .001f)

    val grown get() = size.value.coerceAtLeast(0f)
    val squished get() = shape.value.coerceIn(0f, 1f)
    val shoved get() = push.value
    val scale get() = 1f + PressGrowth * grown
}

@Composable
fun rememberGlassPress(source: InteractionSource): GlassPress {
    val reduced = LocalReducedMotion.current
    val press = remember { GlassPress() }
    LaunchedEffect(source, press, reduced) {
        if (reduced) {
            press.size.snapTo(0f)
            press.shape.snapTo(0f)
            press.push.snapTo(0f)
            return@LaunchedEffect
        }
        // Set here and not read from the springs: press and release can arrive in the same frame.
        var began = false
        source.interactions.scan(emptySet<PressInteraction.Press>()) { held, now ->
            when (now) {
                is PressInteraction.Press -> held + now
                is PressInteraction.Release -> held - now.press
                is PressInteraction.Cancel -> held - now.press
                else -> held
            }
        }.map { it.isNotEmpty() }.distinctUntilChanged().collectLatest { down ->
            val target = if (down) 1f else 0f
            // Even a quick tap plays most of the press before it lets go.
            if (down) began = true else {
                if (!began) return@collectLatest
                snapshotFlow { press.size.value }.first { it > .75f }
            }
            // Outside collectLatest's scope: letting go must not cut the press short.
            this@LaunchedEffect.launch { press.shape.animateTo(target, spring(.7f, 900f)) }
            this@LaunchedEffect.launch { press.push.animateTo(target, spring(.45f, 110f)) }
            this@LaunchedEffect.launch { press.size.animateTo(target, spring(.62f, 420f)) }
        }
    }
    return press
}

/** The corner a piece of glass squishes into, by its height. */
internal fun pressedCorner(height: Dp): Dp = when {
    height <= 32.dp -> 8.dp
    height <= 40.dp -> lerp(8f, 12f, (height.value - 32f) / 8f).dp
    height <= 56.dp -> lerp(12f, 16f, (height.value - 40f) / 16f).dp
    height <= 64.dp -> 16.dp
    height <= 96.dp -> lerp(16f, 20f, (height.value - 64f) / 32f).dp
    else -> 24.dp
}
