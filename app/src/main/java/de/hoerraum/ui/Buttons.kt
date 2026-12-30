// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package de.hoerraum.ui

import androidx.compose.runtime.getValue
import de.hoerraum.glass.liquidTug
import de.hoerraum.glass.LocalGlassLook
import de.hoerraum.glass.fillOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class SoftButtonStyle {
    /** The one main action: filled with the primary colour. */
    Primary,

    /** Everything else: the card colour with the soft line. */
    Neutral,

    /** A wash of primary, between the two. */
    Tonal,

    /** Line only. */
    Outline
}

/** Filled buttons stand on their colour alone. Only the quiet ones need a line. */
@Composable
private fun rimOf(style: SoftButtonStyle): BorderStroke? = when (style) {
    SoftButtonStyle.Primary, SoftButtonStyle.Tonal -> if (LocalGlassLook.current.refracts) softBorder() else null
    else -> softBorder()
}

/**
 * No ripple: the change of shape and the give already answer a press. A ripple also sticks on a button
 * whose press opens a menu over it, and leaves it a shade off its own colour.
 */
@Composable
private fun Still(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalRippleConfiguration provides null, content = content)

/** The Material button: a bordered pill that morphs to a rounded rectangle while pressed. */
@Composable
fun SoftButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: SoftButtonStyle = SoftButtonStyle.Primary,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val (container, ink) = when (style) {
        SoftButtonStyle.Primary -> scheme.primary to scheme.onPrimary
        SoftButtonStyle.Neutral -> fillOf(scheme.surfaceContainerHigh) to scheme.onSurface
        SoftButtonStyle.Tonal -> scheme.primaryContainer to scheme.onPrimaryContainer
        SoftButtonStyle.Outline -> Color.Transparent to scheme.onSurface
    }
    val rim = rimOf(style)
    val body = fading(container, style)
    val words = fading(ink, style)
    Still { Button(
        onClick = Haptics.with(action = onClick),
        shapes = ButtonDefaults.shapes(),
        modifier = modifier
            .liquidTug(maxX = 10.dp, maxY = 8.dp, grab = true).heightIn(min = 44.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = body, contentColor = words),
        border = rim,
        interactionSource = interactionSource
    ) {
        Row(Modifier, Arrangement.Center, Alignment.CenterVertically, content)
    } }
}

/** A round bordered icon button for the content layer. In floating chrome use GlassIconButton. */
@Composable
fun SoftIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    style: SoftButtonStyle = SoftButtonStyle.Neutral,
    size: Dp = 48.dp,
    onClick: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val (container, ink) = when (style) {
        SoftButtonStyle.Primary -> scheme.primary to scheme.onPrimary
        SoftButtonStyle.Tonal -> scheme.primaryContainer to scheme.onPrimaryContainer
        SoftButtonStyle.Neutral -> fillOf(scheme.surfaceContainerHigh) to scheme.onSurface
        SoftButtonStyle.Outline -> Color.Transparent to scheme.onSurface
    }
    val rim = rimOf(style)
    val body = fading(container, style)
    val sign = fading(ink, style)
    Still { OutlinedIconButton(
        onClick = Haptics.with(action = onClick),
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier
            .liquidTug(maxX = 8.dp, maxY = 8.dp, grab = true).size(size),
        colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = body, contentColor = sign),
        border = rim
    ) { SwapIcon(icon, description, Modifier.size(22.dp)) } }
}
