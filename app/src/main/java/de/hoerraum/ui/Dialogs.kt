package de.hoerraum.ui

import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import de.hoerraum.glass.LocalGlassLook
import de.hoerraum.glass.LocalOnGlass
import de.hoerraum.glass.sheetTint
import java.util.function.Consumer

/** Material's text button with a click to feel. */
@Composable
fun QuietButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    TextButton(Haptics.with(action = onClick), modifier, enabled, content = content)

/** Material's icon button with a click to feel. */
@Composable
fun QuietIcon(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    IconButton(Haptics.with(action = onClick), modifier, content = content)

/**
 * A question over the page. A dialog has a window of its own and cannot be handed the page, so the
 * system blurs it. Where the phone does not do that, the dialog stays solid.
 */
@Composable
fun GlassDialog(onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit, dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null, text: @Composable (() -> Unit)? = null) {
    val glass = LocalGlassLook.current.refracts && Build.VERSION.SDK_INT >= 31 && crossWindowBlur()
    AlertDialog(onDismissRequest, {
        // The system moves the window by itself, in and out, however busy the app is.
        DialogMotion()
        if (glass && Build.VERSION.SDK_INT >= 31) BlurBehind()
        confirmButton()
    }, dismissButton = dismissButton, title = title,
        text = text?.let { inner -> { CompositionLocalProvider(LocalOnGlass provides glass) { inner() } } },
        containerColor = if (glass) sheetTint() else AlertDialogDefaults.containerColor)
}

@Composable
private fun DialogMotion() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    remember(window) { window.setWindowAnimations(de.hoerraum.R.style.DialogMotion); true }
}

@RequiresApi(31)
@Composable
private fun crossWindowBlur(): Boolean {
    val windows = LocalContext.current.getSystemService(WindowManager::class.java)
    var on by remember { mutableStateOf(windows.isCrossWindowBlurEnabled) }
    // Battery saver switches it off while the dialog may be open.
    DisposableEffect(windows) {
        val listener = Consumer<Boolean> { on = it }
        windows.addCrossWindowBlurEnabledListener(listener)
        onDispose { windows.removeCrossWindowBlurEnabledListener(listener) }
    }
    return on
}

@RequiresApi(31)
@Composable
private fun BlurBehind() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val radius = with(LocalDensity.current) { 22.dp.roundToPx() }
    DisposableEffect(window, radius) {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = radius }
        window.setDimAmount(.3f)
        onDispose { }
    }
}
