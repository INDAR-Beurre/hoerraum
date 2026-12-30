package de.hoerraum

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import de.hoerraum.theme.accentColor
import org.junit.Assert.*
import org.junit.Test

class CoverInkTest {
    private fun cover(vararg parts: Pair<Int, Int>) = IntArray(1024).also { all ->
        var at = 0
        parts.forEach { (color, share) -> repeat(share * 1024 / 100) { all[at++] = color } }
        while (at < all.size) all[at++] = parts.last().first
    }

    private fun contrast(a: Color, b: Color): Float {
        val high = maxOf(a.luminance(), b.luminance()); val low = minOf(a.luminance(), b.luminance())
        return (high + .05f) / (low + .05f)
    }

    @Test fun `one colour is found as it is`() =
        assertEquals(0xFFCC6E33.toInt(), coverSeed(cover(0xFFCC6E33.toInt() to 100)))

    @Test fun `a small mark on black or white decides`() {
        val purple = 0xFF6A2BD9.toInt()
        assertEquals(purple, coverSeed(cover(purple to 6, 0xFFFFFFFF.toInt() to 94)))
        assertEquals(purple, coverSeed(cover(purple to 6, 0xFF050505.toInt() to 94)))
    }

    @Test fun `grey and empty covers have no colour`() {
        assertNull(coverSeed(cover(0xFF777777.toInt() to 50, 0xFFFFFFFF.toInt() to 50)))
        assertNull(coverSeed(IntArray(1024)))
    }

    @Test fun `the larger of two colours wins`() =
        assertEquals(0xFF1F6FC9.toInt(), coverSeed(cover(0xFFD02020.toInt() to 30, 0xFF1F6FC9.toInt() to 70)))

    @Test fun `a show without a picture always gets the same colour`() {
        assertEquals(nameSeed("Lage der Nation"), nameSeed("Lage der Nation"))
        assertNotEquals(nameSeed("Lage der Nation"), nameSeed("Hotel Matze"))
    }

    @Test fun `letters stand in for a missing picture`() {
        assertEquals("LN", initials("Lage der Nation"))
        assertEquals("S", initials("Sternengeschichten"))
        assertEquals("MK", initials("mein kanal"))
        assertEquals("", initials("…"))
    }

    @Test fun `words stay readable on every colour`() {
        val seeds = (0 until 360 step 10).flatMap { hue -> listOf(.2f, .6f, 1f).flatMap { s -> listOf(.1f, .5f, .9f).map { Color.hsl(hue.toFloat(), s, it).toArgb() } } } + 1
        for (seed in seeds) for (dark in listOf(false, true)) coverScheme(seed, dark).run {
            assertTrue("$seed $dark", contrast(primary, onPrimary) >= 4.5f)
            assertTrue("$seed $dark", contrast(primaryContainer, onPrimaryContainer) >= 4.5f)
        }
    }

    @Test fun `the dots of a cover come back as they were`() {
        val cover = IntArray(WashSide * WashSide) { (255 shl 24) or (it shl 16) or ((255 - it) shl 8) or (it * 7 and 255) }
        assertArrayEquals(cover, dots(dots(cover)))
        assertNull(dots("kein Bild"))
        assertNull(dots(""))
    }

    @Test fun `own colours are read, anything else is not`() {
        assertEquals(Color(0xFF12AB9F), accentColor("#12AB9F"))
        assertNull(accentColor("#12AB9"))
        assertNull(accentColor("#GGGGGG"))
        assertNull(accentColor(de.hoerraum.theme.CoverColours))
        assertNotNull(accentColor("teal"))
    }
}
