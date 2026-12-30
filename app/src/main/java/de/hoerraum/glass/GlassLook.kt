package de.hoerraum.glass

import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/** Everything about the glass a person can set. Each share runs from 0 to 1. */
@Immutable
data class GlassLook(
    /** Real refraction. Off, or before Android 13, the same shapes are painted instead. */
    val liquid: Boolean = true,
    /** How much colour is in the glass: 0 is nearly clear, 1 is solid. */
    val tint: Float = .7f,
    /** How far the edge bends what is behind it. */
    val bend: Float = .5f,
    /** How soft the page behind becomes. */
    val blur: Float = .55f,
    /** How far the colours split at the edge. */
    val fringe: Float = .3f,
    /** How far a held slider gives way up and down. Also without glass. */
    val sway: Float = .5f,
    /** What this phone manages. Not a choice and never saved. */
    val power: Power = Power.Full,
) {
    val refracts get() = liquid && canRefract && power != Power.Plain

    companion object {
        val canRefract = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        fun of(liquid: Boolean, tint: Float, bend: Float, blur: Float, fringe: Float, sway: Float = .5f): GlassLook {
            fun share(value: Float, or: Float) = if (value.isFinite()) value.coerceIn(0f, 1f) else or
            val base = GlassLook()
            return GlassLook(liquid, share(tint, base.tint), share(bend, base.bend), share(blur, base.blur), share(fringe, base.fringe), share(sway, base.sway))
        }
    }
}

val LocalGlassLook = compositionLocalOf { GlassLook() }
