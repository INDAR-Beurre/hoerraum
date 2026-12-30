package de.hoerraum

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.hct.Hct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val Hues = 24

/**
 * The colour a cover is remembered by: the hue most of its colourful pixels share, or null for a cover
 * that is all but grey. Pale and nearly black pixels count little, however many there are.
 */
internal fun coverSeed(pixels: IntArray): Int? {
    val weight = FloatArray(Hues)
    val sums = Array(3) { FloatArray(Hues) }
    for (pixel in pixels) {
        val r = pixel shr 16 and 255; val g = pixel shr 8 and 255; val b = pixel and 255
        val high = maxOf(r, g, b); val span = high - minOf(r, g, b)
        if (span < 18) continue
        val hue = when (high) {
            r -> (g - b).toFloat() / span
            g -> 2f + (b - r).toFloat() / span
            else -> 4f + (r - g).toFloat() / span
        }.let { (it + 6f) % 6f / 6f }
        val bin = (hue * Hues).toInt().coerceAtMost(Hues - 1)
        val share = span / 255f
        weight[bin] += share
        sums[0][bin] += r * share; sums[1][bin] += g * share; sums[2][bin] += b * share
    }
    // Neighbours count as well, or a hue on the border of two parts would lose to a purer, smaller one.
    val best = (0 until Hues).maxBy { weight[it] + .5f * (weight[(it + 1) % Hues] + weight[(it + Hues - 1) % Hues]) }
    if (weight[best] < pixels.size * .007f) return null
    fun mean(channel: Int) = (sums[channel][best] / weight[best] + .5f).toInt().coerceIn(0, 255)
    return (255 shl 24) or (mean(0) shl 16) or (mean(1) shl 8) or mean(2)
}

/** A cover without any colour of its own. */
private const val Grey = 1

/** A show without a picture still gets a colour, and always the same one. */
internal fun nameSeed(name: String): Color = Color.hsl(((name.hashCode() * 47L) and 0xFFFF).toFloat() / 0x10000 * 360f, .62f, .46f)

/** Whether pages, cards and buttons wear the colours of their covers. Otherwise all share the chosen one. */
internal val LocalCoverColours = staticCompositionLocalOf { true }

/** Cover colours by address. Kept across starts, so nothing changes colour while the covers load. */
internal object CoverSeeds {
    private val known = mutableStateMapOf<String, Int>()
    /** What was on disk. Apart from [known], as it is filled while composing. */
    private val stored = HashMap<String, Int>()
    private val schemes = HashMap<Pair<Int, Boolean>, ColorScheme>()

    private fun store(context: Context) = context.getSharedPreferences("covers", Context.MODE_PRIVATE)
    private fun key(url: String) = url.hashCode().toString(36) + url.length

    /** 0 while the cover has not been looked at. */
    private fun value(context: Context, url: String) =
        known[url] ?: stored.getOrPut(url) { store(context).getInt(key(url), 0) }

    fun knows(context: Context, url: String) = value(context, url) != 0

    suspend fun learn(context: Context, url: String) {
        val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url)
            .size(64).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()).image ?: return
        val seed = withContext(Dispatchers.Default) {
            val small = Bitmap.createScaledBitmap(result.toBitmap(), 32, 32, true)
            coverSeed(IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) })
        } ?: Grey
        known[url] = seed
        store(context).edit().putInt(key(url), seed).apply()
    }

    /** The colours for a cover, or for the [name] of a show whose cover is missing or could not be loaded. */
    fun scheme(context: Context, url: String, name: String, dark: Boolean): ColorScheme? {
        val value = if (url.isBlank()) 0 else value(context, url)
        return when {
            value != 0 -> of(value, dark)
            name.isNotBlank() -> of(nameSeed(name).toArgb(), dark)
            else -> null
        }
    }

    fun of(seed: Int, dark: Boolean): ColorScheme = schemes.getOrPut(seed to dark) { coverScheme(seed, dark) }
}

internal fun coverScheme(seed: Int, dark: Boolean): ColorScheme =
    if (seed == Grey) dynamicColorScheme(seedColor = Color(0xFF808080), isDark = dark, style = PaletteStyle.Neutral)
    else dynamicColorScheme(seedColor = Color(seed), isDark = dark, style = PaletteStyle.TonalSpot).let { calm ->
        // Buttons are as colourful as the cover itself. The paper around them stays calm.
        val hct = Hct.fromInt(seed)
        calm.copy(primary = Color(Hct.from(hct.hue, hct.chroma.coerceIn(30.0, 64.0), if (dark) 80.0 else 40.0).toInt()))
    }

/** Buttons, bars and cards inside take the colour of the cover at [url]. The page and its text stay as they are. */
@Composable
internal fun CoverTheme(url: String, name: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val wanted = LocalCoverColours.current
    LaunchedEffect(url, wanted) { if (wanted && url.isNotBlank() && !CoverSeeds.knows(context, url)) CoverSeeds.learn(context, url) }
    Tinted(if (wanted) CoverSeeds.scheme(context, url, name, !de.hoerraum.glass.isLightSurface()) else null, content)
}

/** Colours for what has no cover. With one colour for the whole app they are its own second and third tone. */
internal enum class Shade(val seed: Int) { Honey(0xFFD9952B.toInt()), Lagoon(0xFF1F9488.toInt()), Clay(0xFFD8623F.toInt()) }

@Composable
internal fun ShadeTheme(shade: Shade?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = !de.hoerraum.glass.isLightSurface()
    Tinted(when {
        shade == null -> null
        LocalCoverColours.current -> CoverSeeds.of(shade.seed, dark)
        shade == Shade.Lagoon -> base.copy(primary = base.secondary, onPrimary = base.onSecondary,
            primaryContainer = base.secondaryContainer, onPrimaryContainer = base.onSecondaryContainer)
        else -> base.copy(primary = base.tertiary, onPrimary = base.onTertiary,
            primaryContainer = base.tertiaryContainer, onPrimaryContainer = base.onTertiaryContainer)
    }, content)
}

@Composable
private fun Tinted(own: ColorScheme?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val scheme = if (own == null) base else remember(own, base) { base.wearing(own) }
    // The same tree with and without a colour, so learning one keeps everything inside.
    MaterialTheme(colorScheme = scheme, content = content)
}

/** The coloured roles of [own] on the paper of this scheme. */
internal fun ColorScheme.wearing(own: ColorScheme) = copy(primary = own.primary, onPrimary = own.onPrimary,
    primaryContainer = own.primaryContainer, onPrimaryContainer = own.onPrimaryContainer,
    secondary = own.secondary, onSecondary = own.onSecondary,
    secondaryContainer = own.secondaryContainer, onSecondaryContainer = own.onSecondaryContainer,
    tertiary = own.tertiary, onTertiary = own.onTertiary,
    tertiaryContainer = own.tertiaryContainer, onTertiaryContainer = own.onTertiaryContainer)
