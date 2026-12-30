package de.hoerraum

import de.hoerraum.glass.GlassLook
import de.hoerraum.glass.edgeFor
import de.hoerraum.ui.transportShape
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class DesignTest {
    private val still = floatArrayOf(0f, 0f)

    @Test fun transportKeepsItsWidthWhileAKeyIsHeld() {
        fun total(shape: de.hoerraum.ui.TransportShape) = shape.left[2] + shape.width[2] - shape.left[0]
        assertEquals(272f, total(transportShape(1f, still, still, still)), .01f)
        for (key in 0..2) {
            val held = List(3) { if (it == key) floatArrayOf(1f, 1f) else still }
            val shape = transportShape(1f, held[0], held[1], held[2])
            assertEquals(272f, total(shape), .01f)
            // Once the neighbours have given way, every gap is back to 8 dp.
            assertEquals(8f, shape.left[1] - shape.left[0] - shape.width[0], .01f)
            assertEquals(8f, shape.left[2] - shape.left[1] - shape.width[1], .01f)
        }
    }

    @Test fun skipKeysHideBehindPlay() {
        val shape = transportShape(0f, still, still, still)
        assertTrue(shape.left[0] >= shape.left[1])
        assertTrue(shape.left[2] + shape.width[2] <= shape.left[1] + shape.width[1] + .01f)
    }

    @Test fun glassSettingsSurviveBrokenValues() {
        val look = GlassLook.of(true, Float.NaN, 9f, -4f, Float.POSITIVE_INFINITY, Float.NaN)
        assertEquals(GlassLook().sway, look.sway, 0f)
        assertEquals(0f, de.hoerraum.glass.rubber(120f, 0f), 0f)
        assertEquals(GlassLook().tint, look.tint, 0f)
        assertEquals(1f, look.bend, 0f)
        assertEquals(0f, look.blur, 0f)
        assertEquals(GlassLook().fringe, look.fringe, 0f)
    }

    @Test fun glassEdgeGrowsWithHeight() {
        assertEquals(20f, edgeFor(96f).first, .01f)
        assertEquals(6f, edgeFor(10f).first, .01f)
        val steps = (32..200 step 4).map { edgeFor(it.toFloat()).first }
        assertEquals(steps.sorted(), steps)
    }

    @Test fun washKeepsHueAndReadableLightness() {
        for (cover in listOf(0xFF141C50, 0xFFCF7132, 0xFFFFFFFF, 0xFF000000, 0xFF00FF00)) for (light in listOf(true, false)) {
            val out = washPixels(IntArray(WashSide * WashSide) { cover.toInt() }, light)[40]
            val rgb = listOf(out shr 16 and 255, out shr 8 and 255, out and 255)
            val lightness = (rgb.max() + rgb.min()) / 510f
            assertTrue("$cover $light $lightness", if (light) lightness in .68f.. .90f else lightness in .14f.. .36f)
        }
        val orange = washPixels(IntArray(WashSide * WashSide) { 0xFFCF7132.toInt() }, true)[0]
        assertTrue((orange shr 16 and 255) > (orange shr 8 and 255) && (orange shr 8 and 255) > (orange and 255))
        val grey = washPixels(IntArray(WashSide * WashSide) { 0xFF808080.toInt() }, true)[0]
        assertTrue(abs((grey shr 16 and 255) - (grey and 255)) <= 1)
    }

    @Test fun queueOrder() {
        val list = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), list.moved(0, 2))
        assertEquals(listOf("d", "a", "b", "c"), list.moved(3, 0))
        assertEquals(list, list.moved(1, 9))
        assertEquals(list, list.moved(-1, 0))
    }

    @Test fun rates() {
        assertEquals("1×", rateLabel(1f))
        assertEquals("1,15×", rateLabel(1.15f))
        assertEquals("2,35×", rateLabel(2.3500001f))
        assertEquals("1,1×", rateLabel(1.1f))
    }
}
