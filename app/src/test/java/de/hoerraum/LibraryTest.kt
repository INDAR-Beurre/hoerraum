package de.hoerraum

import de.hoerraum.ai.timestamp
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    @get:org.junit.Rule val german = SpeaksGerman()

    @Test fun onlyCanonicalPublisherPagesCanBeSaved() {
        assertEquals("https://www.faz.net/podcasts/zeit/folge-1234567.html",
            publisherLink("Mein Podcast https://faz.net/podcasts/zeit/folge-1234567.html?utm_source=abc#position"))
        assertEquals("Mein podcast", linkLabel("https://www.faz.net/aktuell/mein-podcast-1234567.html"))
        assertTrue(stations.all { publisherLink(it.page) == it.page })
        for (invalid in listOf(
            "http://www.faz.net/podcasts/", "https://www.faz.net.evil.example/podcasts/",
            "https://faz.net@example.org/aktuell/episode", "https://user:code@faz.net/podcasts/",
            "https://faz.net:8989/podcasts/x", "https://www.faz.net/mein-abo/account",
            "https://www.faz.net/podcasts/../login/", "https://faz.net/podcasts/%2e%2e/token",
            "https://www.faz.net/login?next=/podcasts/", "intent://www.faz.net/podcasts/"
        )) assertNull(invalid, publisherLink(invalid))
    }

    @Test fun timestampsAndMinutes() {
        assertEquals("00:00", clock(-1))
        assertEquals("01:00", clock(60_001))
        assertEquals("1:00:02", clock(3_602_400))
        assertEquals("01:00:02.400", timestamp(3_602_400, true))
        assertEquals("00:00:00.010", timestamp(10, true))
        assertEquals("1 Std. 5 Min.", lengthLabel(3_900_000))
        assertEquals("10 Min.", lengthLabel(600_000))
        assertEquals("1,25×", rateLabel(1.25f))
    }
}
