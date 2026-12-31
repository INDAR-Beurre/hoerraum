package de.hoerraum.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import de.hoerraum.motion.LocalReducedMotion
import kotlinx.coroutines.launch

/**
 * A spring acknowledgement for toggles: saving something should visibly stay put.
 * Read the state in a graphicsLayer, so the bounce never recomposes the control.
 */
@Composable
internal fun rememberAcknowledgement(value: Boolean): State<Float> {
    val reduced = LocalReducedMotion.current
    val at = remember { Animatable(1f) }
    var old by remember { mutableStateOf(value) }
    LaunchedEffect(value, reduced) {
        if (old != value) {
            old = value
            if (reduced) {
                at.snapTo(1f)
            } else {
                at.snapTo(.82f)
                at.animateTo(1f, spring(dampingRatio = .56f, stiffness = 500f))
            }
        }
    }
    return at.asState()
}

/** The icon turns toward the seek direction, then springs back. Repeated taps restart cleanly. */
@Composable
internal fun SeekResponseButton(
    icon: ImageVector,
    description: String,
    degrees: Float,
    onClick: () -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val turn = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(Modifier.size(60.dp).clickable(
        interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button
    ) {
        Haptics.play(Buzz.Tap)
        onClick()
        if (!reduced) scope.launch {
            turn.snapTo(1f)
            turn.animateTo(0f, spring(dampingRatio = .54f, stiffness = 420f))
        }
    }, contentAlignment = Alignment.Center) {
        Icon(icon, description, Modifier.size(32.dp).graphicsLayer {
            val amount = if (reduced) 0f else turn.value
            rotationZ = degrees * amount
            scaleX = 1f - .16f * amount
            scaleY = scaleX
        })
    }
}
