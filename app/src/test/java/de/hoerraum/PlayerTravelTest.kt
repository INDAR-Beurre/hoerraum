package de.hoerraum

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTravelTest {
    private val from = Rect(54f, 1290f, 138f, 1374f)
    private val rest = Rect(76f, 190f, 644f, 758f)

    @Test fun `it starts and ends exactly in place`() {
        assertEquals(from, travelling(from, rest, 0f))
        assertEquals(rest, travelling(from, rest, 1f))
    }

    @Test fun `it only ever grows and has its size before the page has arrived`() {
        val widths = (0..100).map { travelling(from, rest, it / 100f).width }
        assertTrue(widths.zipWithNext().all { (a, b) -> b >= a - .01f })
        assertTrue(rest.width - travelling(from, rest, .98f).width < 1f)
    }

    @Test fun `it stays square and inside the card`() {
        for (step in 0..100) {
            val at = travelling(from, rest, step / 100f)
            assertEquals(at.width, at.height, .01f)
            assertTrue(at.top >= 1270f * (1 - step / 100f))
        }
    }

    @Test fun `a pressed key takes its room from the others`() {
        val rest = de.hoerraum.ui.classicShares(0f, 0f, 0f)
        val held = de.hoerraum.ui.classicShares(1f, 0f, 0f)
        assertEquals(1f, rest.sum(), .001f)
        assertEquals(1f, held.sum(), .001f)
        assertTrue(held[0] > rest[0] && held[1] < rest[1] && held[2] < rest[2])
        assertEquals(rest[0], rest[2], 0f)
    }
}
