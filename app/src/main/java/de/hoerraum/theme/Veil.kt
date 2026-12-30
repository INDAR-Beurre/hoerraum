package de.hoerraum.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.withFrameNanos
import de.hoerraum.Touch
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A picture of the screen as it was, laid over the new one. The new one opens in it as a circle, from where the
 * finger was. Mixing the two instead would pass a point where text and paper are the same grey, and mixing the
 * colours would draw the whole app anew for every step.
 */
internal object Veil {
    suspend fun over(window: Window, change: () -> Unit) {
        val before = withTimeoutOrNull(250) { picture(window) } ?: return change()
        val overlay = window.decorView.overlay
        val from = Touch.recent()
        val veil = Old(before, from?.x ?: (before.width / 2f), from?.y ?: 0f).apply { setBounds(0, 0, before.width, before.height) }
        overlay.add(veil)
        try {
            change()
            // The new colours are in place underneath before the old ones go, however long that takes.
            repeat(2) { withFrameNanos { } }
            animate(0f, 1f, animationSpec = tween(460, easing = FastOutSlowInEasing)) { share, _ -> veil.open(share) }
        } finally { overlay.remove(veil) }
    }

    private class Old(private val picture: Bitmap, private val x: Float, private val y: Float) : Drawable() {
        private val far = hypot(maxOf(x, picture.width - x), maxOf(y, picture.height - y))
        private val hole = Path()
        fun open(share: Float) {
            hole.rewind()
            hole.addCircle(x, y, far * share, Path.Direction.CW)
            invalidateSelf()
        }
        override fun draw(canvas: Canvas) {
            val saved = canvas.save()
            canvas.clipOutPath(hole)
            canvas.drawBitmap(picture, 0f, 0f, null)
            canvas.restoreToCount(saved)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private suspend fun picture(window: Window): Bitmap? = suspendCancellableCoroutine { done ->
        val view = window.decorView
        if (view.width <= 0 || view.height <= 0 || !view.isAttachedToWindow) { done.resume(null); return@suspendCancellableCoroutine }
        try {
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, picture, { result -> if (done.isActive) done.resume(picture.takeIf { result == PixelCopy.SUCCESS }) },
                Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) { done.resume(null) // The window has nothing on screen yet.
        } catch (_: OutOfMemoryError) { done.resume(null) }
    }
}
