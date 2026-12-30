package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptionDisplayTest {
    @get:org.junit.Rule val german = SpeaksGerman()

    @Test fun singleSpeakerHasNoLabelsAndOriginalCuesAreUntouched() {
        val source = listOf(Caption(100, 150, "Speaker 0: Guten"), Caption(150, 300, "Speaker 0: Morgen"))
        assertEquals(listOf(Caption(100, 150, "Guten"), Caption(150, 300, "Morgen")), readableCaptions(source))
        assertEquals("Speaker 0: Guten", source.first().text)
    }

    @Test fun markChangesOnlyAndPreserveRealNames() {
        val source = listOf("Speaker 0: Eins", "Speaker 0: Zwei", "Speaker 1: Drei", "Speaker 0: Vier", "Anna: Fünf")
        assertEquals(listOf("Stimme 1 · Eins", "Zwei", "Stimme 2 · Drei", "Stimme 1 · Vier", "Anna: Fünf"),
            readableCaptions(source.map { Caption(0, 200, it) }).map { it.text })
    }
}
