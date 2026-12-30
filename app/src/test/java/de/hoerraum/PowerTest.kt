package de.hoerraum

import de.hoerraum.glass.*
import org.junit.Assert.*
import org.junit.Test

class PowerTest {
    private val gb = 1_000_000_000L

    @Test fun `weak phones start with less`() {
        assertEquals(Power.Plain, powerGuess(true, 8 * gb, 3000, 0))
        assertEquals(Power.Plain, powerGuess(false, 2 * gb, 2000, 0))
        assertEquals(Power.Light, powerGuess(false, 39 * gb / 10, 2000, 0))
        assertEquals(Power.Light, powerGuess(false, 7 * gb, 2200, 0))
        assertEquals(Power.Full, powerGuess(false, 7 * gb, 2850, 0))
        assertEquals("a clock nobody may read says nothing", Power.Full, powerGuess(false, 7 * gb, 0, 0))
        assertEquals("the maker vouches for it", Power.Full, powerGuess(false, 7 * gb, 2200, 33))
    }

    @Test fun `late frames take one step down, for good`() {
        assertEquals(Power.Light to Power.Light, nextPower(Power.Full, Power.Full, Pace(200, 60)))
        assertEquals(Power.Plain to Power.Plain, nextPower(Power.Light, Power.Light, Pace(200, 60)))
        assertEquals(Power.Plain to Power.Plain, nextPower(Power.Plain, Power.Plain, Pace(900, 900)))
        assertEquals("not tried again", Power.Light to Power.Light, nextPower(Power.Light, Power.Light, Pace(5000, 0)))
    }

    @Test fun `room to spare takes one step up, and a few frames say nothing`() {
        assertEquals(Power.Full to Power.Full, nextPower(Power.Light, Power.Full, Pace(900, 5)))
        assertEquals(Power.Light to Power.Full, nextPower(Power.Light, Power.Full, Pace(500, 5)))
        assertEquals(Power.Light to Power.Full, nextPower(Power.Light, Power.Full, Pace(900, 90)))
        assertEquals(Power.Full to Power.Full, nextPower(Power.Full, Power.Full, Pace(100, 100)))
    }

    @Test fun `a small blur is never shrunk`() {
        assertEquals(1f, shrinkFor(1f, true), 0f)
        assertEquals(2f, shrinkFor(4f, true), 0f)
        assertEquals(4f, shrinkFor(11f, true), 0f)
        assertEquals(2f, shrinkFor(11f, false), 0f)
    }

    @Test fun `painted glass is no choice of the person`() {
        assertEquals(GlassLook().copy(power = Power.Plain).refracts, false)
        assertTrue(GlassLook().copy(power = Power.Plain).liquid)
    }
}
