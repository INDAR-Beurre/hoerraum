package de.hoerraum

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal const val WashSide = 16

/**
 * A cover turned into a soft field of its own colours, small enough to be stretched over the screen
 * without any blur at run time. Hue and strength come from the cover, lightness from the theme, so
 * text on it stays readable whether the cover is navy or orange.
 */
internal fun washPixels(source: IntArray, light: Boolean): IntArray {
    require(source.size == WashSide * WashSide)
    val channels = Array(3) { c -> FloatArray(source.size) { (source[it] shr (16 - 8 * c) and 255) / 255f } }
    repeat(3) {
        for (channel in channels) {
            val before = channel.copyOf()
            for (y in 0 until WashSide) for (x in 0 until WashSide) {
                var sum = 0f
                for (dy in -2..2) for (dx in -2..2) sum += before[(y + dy).coerceIn(0, WashSide - 1) * WashSide + (x + dx).coerceIn(0, WashSide - 1)]
                channel[y * WashSide + x] = sum / 25f
            }
        }
    }
    return IntArray(source.size) { i ->
        val r = channels[0][i]; val g = channels[1][i]; val b = channels[2][i]
        val high = maxOf(r, g, b)
        val low = minOf(r, g, b)
        val lightness = (high + low) / 2f
        val wanted = (if (light) .80f else .25f) + (lightness - .5f) * (if (light) .14f else .16f)
        val saturation = ((high - low) / (1f - abs(2f * lightness - 1f)).coerceAtLeast(.05f)).coerceIn(0f, .72f)
        val reach = (1f - abs(2f * wanted - 1f)) * saturation / 2f
        val span = (high - low).coerceAtLeast(.0001f)
        // Same place between the lowest and highest channel keeps the hue.
        fun channel(value: Float) = ((wanted - reach + 2f * reach * (value - low) / span).coerceIn(0f, 1f) * 255f + .5f).toInt()
        (255 shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}

@Stable
internal class CoverWash {
    var old by mutableStateOf<ImageBitmap?>(null)
    var now by mutableStateOf<ImageBitmap?>(null)
    val change = Animatable(1f)
}

private val washes = object : LinkedHashMap<String, ImageBitmap>(16, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > 24
}

/** The field of the cover at [url]. Where covers give no colour, or there is none, it is one even field instead. */
@Composable
internal fun rememberCoverWash(url: String, name: String): CoverWash {
    val covers = LocalCoverColours.current
    val light = de.hoerraum.glass.isLightSurface()
    val context = LocalContext.current
    val wash = remember { CoverWash() }
    val even = if (!covers) ink.primaryContainer else CoverSeeds.scheme(context, "", name, !light)?.primaryContainer ?: ink.primaryContainer
    LaunchedEffect(url, light, covers, even) {
        fun plain() = IntArray(4) { even.toArgb() }.let { Bitmap.createBitmap(it, 2, 2, Bitmap.Config.ARGB_8888).asImageBitmap() }
        val key = "$light $url"
        val image = if (!covers || url.isBlank()) plain() else washes[key] ?: run {
            // Kept out of the memory cache, where it would take the place of the real cover.
            val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url)
                .size(64).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build())
            withContext(Dispatchers.Default) {
                result.image?.toBitmap()?.let { cover ->
                    val small = Bitmap.createScaledBitmap(cover, WashSide, WashSide, true)
                    val pixels = IntArray(WashSide * WashSide)
                    small.getPixels(pixels, 0, WashSide, 0, 0, WashSide, WashSide)
                    Bitmap.createBitmap(washPixels(pixels, light), WashSide, WashSide, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
            }?.also { washes[key] = it } ?: plain()
        }
        if (image === wash.now) return@LaunchedEffect
        wash.old = wash.now
        wash.now = image
        wash.change.snapTo(0f)
        wash.change.animateTo(1f, tween(320))
        wash.old = null
    }
    return wash
}

/** Fills [area] with the page colour and the cover's colours, strongest behind the cover itself. */
internal fun DrawScope.drawWash(wash: CoverWash, ground: Color, area: Size, amount: Float = 1f) {
    drawRect(ground, size = area)
    val share = wash.change.value
    val to = IntSize(area.width.toInt() + 1, area.height.toInt() + 1)
    fun paint(image: ImageBitmap?, alpha: Float) {
        if (image != null && alpha > 0f) drawImage(image, dstSize = to, alpha = alpha, filterQuality = FilterQuality.Medium)
    }
    if (wash.old == null && wash.now == null) return
    paint(wash.old, amount)
    paint(wash.now, amount * share)
    if (wash.now == null) drawRect(ground.copy(alpha = share), size = area)
    drawRect(Brush.verticalGradient(0f to ground.copy(alpha = .12f), .5f to ground.copy(alpha = .4f), 1f to ground.copy(alpha = .88f),
        startY = 0f, endY = area.height), size = area)
}
