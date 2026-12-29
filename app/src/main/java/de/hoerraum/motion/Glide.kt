package de.hoerraum.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.cancellation.CancellationException

/**
 * One moving value that a finger and a spring can hand to each other.
 *
 * [jump] places it at once, without a coroutine, so several touch events in one frame all count.
 * A new [glideTo] takes over the speed of the one it interrupts. Read [value] in layout or drawing.
 */
@Stable
class Glide(initial: Float) {
    var value by mutableFloatStateOf(initial)
        private set
    private var speed = 0f
    private var turn = 0

    private class Interrupted : CancellationException("Interrupted")

    fun jump(to: Float) {
        turn++
        speed = 0f
        value = to
    }

    /** False when a finger or a newer movement took over before the end. */
    suspend fun glideTo(target: Float, spec: AnimationSpec<Float>, velocity: Float = speed): Boolean {
        val mine = ++turn
        if (value == target && velocity == 0f) return true
        return try {
            animate(value, target, velocity, spec) { now, v ->
                if (turn != mine) throw Interrupted()
                value = now
                speed = v
            }
            speed = 0f
            true
        } catch (_: Interrupted) { false }
    }
}
