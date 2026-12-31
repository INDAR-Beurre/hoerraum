// Adapted for Hörraum from nazrielnr/material-glass 1491ce5 (Apache-2.0).
package de.hoerraum.glass

import de.hoerraum.tr
import de.hoerraum.R
import de.hoerraum.ui.fading
import de.hoerraum.ui.SwapIcon
import de.hoerraum.motion.LocalReducedMotion
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import de.hoerraum.ui.Haptics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Material's navigation and action components in their glass form:
 * navigation bar -> LiquidTabBar, navigation rail -> LiquidRail, navigation drawer -> LiquidSidebar,
 * floating toolbar -> LiquidToolbar, search bar -> LiquidSearchField, FAB -> LiquidFab.
 */

/** One destination. [filled] is shown while selected, [icon] otherwise. */
class LiquidItem(val label: String, val icon: ImageVector, val filled: ImageVector = icon)

@Composable
private fun inkOf(selected: Boolean): Color = with(MaterialTheme.colorScheme) {
    val held = LocalLensHeld.current
    fading(when {
        !selected -> onSurface
        // On the solid pill; once the pill has turned into a lens the colour moves to the icon.
        held -> primary
        else -> onPrimary
    }, selected to held, tween(150))
}

/** Large text grows the names under the icons only as far as four of them fit side by side. */
@Composable
private fun barLabel(): androidx.compose.ui.text.TextStyle {
    val style = MaterialTheme.typography.labelSmall
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    return if (scale <= 1.2f) style else style.copy(fontSize = style.fontSize * (1.2f / scale), lineHeight = style.lineHeight * (1.2f / scale))
}

/** The floating tab bar, with names under the icons or icons alone. */
@Composable
fun LiquidTabBar(
    items: List<LiquidItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    labels: Boolean = true,
    /** See [LiquidSwitcher]: set both when the places are pages that can be swiped. */
    position: (() -> Float)? = null,
    onDrag: (suspend (Float) -> Unit)? = null,
    onHold: ((Boolean) -> Unit)? = null
) {
    LiquidSwitcher(
        items.size, selected, onSelect, modifier, if (labels) 64.dp else 56.dp,
        position = position, onDrag = onDrag, onHold = onHold
    ) { i, on ->
        val item = items[i]
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                if (on) item.filled else item.icon,
                if (labels) null else item.label,
                Modifier.size(if (labels) 24.dp else 26.dp),
                tint = inkOf(on)
            )
            if (labels) Text(item.label, style = barLabel(), color = inkOf(on), maxLines = 1, softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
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
    modifier: Modifier = Modifier,
    style: RailStyle = RailStyle.Icons
) {
    val labels = style == RailStyle.Labelled
    LiquidSwitcher(
        items.size, selected, onSelect, modifier.width(style.width),
        height = style.cell * items.size + 10.dp, vertical = true, cornerRadius = 30.dp
    ) { i, on ->
        val item = items[i]
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (on) item.filled else item.icon, if (labels) null else item.label, Modifier.size(24.dp), tint = inkOf(on))
            if (labels) Text(item.label, style = barLabel(), color = inkOf(on), maxLines = 1, softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

class ToolbarAction(val icon: ImageVector, val label: String, val on: Boolean = false, val onClick: () -> Unit)

/** A glass capsule of icon actions. An action that is on sits in a tinted circle. */
@Composable
fun LiquidToolbar(actions: List<ToolbarAction>, modifier: Modifier = Modifier) {
    Row(
        modifier.liquidTug(maxX = 10.dp, maxY = 8.dp, grab = true)
            .liquidGlass(28.dp, glassTint()).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        actions.forEach { action ->
            val source = remember { MutableInteractionSource() }
            val corner = pressCorner(source, 24.dp, 12.dp)
            val pressed by source.collectIsPressedAsState()
            val touch by animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 60 else 240), label = "Berührung")
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(corner))
                    .background(if (action.on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = .10f * touch))
                    .clickable(source, indication = null, role = Role.Button, onClick = Haptics.with(action = action.onClick)),
                contentAlignment = Alignment.Center
            ) { SwapIcon(action.icon, action.label, Modifier.size(22.dp), tint = inkOf(action.on)) }
        }
    }
}

@Composable
fun LiquidSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = tr(R.string.search)
) {
    val scheme = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val reduced = LocalReducedMotion.current
    val state = rememberTextFieldState(query)
    val latestQuery by rememberUpdatedState(query)
    val latestChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(query) {
        if (state.text.toString() != query) state.setTextAndPlaceCursorAtEnd(query)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != latestQuery) latestChange(text)
        }
    }
    val hasText = state.text.isNotEmpty()
    Row(
        modifier.height(52.dp).liquidGlass(26.dp, glassTint()).padding(start = 16.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = scheme.onSurfaceVariant)
        BasicTextField(
            state = state,
            modifier = Modifier.weight(1f).padding(end = if (!hasText) 10.dp else 0.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { keyboard?.hide() },
            decorator = { field ->
                if (!hasText) {
                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                }
                field()
            }
        )
        AnimatedVisibility(
            hasText,
            enter = if (reduced) EnterTransition.None else scaleIn(spring(.55f, 520f), .4f) + fadeIn(tween(110)),
            exit = if (reduced) ExitTransition.None else scaleOut(tween(120), .5f) + fadeOut(tween(110))
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = Haptics.with { state.clearText(); latestChange("") }),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Cancel, tr(R.string.search_clear),
                    Modifier.size(20.dp),
                    tint = scheme.onSurfaceVariant
                )
            }
        }
    }
}
