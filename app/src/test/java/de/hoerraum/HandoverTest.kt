package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class HandoverTest {
    private val fits = { it: String -> it.startsWith("https") }

    @Test fun theCurrentEpisodeKeepsItsPlaceWhenOthersStayBehind() {
        val moving = movable(listOf("https1", "content", "https2", "https3"), 2, fits)
        assertEquals(listOf("https1", "https2", "https3"), moving.items)
        assertEquals(1, moving.index)
    }

    @Test fun anOwnRecordingDoesNotStartSomethingElse() {
        val moving = movable(listOf("https1", "content", "https2"), 1, fits)
        assertTrue(moving.items.isEmpty()); assertEquals(-1, moving.index)
        assertEquals(-1, movable(emptyList(), 0, fits).index)
        assertEquals(-1, movable(listOf("https"), -1, fits).index)
    }

    @Test fun soundTypesFollowTheEnding() {
        assertEquals("audio/mpeg", audioType("https://a.example/folge.mp3?token=x.m4a"))
        assertEquals("audio/mp4", audioType("https://a.example/folge.M4A"))
        assertEquals("audio/ogg", audioType("https://a.example/folge.opus"))
        assertEquals("audio/mpeg", audioType("https://a.example/stream"))
    }

    @Test fun devicesGetTheirSign() {
        assertEquals(SpeakerKind.Group, speakerKind(1000, ""))
        assertEquals(SpeakerKind.Hub, speakerKind(1, "Google Nest Hub"))
        assertEquals(SpeakerKind.Screen, speakerKind(1, "Chromecast"))
        assertEquals(SpeakerKind.Speaker, speakerKind(2, "Google Nest Mini"))
        assertEquals(SpeakerKind.Speaker, speakerKind(0, ""))
    }

    @Test fun theSpeedButtonGoesRound() {
        assertEquals(1.2f, nextRate(1f)); assertEquals(2f, nextRate(1.8f)); assertEquals(1f, nextRate(2f))
        assertEquals(1f, nextRate(.7f)); assertEquals(1f, nextRate(3f)); assertEquals(1.5f, nextRate(1.25f))
    }
}
