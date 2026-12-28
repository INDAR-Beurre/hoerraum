package de.hoerraum

import org.junit.Assert.*
import org.junit.Test

class PublisherPlayerTest {
    @Test fun firstPartyPagesLoadWithThePublisherSession() {
        assertEquals("www.faz.net", fazOrigin(FAZ_PODCASTS))
        assertEquals("abo.faz.net", fazOrigin(FAZ_ACCOUNT))
        assertEquals("faz.net", fazOrigin("https://FAZ.NET:443/podcasts/"))
        assertTrue(stations.all { fazOrigin(it.page) == "www.faz.net" })
    }

    @Test fun foreignAndLocalNavigationIsBlocked() {
        for (page in listOf("https://notfaz.net", "https://faz.net.example", "https://user@faz.net",
            "http://www.faz.net/podcasts/", "https://faz.net:8080/", "file:///data/example",
            "javascript:alert(1)", "intent://www.faz.net", "content://faz.net", "https://faz.net@invalid.example",
            "https://faz.net%2eexample.org", "https://invalid.example\\@faz.net", "", "//www.faz.net/"))
            assertNull(page, fazOrigin(page))
    }

    @Test fun openingAnEpisodeKeepsTheOriginatingListAndHidesNativePlayer() {
        val pages = Pages().apply { player = true; panel = Panel.Details; show = "Frühdenker" }
        val url = FAZ_PODCASTS + "fruehdenker/folge-122222222.html"
        val ep = PublisherEpisode(url, "Folge", pages.show, url)
        pages.openFaz(url + "?tracking=x", ep)
        val session = pages.publisher!!
        assertTrue(session.playable)
        assertEquals(url, session.page)
        assertEquals("Frühdenker", pages.show)
        assertFalse(pages.player)
        assertEquals(Panel.None, pages.panel)
        assertTrue(session.compact)
        assertTrue(session.preparing)
        session.preparing = false
        session.minimized = true
        pages.openFaz(url, ep)
        assertSame(session, pages.publisher)
        assertFalse(session.minimized)
    }

    @Test fun onlyAnExplicitMatchingEpisodeRequestsPlayback() {
        val pages = Pages()
        val url = FAZ_PODCASTS + "vw-story/folge-123456789.html"
        val ep = PublisherEpisode(url, "Folge", "Show", url)
        pages.openFaz(url)
        assertFalse(pages.publisher!!.playable)
        pages.openFaz(FAZ_ACCOUNT, ep)
        assertEquals(FAZ_ACCOUNT, pages.publisher!!.page)
        assertFalse(pages.publisher!!.compact)
        assertFalse(pages.publisher!!.playable)
        pages.openFaz("https://invalid.example/", ep)
        assertEquals(FAZ_PODCASTS, pages.publisher!!.page)
        assertFalse(pages.publisher!!.playable)
        pages.openFaz(stations.first().page, ep)
        assertFalse(pages.publisher!!.playable)
    }
}
