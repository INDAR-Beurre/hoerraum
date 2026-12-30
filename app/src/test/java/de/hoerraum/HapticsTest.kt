package de.hoerraum

import de.hoerraum.ui.Buzz
import de.hoerraum.ui.notesFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticsTest {
    @Test fun everyTouchHasAnEffectWithinRange() {
        for (deep in listOf(true, false)) for (buzz in Buzz.entries) {
            val notes = notesFor(buzz, deep)
            assertTrue("$buzz", notes.isNotEmpty() && notes.all { it.scale in .05f..1f && it.delay in 0..100 })
        }
    }

    @Test fun motorsWithoutDeepEffectsAreNeverAskedForThem() {
        // THUD, SPIN and LOW_TICK arrived with Android 12.
        for (buzz in Buzz.entries) assertTrue("$buzz", notesFor(buzz, deep = false).none { it.primitive in listOf(2, 3, 8) })
    }

    @Test fun marksOnTheWayAreTheLightest() {
        val strongest = Buzz.entries.associateWith { buzz -> notesFor(buzz, true).maxOf { it.scale } }
        assertEquals(strongest.values.min(), strongest.getValue(Buzz.Detent), 0f)
        assertTrue(Buzz.entries.filter { it.light }.all { strongest.getValue(it) < strongest.getValue(Buzz.Tap) })
    }
}
